package com.bunon.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Small helpers that turn numbers into the text shown on screen (Taka amounts, foreign estimates, and quantities). */
public final class Fmt {

    private Fmt() { }

    public static String taka(double amount) {
        return "৳ " + String.format(Locale.ROOT, "%,.2f", amount);
    }

    public static String taka(BigDecimal amount) {
        return "৳ " + String.format(Locale.ROOT, "%,.2f", amount);
    }

    public static String takaWhole(double amount) {
        return "৳ " + String.format(Locale.ROOT, "%,.0f", amount);
    }

    public static String money(double bdtAmount, String currencyCode) {
        CountryCatalog.Currency c = CountryCatalog.ofCurrency(currencyCode);
        if ("BDT".equals(c.code())) {
            return taka(bdtAmount);
        }
        double converted = CountryCatalog.fromBdt(bdtAmount, c.code());
        return taka(bdtAmount) + " (≈ " + c.symbol() + String.format(Locale.ROOT, "%,.2f", converted) + ")";
    }

    public static String moneyShort(double bdtAmount, String currencyCode) {
        CountryCatalog.Currency c = CountryCatalog.ofCurrency(currencyCode);
        if ("BDT".equals(c.code())) {
            return takaWhole(bdtAmount);
        }
        double converted = CountryCatalog.fromBdt(bdtAmount, c.code());
        return takaWhole(bdtAmount) + " (≈ " + c.symbol() + String.format(Locale.ROOT, "%,.2f", converted) + ")";
    }

    public static double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static String qty(double quantity) {
        return BigDecimal.valueOf(quantity).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
