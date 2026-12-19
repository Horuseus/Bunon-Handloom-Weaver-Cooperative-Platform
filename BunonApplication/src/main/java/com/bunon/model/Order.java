package com.bunon.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * F10: The main order created when a customer (domestic or international) checks out.
 * If the customer bought from 3 weavers, this Order contains 3 SubOrders.
 */
@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private User customer;

    private LocalDateTime placedOn = LocalDateTime.now();
    private String deliveryAddress;
    private String deliveryCountry = CountryCatalog.DOMESTIC;
    private String deliveryCity;
    private String postalCode;
    private String currency = "BDT";
    private double exchangeRate = 1.0;
    private boolean international = false;
    private String note;

    private double itemsTotal;
    private double shippingTotal;
    private double customsFee;
    private double totalAmount;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<SubOrder> subOrders = new ArrayList<>();

    public Order() {
    }

    public Order(User customer, String deliveryAddress, String note) {
        this.customer = customer;
        this.deliveryAddress = deliveryAddress;
        this.note = note;
    }

    public void setTotals(double itemsTotal, double shippingTotal) {
        setTotals(itemsTotal, shippingTotal, 0.0);
    }

    public void setTotals(double itemsTotal, double shippingTotal, double customsFee) {
        this.itemsTotal = Fmt.round2(itemsTotal);
        this.shippingTotal = Fmt.round2(shippingTotal);
        this.customsFee = Fmt.round2(customsFee);
        this.totalAmount = Fmt.round2(itemsTotal + shippingTotal + customsFee);
    }

    public void setInternationalDetails(String country, String city, String postalCode, String currency) {
        CountryCatalog.Destination dest = CountryCatalog.ofCountry(country);
        CountryCatalog.Currency curr = CountryCatalog.ofCurrency(currency);
        this.deliveryCountry = dest.name();
        this.deliveryCity = city == null ? "" : city.trim();
        this.postalCode = postalCode == null ? "" : postalCode.trim();
        this.currency = curr.code();
        this.exchangeRate = curr.bdtPerUnit();
        this.international = dest.isInternational();
    }

    public String getFormattedDeliveryAddress() {
        StringBuilder sb = new StringBuilder();
        if (deliveryAddress != null && !deliveryAddress.isBlank()) sb.append(deliveryAddress.trim());
        if (deliveryCity != null && !deliveryCity.isBlank() && !sb.toString().toLowerCase().contains(deliveryCity.toLowerCase())) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(deliveryCity.trim());
        }
        if (postalCode != null && !postalCode.isBlank()) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(postalCode.trim());
        }
        if (deliveryCountry != null && !deliveryCountry.isBlank() && !sb.toString().toLowerCase().contains(deliveryCountry.toLowerCase())) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(deliveryCountry.trim());
        }
        return sb.toString();
    }

    public String getFormattedGrandTotal() {
        return Fmt.money(totalAmount, currency);
    }

    public String getStatus() {
        if (subOrders.isEmpty()) {
            return "PLACED";
        }
        boolean allCompleted = true;
        boolean anyInProduction = false;

        for (SubOrder sub : subOrders) {
            if (!SubOrder.COMPLETED.equals(sub.getStatus())) {
                allCompleted = false;
            }
            if (!SubOrder.PLACED.equals(sub.getStatus())) {
                anyInProduction = true;
            }
        }
        if (allCompleted) return "COMPLETED";
        if (anyInProduction) return "IN_PRODUCTION";
        return "PLACED";
    }

    public String getStatusLabel() {
        String s = getStatus();
        return switch (s) {
            case "PLACED" -> "Placed";
            case "IN_PRODUCTION" -> "In production";
            case "COMPLETED" -> "Completed";
            default -> s.replace('_', ' ');
        };
    }

    public String getCustomerStatus() {
        if (subOrders.isEmpty()) {
            return "PLACED";
        }
        int total = subOrders.size();
        int delivered = 0, awaiting = 0, inTransit = 0, producing = 0;
        for (SubOrder sub : subOrders) {
            switch (sub.getCustomerStatus()) {
                case SubOrder.DELIVERED -> delivered++;
                case SubOrder.AWAITING_DELIVERY -> awaiting++;
                case SubOrder.IN_TRANSIT -> inTransit++;
                case SubOrder.DISPATCHED -> { }
                default -> producing++;
            }
        }
        if (delivered == total) return SubOrder.DELIVERED;
        if (producing > 0) return getStatus();
        if (awaiting == total) return SubOrder.AWAITING_DELIVERY;
        if (awaiting > 0) return "PARTLY_SHIPPED";
        return inTransit > 0 ? SubOrder.IN_TRANSIT : SubOrder.DISPATCHED;
    }

    public String getCustomerStatusLabel() {
        return switch (getCustomerStatus()) {
            case "PLACED" -> "Placed";
            case "IN_PRODUCTION" -> "In production";
            case "AWAITING_DELIVERY" -> "Waiting for delivery";
            case "PARTLY_SHIPPED" -> "Partly shipped";
            case "DISPATCHED" -> "Dispatched";
            case "IN_TRANSIT" -> "In transit";
            case "DELIVERED" -> "Delivered";
            default -> "Completed";
        };
    }

    public String getCustomerStatusClass() {
        String s = getCustomerStatus();
        if ("DELIVERED".equals(s)) return "b-stock";
        if ("PLACED".equals(s)) return "b-out";
        return "b-pre";
    }

    public Long getId() { return id; }
    public User getCustomer() { return customer; }
    public LocalDateTime getPlacedOn() { return placedOn; }
    public void setPlacedOn(LocalDateTime placedOn) { this.placedOn = placedOn; }
    public String getDeliveryAddress() { return deliveryAddress; }
    public String getDeliveryCountry() { return deliveryCountry == null ? CountryCatalog.DOMESTIC : deliveryCountry; }
    public String getDeliveryCity() { return deliveryCity; }
    public String getPostalCode() { return postalCode; }
    public String getCurrency() { return currency == null ? "BDT" : currency; }
    public double getExchangeRate() { return exchangeRate; }
    public boolean isInternational() { return international; }
    public String getNote() { return note; }
    public double getItemsTotal() { return itemsTotal; }
    public double getShippingTotal() { return shippingTotal; }
    public double getCustomsFee() { return customsFee; }
    public double getTotalAmount() { return totalAmount; }
    public double getGrandTotal() { return totalAmount; }
    public List<SubOrder> getSubOrders() { return subOrders; }
}
