package com.bunon.model;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;

/**
 * F10, F8 & F1: One weaver's portion of a customer's Order (or a manual job on a Loom).
 * Holds the weaver's earnings, shipping fee, customs share, assigned loom, and 4 production milestones.
 */
@Entity
public class SubOrder {

    public static final String PLACED = "PLACED";
    public static final String IN_PRODUCTION = "IN_PRODUCTION";
    public static final String COMPLETED = "COMPLETED";
    public static final String AWAITING_DELIVERY = "AWAITING_DELIVERY";
    public static final String DISPATCHED = "DISPATCHED";
    public static final String IN_TRANSIT = "IN_TRANSIT";
    public static final String DELIVERED = "DELIVERED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private Order order;

    @ManyToOne
    private Weaver weaver;

    @ManyToOne
    private Loom loom;

    private String title;
    private double subtotal;
    private double commission;
    private double weaverShare;
    private double shippingFee;
    private double customsFee;
    private int hoursRequired;
    private String status = PLACED;
    private boolean done = false;

    @OneToOne(mappedBy = "subOrder")
    private Shipment shipment;

    @OneToMany(mappedBy = "subOrder", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "subOrder", cascade = CascadeType.ALL)
    @OrderBy("stepOrder")
    private List<Milestone> milestones = new ArrayList<>();

    public SubOrder() {
    }

    public SubOrder(Order order, Weaver weaver, String title) {
        this.order = order;
        this.weaver = weaver;
        this.title = title;
    }

    public SubOrder(String title, int hoursRequired, Loom loom) {
        this.title = title;
        this.hoursRequired = hoursRequired;
        this.loom = loom;
        if (loom != null) {
            this.weaver = loom.getWeaver();
        }
    }

    public void createMilestones() {
        milestones.add(new Milestone(this, 1, "YARN_DYEING", "Yarn Dyeing & Prep"));
        milestones.add(new Milestone(this, 2, "WEAVING", "Handloom Weaving"));
        milestones.add(new Milestone(this, 3, "QUALITY_CHECK", "Quality Inspection"));
        milestones.add(new Milestone(this, 4, "PACKAGING", "Finishing & Packaging"));
    }

    public Milestone getNextMilestone() {
        for (Milestone m : milestones) {
            if (!Milestone.COMPLETED.equals(m.getStatus())) {
                return m;
            }
        }
        return null;
    }

    public int getCompletedCount() {
        int count = 0;
        for (Milestone m : milestones) {
            if (Milestone.COMPLETED.equals(m.getStatus())) {
                count = count + 1;
            }
        }
        return count;
    }

    public int getProgressPercent() {
        if (milestones.isEmpty()) {
            return 0;
        }
        return (getCompletedCount() * 100) / milestones.size();
    }

    public Long getId() { return id; }
    public Order getOrder() { return order; }
    public Weaver getWeaver() { return weaver; }
    public Loom getLoom() { return loom; }
    public void setLoom(Loom loom) { this.loom = loom; }
    public String getTitle() { return title; }
    public double getSubtotal() { return subtotal; }
    public void setSubtotal(double subtotal) { this.subtotal = Fmt.round2(subtotal); }
    public double getCommission() { return commission; }
    public void setCommission(double commission) { this.commission = Fmt.round2(commission); }
    public double getWeaverShare() { return weaverShare; }
    public void setWeaverShare(double weaverShare) { this.weaverShare = Fmt.round2(weaverShare); }
    public double getShippingFee() { return shippingFee; }
    public void setShippingFee(double shippingFee) { this.shippingFee = Fmt.round2(shippingFee); }
    public double getCustomsFee() { return customsFee; }
    public void setCustomsFee(double customsFee) { this.customsFee = Fmt.round2(customsFee); }
    public int getHoursRequired() { return hoursRequired; }
    public void setHoursRequired(int hoursRequired) { this.hoursRequired = hoursRequired; }
    public String getStatus() { return status; }

    public String getStatusLabel() {
        if (status == null) return "";
        return switch (status) {
            case "PLACED" -> "Placed";
            case "YARN_PREP" -> "Yarn Preparation";
            case "WEAVING" -> "Weaving";
            case "FINISHING" -> "Finishing";
            case "DISPATCHED" -> "Dispatched";
            case "COMPLETED" -> "Completed";
            default -> status.replace('_', ' ');
        };
    }

    public void setStatus(String status) { this.status = status; }
    public boolean isDone() { return done; }
    public void setDone(boolean done) { this.done = done; }
    public int getItemCount() { return items.size(); }
    public List<OrderItem> getItems() { return items; }
    public Shipment getShipment() { return shipment; }
    public void setShipment(Shipment shipment) { this.shipment = shipment; }

    public String getCustomerStatus() {
        if (!COMPLETED.equals(status)) {
            return PLACED.equals(status) ? PLACED : IN_PRODUCTION;
        }
        if (order == null) {
            return COMPLETED;
        }
        if (shipment == null) {
            return AWAITING_DELIVERY;
        }
        return shipment.getStatus();
    }

    public String getCustomerStatusLabel() {
        return switch (getCustomerStatus()) {
            case PLACED -> "Placed";
            case IN_PRODUCTION -> "In production";
            case AWAITING_DELIVERY -> "Waiting for delivery";
            case DISPATCHED -> "Dispatched";
            case IN_TRANSIT -> "In transit";
            case DELIVERED -> "Delivered";
            default -> "Completed";
        };
    }

    public String getCustomerStatusClass() {
        String s = getCustomerStatus();
        if (DELIVERED.equals(s) || COMPLETED.equals(s)) return "b-stock";
        if (PLACED.equals(s)) return "b-out";
        return "b-pre";
    }

    public int getDeliveryStep() {
        return switch (getCustomerStatus()) {
            case AWAITING_DELIVERY -> 1;
            case DISPATCHED -> 2;
            case IN_TRANSIT -> 3;
            case DELIVERED -> 4;
            default -> 0;
        };
    }

    public List<Milestone> getMilestones() { return milestones; }
}
