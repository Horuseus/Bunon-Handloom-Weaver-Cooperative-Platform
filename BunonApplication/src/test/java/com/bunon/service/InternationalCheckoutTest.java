package com.bunon.service;

import com.bunon.model.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InternationalCheckoutTest {

    @Test
    void countryCatalogIdentifiesDomesticVsInternational() {
        assertFalse(CountryCatalog.isInternational("Bangladesh"));
        assertFalse(CountryCatalog.isInternational(null));
        assertTrue(CountryCatalog.isInternational("United Kingdom"));
        assertTrue(CountryCatalog.isInternational("United States"));
        assertEquals("GBP", CountryCatalog.ofCountry("United Kingdom").defaultCurrency());
    }

    @Test
    void moneyFormatterIncludesForeignEstimateWhenNotBdt() {
        assertEquals("৳ 8,500.00", Fmt.money(8500, "BDT"));
        String usd = Fmt.money(12000, "USD");
        assertTrue(usd.startsWith("৳ 12,000.00"));
        assertTrue(usd.contains("$100.00"));
    }

    @Test
    void orderCalculatesInternationalTotalsWithCustomsFee() {
        Order order = new Order(null, "22 Baker Street", null);
        order.setInternationalDetails("United Kingdom", "London", "SW1A 1AA", "GBP");
        order.setTotals(8500, 3200, CountryCatalog.EXPORT_CUSTOMS_FEE_BDT);

        assertTrue(order.isInternational());
        assertEquals("United Kingdom", order.getDeliveryCountry());
        assertEquals("GBP", order.getCurrency());
        assertEquals(12150.0, order.getGrandTotal());
        assertTrue(order.getFormattedDeliveryAddress().contains("London"));
        assertTrue(order.getFormattedDeliveryAddress().contains("United Kingdom"));
    }
}
