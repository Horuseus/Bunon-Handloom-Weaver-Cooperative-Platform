package com.bunon.service;

import com.bunon.model.Fmt;
import com.bunon.model.Material;
import com.bunon.model.MaterialPrice;
import com.bunon.model.Weaver;
import com.bunon.repository.GroupBuyRequestRepository;
import com.bunon.repository.MaterialPriceRepository;
import com.bunon.repository.MaterialRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * F13 - material prices, price trends, chart bars, and the "start a group buy" suggestion that feeds F11.
 */
@Service
public class PriceTrackerService {

    public static final double DROP_PERCENT = 5.0;
    public static final int RECENT_DAYS = 30;
    public static final double MAX_PRICE = 1_000_000;
    private static final int AVERAGE_OF = 5;
    private static final int MAX_CHART_BARS = 12;

    public record Bar(String label, String value, int height, boolean latest) { }

    public record Trend(Material material, MaterialPrice latest, MaterialPrice previous, double average,
                        double lowest, double highest, double changePercent, boolean drop, int records) {

        public String changeLabel() {
            return records < 2 ? "-" : String.format(Locale.ROOT, "%+.1f%%", changePercent);
        }

        public String averageLabel() { return Fmt.taka(average); }
        public String lowestLabel() { return Fmt.taka(lowest); }
        public String highestLabel() { return Fmt.taka(highest); }

        public String state() {
            if (latest == null) return "NONE";
            if (records < 2) return "NEW";
            if (drop) return "DROP";
            if (changePercent <= -DROP_PERCENT) return "LOWER";
            if (changePercent >= DROP_PERCENT) return "UP";
            return "STEADY";
        }

        public String stateLabel() {
            return switch (state()) {
                case "NONE" -> "No prices yet";
                case "NEW" -> "First price";
                case "DROP" -> "Price drop";
                case "LOWER" -> "Lower";
                case "UP" -> "Price up";
                default -> "Steady";
            };
        }
    }

    private final MaterialRepository materialRepository;
    private final MaterialPriceRepository priceRepository;
    private final GroupBuyRequestRepository requestRepository;

    public PriceTrackerService(MaterialRepository materialRepository, MaterialPriceRepository priceRepository,
                               GroupBuyRequestRepository requestRepository) {
        this.materialRepository = materialRepository;
        this.priceRepository = priceRepository;
        this.requestRepository = requestRepository;
    }

    public Trend trendFor(Material material) {
        List<MaterialPrice> history = priceRepository.findByMaterialIdOrderByRecordedOnDescIdDesc(material.getId());
        if (history.isEmpty()) {
            return new Trend(material, null, null, 0, 0, 0, 0, false, 0);
        }
        MaterialPrice latest = history.get(0);
        double lowest = latest.getPricePerUnit();
        double highest = lowest;
        for (MaterialPrice p : history) {
            lowest = Math.min(lowest, p.getPricePerUnit());
            highest = Math.max(highest, p.getPricePerUnit());
        }
        if (history.size() < 2) {
            return new Trend(material, latest, null, latest.getPricePerUnit(), lowest, highest, 0, false, 1);
        }

        List<MaterialPrice> earlier = history.subList(1, Math.min(history.size(), 1 + AVERAGE_OF));
        double sum = 0;
        for (MaterialPrice p : earlier) {
            sum += p.getPricePerUnit();
        }
        double average = sum / earlier.size();
        double change = average > 0 ? (latest.getPricePerUnit() - average) / average * 100 : 0;
        boolean recent = !latest.getRecordedOn().isBefore(LocalDate.now().minusDays(RECENT_DAYS));
        boolean drop = recent && change <= -DROP_PERCENT;
        return new Trend(material, latest, history.get(1), average, lowest, highest, change, drop, history.size());
    }

    public Map<Long, Trend> trendsByMaterialId() {
        Map<Long, Trend> map = new LinkedHashMap<>();
        for (Material material : materialRepository.findAllByOrderByNameAsc()) {
            map.put(material.getId(), trendFor(material));
        }
        return map;
    }

