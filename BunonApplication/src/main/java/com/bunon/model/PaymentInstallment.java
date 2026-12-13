package com.bunon.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * F9: One staged payment part linked to a production Milestone.
 * Flow: UPCOMING -> DUE -> HELD (paid by customer into escrow) -> RELEASED (paid out to weaver when stage finishes).
 */
@Entity
public class PaymentInstallment {

    // Status constants
    public static final String UPCOMING = "UPCOMING"; // Waiting for earlier stages
    public static final String DUE = "DUE";           // Ready for customer to pay into escrow
    public static final String HELD = "HELD";         // Customer paid; platform is holding funds
    public static final String RELEASED = "RELEASED"; // Stage completed; funds released to weaver

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 1-to-1 link with a Milestone (matches SRS Class Diagram)
    @OneToOne
    private Milestone milestone;

    private double amount;
    private String status = UPCOMING;
    private LocalDateTime paidOn;
    private LocalDateTime releasedOn;

    public PaymentInstallment() {
    }

    public PaymentInstallment(Milestone milestone, double amount, String status) {
        this.milestone = milestone;
        this.amount = Fmt.round2(amount);
        this.status = status;
    }

    // SRS method: Customer pays this installment, so the platform holds it in escrow
    public void hold() {
        this.status = HELD;
        this.paidOn = LocalDateTime.now();
    }

    // SRS method: Milestone is confirmed complete, so funds are released to the weaver
    public void release() {
        this.status = RELEASED;
        if (this.paidOn == null) {
            this.paidOn = LocalDateTime.now();
        }
        this.releasedOn = LocalDateTime.now();
    }

    // Human-friendly badge label for Thymeleaf templates
    public String getStatusLabel() {
        if (status == null) return "Upcoming";
        return switch (status) {
            case UPCOMING -> "Upcoming";
            case DUE -> "Payment due";
            case HELD -> "Held in escrow";
            case RELEASED -> "Released to weaver";
            default -> status.replace('_', ' ');
        };
    }

    // --- Getters and Setters ---
    public Long getId() { return id; }
    public Milestone getMilestone() { return milestone; }
    public double getAmount() { return amount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getPaidOn() { return paidOn; }
    public LocalDateTime getReleasedOn() { return releasedOn; }
}