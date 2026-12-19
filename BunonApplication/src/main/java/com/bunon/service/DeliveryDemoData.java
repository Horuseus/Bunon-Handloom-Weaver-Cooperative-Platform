package com.bunon.service;

import com.bunon.model.Courier;
import com.bunon.repository.CourierRepository;
import org.springframework.stereotype.Component;

/**
 * Demo data for F18: domestic couriers (Sundarban, SA Paribahan, RedX) and international export couriers
 * (DHL Express, FedEx International, Bangladesh Post EMS). Seeded idempotently by name.
 */
@Component
public class DeliveryDemoData {

    private final CourierRepository courierRepository;

    public DeliveryDemoData(CourierRepository courierRepository) {
        this.courierRepository = courierRepository;
    }

    public void seed() {
        ensure("Sundarban Courier Service",
                "Dhaka,Chattogram,Rajshahi,Khulna,Sylhet,Rangpur,Barishal,Mymensingh,Tangail,Sirajganj,Bogura,Cumilla,Gazipur,Narayanganj",
                140, 3, 88, false);
        ensure("SA Paribahan", "ALL", 160, 3, 82, false);
        ensure("RedX", "Dhaka,Gazipur,Narayanganj,Chattogram,Tangail,Cumilla", 110, 2, 74, false);

        // International export couriers for overseas customers
        ensure("DHL Express International", "WORLDWIDE", 3500, 6, 94, true);
        ensure("FedEx International Priority", "WORLDWIDE", 3200, 7, 91, true);
        ensure("Bangladesh Post EMS", "WORLDWIDE", 1800, 14, 76, true);
    }

    private void ensure(String name, String coverage, double baseFee, int days, int onTime, boolean international) {
        if (!courierRepository.existsByNameIgnoreCase(name)) {
            courierRepository.save(new Courier(name, coverage, baseFee, days, onTime, international));
        }
    }
}
