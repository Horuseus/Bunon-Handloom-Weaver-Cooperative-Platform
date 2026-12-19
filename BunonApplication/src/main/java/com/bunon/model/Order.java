package com.bunon.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * F10: The main order created when a customer checks out.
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

    // Named "placedOn" to match OrderRepository.findByCustomerIdOrderByPlacedOnDesc
    private LocalDateTime placedOn = LocalDateTime.now();
    private String deliveryAddress;
    private String note;

    private double itemsTotal;
    private double shippingTotal;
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

    // Sets item cost, shipping cost, and calculates the grand total
    public void setTotals(double itemsTotal, double shippingTotal) {
        this.itemsTotal = Fmt.round2(itemsTotal);
        this.shippingTotal = Fmt.round2(shippingTotal);
        this.totalAmount = Fmt.round2(itemsTotal + shippingTotal);
    }

    // Checks all child SubOrders to decide the overall order status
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

        if (allCompleted) {
            return "COMPLETED";
        }
        if (anyInProduction) {
            return "IN_PRODUCTION";
        }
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
        /** F18: the status shown to the customer  */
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
        if (producing > 0) return getStatus();                    // PLACED or IN_PRODUCTION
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

    // --- Getters ---
    public Long getId() { return id; }
    public User getCustomer() { return customer; }
    public LocalDateTime getPlacedOn() { return placedOn; }
    public void setPlacedOn(LocalDateTime placedOn) { this.placedOn = placedOn; }   // F19
    public String getDeliveryAddress() { return deliveryAddress; }
    public String getNote() { return note; }
    public double getItemsTotal() { return itemsTotal; }
    public double getShippingTotal() { return shippingTotal; }
    public double getTotalAmount() { return totalAmount; }
    public double getGrandTotal() { return totalAmount; }

    public List<SubOrder> getSubOrders() { return subOrders; }



}
