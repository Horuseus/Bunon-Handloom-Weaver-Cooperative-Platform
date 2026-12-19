package com.bunon.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CountryCatalog {

    public record Destination(String name, String defaultCurrency, double baseShippingBdt, int typicalDays) {
        public boolean isInternational() {
            return !DOMESTIC.equalsIgnoreCase(name);
        }
    }

    public record Currency(String code, String symbol, double bdtPerUnit) { }

    public static final String DOMESTIC = "Bangladesh";
    public static final double HUB_CONSOLIDATION_FEE_BDT = 350.0;
    public static final double EXPORT_CUSTOMS_FEE_BDT = 450.0;

    public static final Map<String, Destination> DESTINATIONS = new LinkedHashMap<>();
    public static final Map<String, Currency> CURRENCIES = new LinkedHashMap<>();

    static {
        addDest("Bangladesh", "BDT", 120.0, 3);
        addDest("India", "INR", 1800.0, 6);
        addDest("United Arab Emirates", "USD", 2400.0, 6);
        addDest("Singapore", "USD", 2400.0, 6);
        addDest("United Kingdom", "GBP", 3200.0, 8);
        addDest("Germany", "EUR", 3200.0, 8);
        addDest("France", "EUR", 3200.0, 8);
        addDest("United States", "USD", 3500.0, 9);
        addDest("Canada", "USD", 3500.0, 9);
        addDest("Australia", "AUD", 3400.0, 8);
        addDest("Other International", "USD", 3800.0, 12);

        CURRENCIES.put("BDT", new Currency("BDT", "৳ ", 1.0));
        CURRENCIES.put("USD", new Currency("USD", "$", 120.0));
        CURRENCIES.put("GBP", new Currency("GBP", "£", 152.0));
        CURRENCIES.put("EUR", new Currency("EUR", "€", 130.0));
        CURRENCIES.put("AUD", new Currency("AUD", "A$", 78.0));
        CURRENCIES.put("INR", new Currency("INR", "₹", 1.45));
    }

    private CountryCatalog() { }

    private static void addDest(String name, String currency, double shippingBdt, int days) {
        DESTINATIONS.put(name, new Destination(name, currency, shippingBdt, days));
    }

    public static List<String> countryNames() {
        return List.copyOf(DESTINATIONS.keySet());
    }

    public static List<String> currencyCodes() {
        return List.copyOf(CURRENCIES.keySet());
    }

    public static Destination ofCountry(String country) {
        if (country == null || country.isBlank()) {
            return DESTINATIONS.get(DOMESTIC);
        }
        return DESTINATIONS.getOrDefault(country.trim(), DESTINATIONS.get("Other International"));
    }

    public static boolean isInternational(String country) {
        return ofCountry(country).isInternational();
    }

    public static Currency ofCurrency(String code) {
        if (code == null || code.isBlank()) {
            return CURRENCIES.get("BDT");
        }
        return CURRENCIES.getOrDefault(code.trim().toUpperCase(), CURRENCIES.get("USD"));
    }

    public static double fromBdt(double bdtAmount, String currencyCode) {
        Currency c = ofCurrency(currencyCode);
        return Fmt.round2(bdtAmount / c.bdtPerUnit());
    }
}
