package com.bunon.service;

import com.bunon.model.*;
import com.bunon.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * F10: splits one checkout into one SubOrder per weaver.
 * Commission is 5% of each weaver's items.
 * Domestic orders share one 120 BDT parcel fee per district; international orders consolidate
 * all weavers at the Dhaka export hub with zone-based international shipping + export handling.
 */
@Service
public class CheckoutService {

    public static final double COMMISSION_RATE = 0.05;
    public static final double PARCEL_FEE = 120.0;

    public record Split(Weaver weaver, List<CartItem> items, double subtotal, double commission,
                        double weaverShare, double shipping, double customsFee, boolean sharedParcel) {
        public double total() { return Fmt.round2(subtotal + shipping + customsFee); }
    }

    public record Summary(List<Split> splits, double itemsTotal, double shippingTotal, double customsFee,
                          double grandTotal, int parcels, boolean international, String country, String currency) {
        public String formattedGrandTotal() { return Fmt.money(grandTotal, currency); }
    }

    private final CartRepository cartRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final QuoteRepository quoteRepository;
    private final CustomRequestRepository requestRepository;
    private final PaymentService paymentService;

    public CheckoutService(CartRepository cartRepository, OrderRepository orderRepository,
                           UserRepository userRepository, ProductRepository productRepository,
                           QuoteRepository quoteRepository, CustomRequestRepository requestRepository,
                           PaymentService paymentService) {
        this.cartRepository = cartRepository;
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.quoteRepository = quoteRepository;
        this.requestRepository = requestRepository;
        this.paymentService = paymentService;
    }

    public Summary preview(Cart cart) {
        return preview(cart, CountryCatalog.DOMESTIC, "BDT");
    }

    public Summary preview(Cart cart, String country, String currency) {
        CountryCatalog.Destination dest = CountryCatalog.ofCountry(country);
        boolean intl = dest.isInternational();
        String activeCurrency = (currency == null || currency.isBlank()) ? dest.defaultCurrency() : CountryCatalog.ofCurrency(currency).code();

        Map<Long, List<CartItem>> byWeaver = new LinkedHashMap<>();
        Map<Long, Weaver> weavers = new LinkedHashMap<>();
        for (CartItem item : cart.getItems()) {
            Weaver weaver = item.getWeaver();
            byWeaver.computeIfAbsent(weaver.getId(), k -> new ArrayList<>()).add(item);
            weavers.put(weaver.getId(), weaver);
        }

        Map<Long, Double> shipping = new LinkedHashMap<>();
        Map<Long, Double> customs = new LinkedHashMap<>();
        Map<Long, Boolean> shared = new LinkedHashMap<>();
        int parcels;
        double totalCustoms = 0.0;

        if (intl && !weavers.isEmpty()) {
            parcels = 1;
            totalCustoms = CountryCatalog.EXPORT_CUSTOMS_FEE_BDT;
            int weaverCount = weavers.size();
            double totalIntlShipping = dest.baseShippingBdt()
                    + Math.max(0, weaverCount - 1) * CountryCatalog.HUB_CONSOLIDATION_FEE_BDT;
            List<Long> ids = new ArrayList<>(weavers.keySet());
            splitEvenly(ids, totalIntlShipping, shipping);
            splitEvenly(ids, totalCustoms, customs);
            for (Long id : ids) {
                shared.put(id, weaverCount > 1);
            }
        } else {
            Map<String, List<Long>> byDistrict = new LinkedHashMap<>();
            for (Weaver weaver : weavers.values()) {
                String key = weaver.getDistrict() == null ? "" : weaver.getDistrict().trim().toLowerCase();
                byDistrict.computeIfAbsent(key, k -> new ArrayList<>()).add(weaver.getId());
            }
            parcels = byDistrict.size();
            for (List<Long> group : byDistrict.values()) {
                splitEvenly(group, PARCEL_FEE, shipping);
                for (Long id : group) {
                    customs.put(id, 0.0);
                    shared.put(id, group.size() > 1);
                }
            }
        }

        List<Split> splits = new ArrayList<>();
        double itemsTotal = 0;
        double shippingTotal = 0;
        for (Map.Entry<Long, List<CartItem>> entry : byWeaver.entrySet()) {
            double subtotal = 0;
            for (CartItem item : entry.getValue()) {
                subtotal += item.getLineTotal();
            }
            subtotal = Fmt.round2(subtotal);
            double commission = Fmt.round2(subtotal * COMMISSION_RATE);
            double fee = shipping.get(entry.getKey());
            double customsShare = customs.getOrDefault(entry.getKey(), 0.0);
            splits.add(new Split(weavers.get(entry.getKey()), entry.getValue(), subtotal, commission,
                    Fmt.round2(subtotal - commission), fee, customsShare, shared.get(entry.getKey())));
            itemsTotal += subtotal;
            shippingTotal += fee;
        }
        return new Summary(splits, Fmt.round2(itemsTotal), Fmt.round2(shippingTotal), Fmt.round2(totalCustoms),
                Fmt.round2(itemsTotal + shippingTotal + totalCustoms), parcels, intl, dest.name(), activeCurrency);
    }

