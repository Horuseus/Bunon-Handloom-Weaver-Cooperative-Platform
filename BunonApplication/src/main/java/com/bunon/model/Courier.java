package com.bunon.model;

import jakarta.persistence.*;

/**
 * F18 - a domestic or international courier company Bunon staff can send parcels with.
 */
@Entity
public class Courier {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private String name;

    @Column(length = 500)
    private String coverage;

    private double baseFee;
    private int standardDays;
    private int baselineOnTimePercent;
    private boolean international = false;
    private boolean active = true;

    public Courier() { }

    public Courier(String name, String coverage, double baseFee, int standardDays, int baselineOnTimePercent) {
        this(name, coverage, baseFee, standardDays, baselineOnTimePercent, false);
    }

    public Courier(String name, String coverage, double baseFee, int standardDays,
                   int baselineOnTimePercent, boolean international) {
        this.name = name;
        this.coverage = coverage;
        this.baseFee = baseFee;
        this.standardDays = standardDays;
        this.baselineOnTimePercent = baselineOnTimePercent;
        this.international = international;
    }

    public boolean coversDistrict(String district) {
        if (coverage == null || district == null || district.isBlank()) {
            return false;
        }
        String trimmed = coverage.trim();
        if ("ALL".equalsIgnoreCase(trimmed) || "WORLDWIDE".equalsIgnoreCase(trimmed)) {
            return true;
        }
        for (String part : coverage.split(",")) {
            if (part.trim().equalsIgnoreCase(district.trim())) {
                return true;
            }
        }
        return false;
    }

    public boolean coversDestination(String country, String district) {
        if (CountryCatalog.isInternational(country)) {
            return international && coversDistrict(country);
        }
        return !international && coversDistrict(district);
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getCoverage() { return coverage; }
    public double getBaseFee() { return baseFee; }
    public int getStandardDays() { return standardDays; }
    public int getBaselineOnTimePercent() { return baselineOnTimePercent; }
    public boolean isInternational() { return international; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
}
