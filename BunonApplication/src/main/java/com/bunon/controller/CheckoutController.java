package com.bunon.controller;

import com.bunon.model.Cart;
import com.bunon.model.CountryCatalog;
import com.bunon.model.Order;
import com.bunon.model.User;
import com.bunon.repository.UserRepository;
import com.bunon.service.CartService;
import com.bunon.service.CheckoutService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

/** F10: Shopping cart and multi-weaver checkout (domestic and international customers). */
@Controller
public class CheckoutController {

    private final CartService cartService;
    private final CheckoutService checkoutService;
    private final UserRepository userRepository;

    public CheckoutController(CartService cartService,
                              CheckoutService checkoutService,
                              UserRepository userRepository) {
        this.cartService = cartService;
        this.checkoutService = checkoutService;
        this.userRepository = userRepository;
    }

    @GetMapping("/cart")
    public String viewCart(Principal principal, Model model) {
        Cart cart = cartService.cartFor(principal.getName());
        model.addAttribute("cart", cart);
        return "cart";
    }

    @PostMapping("/cart/add")
    public String addToCart(@RequestParam Long productId,
                            @RequestParam(defaultValue = "1") int quantity,
                            Principal principal,
                            RedirectAttributes ra) {
        try {
            cartService.addProduct(principal.getName(), productId, quantity);
            ra.addFlashAttribute("message", "Item added to your cart.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cart";
    }

    @PostMapping("/cart/items/{id}/quantity")
    public String updateCartItem(@PathVariable("id") Long itemId,
                                 @RequestParam int quantity,
                                 Principal principal,
                                 RedirectAttributes ra) {
        try {
            cartService.setQuantity(principal.getName(), itemId, quantity);
            ra.addFlashAttribute("message", "Quantity updated.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cart";
    }

    @PostMapping("/cart/items/{id}/remove")
    public String removeCartItem(@PathVariable("id") Long itemId,
                                 Principal principal,
                                 RedirectAttributes ra) {
        try {
            cartService.remove(principal.getName(), itemId);
            ra.addFlashAttribute("message", "Item removed from your cart.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cart";
    }

    @GetMapping("/checkout")
    public String checkoutPage(@RequestParam(required = false) String country,
                               @RequestParam(required = false) String currency,
                               Principal principal, Model model, RedirectAttributes ra) {
        String email = principal.getName();
        User user = userRepository.findByEmail(email).orElseThrow();
        Cart cart = cartService.cartFor(email);

        if (cart.isEmpty()) {
            ra.addFlashAttribute("error", "Your cart is empty.");
            return "redirect:/cart";
        }

        String selectedCountry = (country == null || country.isBlank()) ? user.getEffectiveCountry() : country;
        String selectedCurrency = (currency == null || currency.isBlank())
                ? (country == null ? user.getEffectiveCurrency() : CountryCatalog.ofCountry(selectedCountry).defaultCurrency())
                : currency;

        CheckoutService.Summary summary = checkoutService.preview(cart, selectedCountry, selectedCurrency);

        model.addAttribute("cart", cart);
        model.addAttribute("summary", summary);
        model.addAttribute("user", user);
        model.addAttribute("address", user.getDeliveryAddress());
        model.addAttribute("country", summary.country());
        model.addAttribute("city", user.getCity());
        model.addAttribute("postalCode", user.getPostalCode());
        model.addAttribute("currency", summary.currency());
        model.addAttribute("countries", CountryCatalog.countryNames());
        model.addAttribute("currencies", CountryCatalog.currencyCodes());
        model.addAttribute("commissionPercent", 5);
        return "checkout";
    }

    @PostMapping("/checkout")
    public String placeOrder(@RequestParam String address,
                             @RequestParam(required = false, defaultValue = "Bangladesh") String country,
                             @RequestParam(required = false) String city,
                             @RequestParam(required = false) String postalCode,
                             @RequestParam(required = false, defaultValue = "BDT") String currency,
                             @RequestParam(required = false) String note,
                             Principal principal,
                             RedirectAttributes ra) {
        try {
            Order order = checkoutService.placeOrder(principal.getName(), address, country, city, postalCode, currency, note);
            ra.addFlashAttribute("message", "Order #" + order.getId() + " placed successfully!");
            return "redirect:/orders/" + order.getId();
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/checkout?country=" + country + "&currency=" + currency;
        }
    }
}
