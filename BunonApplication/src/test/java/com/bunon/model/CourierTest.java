package com.bunon.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** F18 - domestic and international courier coverage rules. */
class CourierTest {

    @Test
    void listedDistrictsAreCoveredIgnoringCase() {
        Courier c = new Courier("Test", "Dhaka, Tangail", 100, 2, 80);
        assertTrue(c.coversDistrict("dhaka"));
        assertTrue(c.coversDistrict("Tangail"));
        assertFalse(c.coversDistrict("Sylhet"));
    }

    @Test
    void allMeansEveryDistrict() {
        Courier c = new Courier("Test", "ALL", 100, 2, 80);
        assertTrue(c.coversDistrict("Sylhet"));
    }

    @Test
    void blankDistrictIsNeverCovered() {
        Courier c = new Courier("Test", "ALL", 100, 2, 80);
        assertFalse(c.coversDistrict(null));
        assertFalse(c.coversDistrict(" "));
    }

    @Test
    void internationalAndDomesticCouriersStaySeparated() {
        Courier domestic = new Courier("SA Paribahan", "ALL", 160, 3, 82, false);
        Courier intl = new Courier("DHL Express International", "WORLDWIDE", 3500, 6, 94, true);

        assertTrue(domestic.coversDestination("Bangladesh", "Dhaka"));
        assertFalse(domestic.coversDestination("United Kingdom", null));

        assertTrue(intl.coversDestination("United Kingdom", null));
        assertFalse(intl.coversDestination("Bangladesh", "Dhaka"));
    }
}
