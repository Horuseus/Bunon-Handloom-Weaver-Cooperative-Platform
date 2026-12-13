package com.bunon.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * F15: Estimates expected cloth output (meters) and yarn wastage (kg) for a specific Loom.
 */
@Entity
public class YieldEstimate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private Loom loom;

    private String yarnType;       // e.g., Cotton, Silk, Jamdani, Muslin, Jute Blend
    private double yarnInput;      // Planned yarn input in kg
    private double wastagePercent; // Expected wastage percentage (e.g., 8.0 for 8%)
    private double wastageKg;      // Calculated wasted yarn in kg
    private double usableYarnKg;   // Calculated usable yarn in kg
    private double expectedOutput; // Calculated cloth output in meters
    private int estimatedPieces;   // Approx. standard 5.5m sarees/pieces
    private LocalDateTime createdOn = LocalDateTime.now();

    public YieldEstimate() {
    }

    public YieldEstimate(Loom loom, String yarnType, double yarnInput, double wastagePercent) {
        this.loom = loom;
        this.yarnType = yarnType;
        this.yarnInput = Fmt.round2(yarnInput);
        this.wastagePercent = Fmt.round2(wastagePercent);
    }

    /**
     * SRS method: Calculates usable yarn, wastage in kg, expected cloth output (meters),
     * and approximate number of standard 5.5-meter pieces.
     */
    public void estimate() {
        // 1. Calculate wasted yarn and usable yarn
        double wasted = this.yarnInput * (this.wastagePercent / 100.0);
        double usable = this.yarnInput - wasted;

        this.wastageKg = Fmt.round2(wasted);
        this.usableYarnKg = Fmt.round2(usable);

        // 2. Choose meters-per-kg rate based on yarn type (illustrative handloom yield rates)
        double metersPerKg = getMetersPerKg(this.yarnType);

        // 3. Calculate total expected meters and approximate 5.5m pieces
        this.expectedOutput = Fmt.round2(usable * metersPerKg);
        this.estimatedPieces = (int) Math.floor(this.expectedOutput / 5.5);
    }

    // Simple helper to map yarn type to typical handloom meters per kg
    private double getMetersPerKg(String type) {
        if (type == null) {
            return 6.0;
        }
        if (type.equalsIgnoreCase("Silk")) {
            return 9.0;
        } else if (type.equalsIgnoreCase("Muslin")) {
            return 12.0;
        } else if (type.equalsIgnoreCase("Jamdani")) {
            return 8.0;
        } else if (type.equalsIgnoreCase("Jute Blend")) {
            return 4.5;
        } else {
            return 6.0; // Default: Cotton
        }
    }

    // Estimates how many weeks this loom would need (assuming ~1.5 weaving hours per meter)
    public double getEstimatedWeeks() {
        if (loom == null || loom.getWeeklyHours() <= 0) {
            return 0.0;
        }
        double totalHours = this.expectedOutput * 1.5;
        return Fmt.round2(totalHours / loom.getWeeklyHours());
    }

    // --- Getters ---
    public Long getId() { return id; }
    public Loom getLoom() { return loom; }
    public String getYarnType() { return yarnType; }
    public double getYarnInput() { return yarnInput; }
    public double getWastagePercent() { return wastagePercent; }
    public double getWastageKg() { return wastageKg; }
    public double getUsableYarnKg() { return usableYarnKg; }
    public double getExpectedOutput() { return expectedOutput; }
    public int getEstimatedPieces() { return estimatedPieces; }
    public LocalDateTime getCreatedOn() { return createdOn; }
}