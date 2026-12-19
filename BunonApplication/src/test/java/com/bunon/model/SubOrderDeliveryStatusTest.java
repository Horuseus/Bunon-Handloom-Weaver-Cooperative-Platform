package com.bunon.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** F18 - what the customer sees once the weaver finishes and the administrator moves the parcel. */
class SubOrderDeliveryStatusTest {

    private final LocalDate day = LocalDate.of(2026, 12, 9);

    private SubOrder finishedPart(Order order) {
        SubOrder sub = new SubOrder(order, null, "Saree");
        sub.setStatus(SubOrder.COMPLETED);
        order.getSubOrders().add(sub);
        return sub;
    }

    private Shipment parcel(SubOrder sub, String status) {
        Shipment s = new Shipment(sub, null, "SB-10001", day, day.plusDays(3), Shipment.LOW, "", null);
        s.setStatus(status);
        if (Shipment.DELIVERED.equals(status)) {
            s.setDeliveredOn(day.plusDays(2));
        }
        sub.setShipment(s);
        return s;
    }

    @Test
    void partStillBeingWovenHasNoDeliveryStep() {
        Order order = new Order(null, "Dhaka", null);
        SubOrder sub = new SubOrder(order, null, "Saree");
        sub.setStatus(SubOrder.IN_PRODUCTION);
        assertEquals("IN_PRODUCTION", sub.getCustomerStatus());
        assertEquals(0, sub.getDeliveryStep());
    }

    @Test
    void finishedPartWithoutParcelIsWaitingForDelivery() {
        SubOrder sub = finishedPart(new Order(null, "Dhaka", null));
        assertEquals(SubOrder.AWAITING_DELIVERY, sub.getCustomerStatus());
        assertEquals("Waiting for delivery", sub.getCustomerStatusLabel());
        assertEquals(1, sub.getDeliveryStep());
    }

    @Test
    void customerStatusFollowsTheParcel() {
        SubOrder sub = finishedPart(new Order(null, "Dhaka", null));
        Shipment s = parcel(sub, Shipment.DISPATCHED);
        assertEquals("Dispatched", sub.getCustomerStatusLabel());
        assertEquals(2, sub.getDeliveryStep());
        s.setStatus(Shipment.IN_TRANSIT);
        assertEquals("In transit", sub.getCustomerStatusLabel());
        assertEquals(3, sub.getDeliveryStep());
        s.setStatus(Shipment.DELIVERED);
        assertEquals("Delivered", sub.getCustomerStatusLabel());
        assertEquals(4, sub.getDeliveryStep());
    }

    @Test
    void manualLoomJobNeverWaitsForDelivery() {
        SubOrder job = new SubOrder("Manual job", 10, null);
        job.setStatus(SubOrder.COMPLETED);
        assertEquals(SubOrder.COMPLETED, job.getCustomerStatus());
    }

    @Test
    void orderStaysInProductionUntilEveryPartIsFinished() {
        Order order = new Order(null, "Dhaka", null);
        finishedPart(order);
        SubOrder second = new SubOrder(order, null, "Shawl");
        second.setStatus(SubOrder.IN_PRODUCTION);
        order.getSubOrders().add(second);
        assertEquals("IN_PRODUCTION", order.getCustomerStatus());
    }

    @Test
    void orderWaitsForDeliveryWhenEverythingIsWoven() {
        Order order = new Order(null, "Dhaka", null);
        finishedPart(order);
        finishedPart(order);
        assertEquals("AWAITING_DELIVERY", order.getCustomerStatus());
        assertEquals("Waiting for delivery", order.getCustomerStatusLabel());
    }

    @Test
    void orderIsPartlyShippedWhenOnlyOneParcelWasSent() {
        Order order = new Order(null, "Dhaka", null);
        SubOrder first = finishedPart(order);
        finishedPart(order);
        parcel(first, Shipment.DISPATCHED);
        assertEquals("PARTLY_SHIPPED", order.getCustomerStatus());
    }

    @Test
    void orderIsDeliveredOnlyWhenEveryParcelArrived() {
        Order order = new Order(null, "Dhaka", null);
        SubOrder first = finishedPart(order);
        SubOrder second = finishedPart(order);
        parcel(first, Shipment.DELIVERED);
        parcel(second, Shipment.IN_TRANSIT);
        assertEquals("IN_TRANSIT", order.getCustomerStatus());
        second.getShipment().setStatus(Shipment.DELIVERED);
        assertEquals("DELIVERED", order.getCustomerStatus());
    }
}