    public List<Trend> trends() {
        return new ArrayList<>(trendsByMaterialId().values());
    }

    public boolean hasActiveGroupBuy(Long materialId) {
        return requestRepository.hasOpenGroupBuy(materialId);
    }

    public boolean suggestsGroupBuy(Trend trend) {
        return trend.drop() && !hasActiveGroupBuy(trend.material().getId());
    }

    public List<Trend> drops() {
        return trends().stream().filter(Trend::drop).toList();
    }

    public List<Trend> suggestions() {
        return drops().stream().filter(this::suggestsGroupBuy).toList();
    }

    public List<Trend> suggestionsFrom(Map<Long, Trend> trendsByMaterial) {
        return trendsByMaterial.values().stream().filter(this::suggestsGroupBuy).toList();
    }

    public List<Bar> buildBars(List<MaterialPrice> history) {
        if (history.isEmpty()) {
            return List.of();
        }
        List<MaterialPrice> shown = new ArrayList<>(history.subList(0, Math.min(history.size(), MAX_CHART_BARS)));
        Collections.reverse(shown);
        double min = shown.stream().mapToDouble(MaterialPrice::getPricePerUnit).min().orElse(0);
        double max = shown.stream().mapToDouble(MaterialPrice::getPricePerUnit).max().orElse(0);
        DateTimeFormatter day = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);

        List<Bar> bars = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            MaterialPrice p = shown.get(i);
            int height = max == min ? 60 : (int) Math.round(25 + (p.getPricePerUnit() - min) / (max - min) * 75);
            bars.add(new Bar(p.getRecordedOn().format(day),
                    String.format(Locale.ROOT, "%.0f", p.getPricePerUnit()),
                    height, i == shown.size() - 1));
        }
        return bars;
    }

    @Transactional
    public Material addMaterial(String name, String category, String unit) {
        String cleanName = name == null ? "" : name.trim();
        String cleanUnit = unit == null ? "" : unit.trim();
        if (cleanName.isEmpty() || cleanName.length() > 60) {
            throw new IllegalArgumentException("Please enter a material name (up to 60 characters).");
        }
        if (!Material.CATEGORY_LABELS.containsKey(category)) {
            throw new IllegalArgumentException("Please choose a material type.");
        }
        if (cleanUnit.isEmpty() || cleanUnit.length() > 20) {
            throw new IllegalArgumentException("Please enter the unit, for example kg or litre.");
        }
        if (materialRepository.existsByNameIgnoreCase(cleanName)) {
            throw new IllegalArgumentException("\"" + cleanName + "\" is already in the list.");
        }
        return materialRepository.save(new Material(cleanName, category, cleanUnit));
    }

    @Transactional
    public MaterialPrice recordPrice(Weaver by, Long materialId, double pricePerUnit, String supplier, LocalDate date) {
        Material material = materialRepository.findById(materialId)
                .orElseThrow(() -> new IllegalArgumentException("Please choose a material."));
        if (!(pricePerUnit > 0 && pricePerUnit <= MAX_PRICE)) {
            throw new IllegalArgumentException("The price must be more than 0 and not above 1,000,000.");
        }
        LocalDate day = date == null ? LocalDate.now() : date;
        if (day.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("The date cannot be in the future.");
        }
        String cleanSupplier = supplier == null ? "" : supplier.trim();
        if (cleanSupplier.length() > 80) {
            throw new IllegalArgumentException("Please keep the supplier name under 80 characters.");
        }
        return priceRepository.save(new MaterialPrice(material, pricePerUnit, cleanSupplier, day, by));
    }

    @Transactional
    public Long deletePrice(Weaver by, Long priceId) {
        MaterialPrice price = priceRepository.findById(priceId)
                .orElseThrow(() -> new IllegalArgumentException("We could not find this price."));
        if (price.getRecordedBy() == null || !price.getRecordedBy().getId().equals(by.getId())) {
            throw new AccessDeniedException("You can only remove prices you recorded.");
        }
        Long materialId = price.getMaterial().getId();
        priceRepository.delete(price);
        return materialId;
    }
}