    @Transactional
    public Order placeOrder(String email, String address, String note) {
        User user = userRepository.findByEmail(email).orElseThrow();
        return placeOrder(email, address, user.getEffectiveCountry(), user.getCity(),
                user.getPostalCode(), user.getEffectiveCurrency(), note);
    }

    @Transactional
    public Order placeOrder(String email, String address, String country, String city,
                            String postalCode, String currency, String note) {
        User user = userRepository.findByEmail(email).orElseThrow();
        Cart cart = cartRepository.findByCustomerId(user.getId()).orElse(null);
        if (cart == null || cart.isEmpty()) {
            throw new IllegalArgumentException("Your cart is empty.");
        }
        String cleanAddress = address == null ? "" : address.trim();
        if (cleanAddress.length() < 10) {
            throw new IllegalArgumentException("Please enter your full delivery address (at least 10 characters).");
        }
        if (cleanAddress.length() > 500) {
            throw new IllegalArgumentException("Please keep the address under 500 characters.");
        }
        String cleanCountry = (country == null || country.isBlank()) ? user.getEffectiveCountry() : country.trim();
        String cleanCity = city == null ? "" : city.trim();
        String cleanPostal = postalCode == null ? "" : postalCode.trim();
        if (CountryCatalog.isInternational(cleanCountry)) {
            if (cleanCity.isEmpty()) {
                throw new IllegalArgumentException("International orders require a destination city.");
            }
            if (cleanPostal.isEmpty()) {
                throw new IllegalArgumentException("International orders require a postal or ZIP code.");
            }
        }
        String cleanNote = note == null ? "" : note.trim();
        if (cleanNote.length() > 500) {
            throw new IllegalArgumentException("Please keep the note under 500 characters.");
        }

        for (CartItem item : cart.getItems()) {
            if (item.isCustom()) {
                Quote quote = item.getQuote();
                if (!Quote.ACCEPTED.equals(quote.getStatus()) || !CustomRequest.IN_CART.equals(quote.getRequest().getStatus())) {
                    throw new IllegalArgumentException("The quote for " + item.getTitle() + " is no longer valid. Please remove it from your cart.");
                }
            } else {
                Product product = item.getProduct();
                if (!product.isPreorder() && product.getStockQty() < item.getQuantity()) {
                    throw new IllegalArgumentException("Not enough stock for " + product.getTitle()
                            + " (only " + product.getStockQty() + " left). Please change your cart.");
                }
            }
        }

        Summary summary = preview(cart, cleanCountry, currency);
        Order order = new Order(user, cleanAddress, cleanNote);
        order.setInternationalDetails(summary.country(), cleanCity, cleanPostal, summary.currency());
        order.setTotals(summary.itemsTotal(), summary.shippingTotal(), summary.customsFee());

        for (Split split : summary.splits()) {
            String title = split.items().get(0).getTitle();
            if (split.items().size() > 1) {
                title += " + " + (split.items().size() - 1) + " more";
            }
            SubOrder sub = new SubOrder(order, split.weaver(), title);
            sub.setSubtotal(split.subtotal());
            sub.setCommission(split.commission());
            sub.setWeaverShare(split.weaverShare());
            sub.setShippingFee(split.shipping());
            sub.setCustomsFee(split.customsFee());

            for (CartItem item : split.items()) {
                sub.getItems().add(new OrderItem(sub, item.getProduct(), item.getTitle(),
                        item.getQuantity(), item.getUnitPrice(), item.isCustom()));
                if (item.isCustom()) {
                    closeRequest(item.getQuote());
                } else if (!item.getProduct().isPreorder()) {
                    item.getProduct().reduceStock(item.getQuantity());
                    productRepository.save(item.getProduct());
                }
            }
            sub.createMilestones();
            order.getSubOrders().add(sub);
        }

        order = orderRepository.save(order);
        for (SubOrder sub : order.getSubOrders()) {
            paymentService.createPlanForSubOrder(sub);
        }
        cart.getItems().clear();
        cartRepository.save(cart);
        return order;
    }

    private void splitEvenly(List<Long> ids, double total, Map<Long, Double> out) {
        double each = Fmt.round2(total / ids.size());
        double paid = 0;
        for (int i = 0; i < ids.size(); i++) {
            double share = (i == ids.size() - 1) ? Fmt.round2(total - paid) : each;
            out.put(ids.get(i), share);
            paid = Fmt.round2(paid + share);
        }
    }

    private void closeRequest(Quote chosen) {
        CustomRequest request = chosen.getRequest();
        request.setStatus(CustomRequest.ORDERED);
        for (Quote other : request.getQuotes()) {
            if (!other.getId().equals(chosen.getId()) && Quote.SENT.equals(other.getStatus())) {
                other.setStatus(Quote.DECLINED);
                quoteRepository.save(other);
            }
        }
        requestRepository.save(request);
    }
}
