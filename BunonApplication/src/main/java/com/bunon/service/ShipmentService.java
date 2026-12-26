package com.bunon.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bunon.model.CountryCatalog;
import com.bunon.model.Courier;
import com.bunon.model.Order;
import com.bunon.model.Shipment;
import com.bunon.model.SubOrder;
import com.bunon.model.User;
import com.bunon.repository.CourierRepository;
import com.bunon.repository.ShipmentRepository;
import com.bunon.repository.SubOrderRepository;
import com.bunon.repository.UserRepository;

/**
 * F18 - Smart Courier Recommendation & Delay Alerts (supports both domestic Bangladesh couriers
 * and international export couriers for overseas customers).
 */
@Service
public class ShipmentService {

    public static final int MIN_HISTORY = 3;
    public static final int BUSY_LIMIT = 5;
    public static final double OUT_OF_AREA_FEE = 40.0;
    public static final int OUT_OF_AREA_DAYS = 2;

    private static final List<String> DISTRICTS = List.of(
            "Bagerhat", "Bandarban", "Barguna", "Barishal", "Bhola", "Bogura", "Brahmanbaria", "Chandpur",
            "Chapainawabganj", "Chattogram", "Chuadanga", "Cox's Bazar", "Cumilla", "Dhaka", "Dinajpur", "Faridpur",
            "Feni", "Gaibandha", "Gazipur", "Gopalganj", "Habiganj", "Jamalpur", "Jashore", "Jhalokati", "Jhenaidah",
            "Joypurhat", "Khagrachhari", "Khulna", "Kishoreganj", "Kurigram", "Kushtia", "Lakshmipur", "Lalmonirhat",
            "Madaripur", "Magura", "Manikganj", "Meherpur", "Moulvibazar", "Munshiganj", "Mymensingh", "Naogaon",
            "Narail", "Narayanganj", "Narsingdi", "Natore", "Netrokona", "Nilphamari", "Noakhali", "Pabna",
            "Panchagarh", "Patuakhali", "Pirojpur", "Rajbari", "Rajshahi", "Rangamati", "Rangpur", "Satkhira",
            "Shariatpur", "Sherpur", "Sirajganj", "Sunamganj", "Sylhet", "Tangail", "Thakurgaon");

    private static final Map<String, String> ALIASES = Map.of(
            "Chittagong", "Chattogram", "Comilla", "Cumilla", "Barisal", "Barishal",
            "Bogra", "Bogura", "Jessore", "Jashore", "Coxs Bazar", "Cox's Bazar");

    public record Recommendation(Courier courier, int score, double fee, int expectedDays, int onTimePercent,
                                 int historyCount, boolean usesHistory, String risk, String reason) { }

    public record Advice(String origin, String destination, boolean international, List<Recommendation> options) { }

    public record Alert(Shipment shipment, String level, String text) { }

    public record CourierStat(Courier courier, int delivered, int onTime, int percent, long active) { }

    private final ShipmentRepository shipmentRepository;
    private final CourierRepository courierRepository;
    private final SubOrderRepository subOrderRepository;
    private final UserRepository userRepository;
    private final PaymentService paymentService;

    public ShipmentService(ShipmentRepository shipmentRepository, CourierRepository courierRepository,
                           SubOrderRepository subOrderRepository, UserRepository userRepository,
                           PaymentService paymentService) {
        this.shipmentRepository = shipmentRepository;
        this.courierRepository = courierRepository;
        this.subOrderRepository = subOrderRepository;
        this.userRepository = userRepository;
        this.paymentService = paymentService;
    }

    public Shipment find(Long subOrderId) {
        return shipmentRepository.findBySubOrderId(subOrderId).orElse(null);
    }

    public List<SubOrder> readyToDispatch() {
        List<SubOrder> ready = new ArrayList<>();
        for (SubOrder sub : subOrderRepository.findByStatusAndOrderIsNotNull(SubOrder.COMPLETED)) {
            if (!shipmentRepository.existsBySubOrderId(sub.getId())) {
                ready.add(sub);
            }
        }
        ready.sort(Comparator.comparing(SubOrder::getId));
        return ready;
    }

    public List<Alert> alerts() {
        LocalDate today = LocalDate.now();
        List<Alert> late = new ArrayList<>();
        List<Alert> soon = new ArrayList<>();
        List<Alert> risky = new ArrayList<>();
        for (Shipment s : shipmentRepository.findByStatusNot(Shipment.DELIVERED)) {
            String who = "Parcel " + s.getTrackingNumber() + " (order #" + s.getSubOrder().getId() + ") with "
                    + s.getCourier().getName();
            String level = s.alertLevel(today);
            if ("LATE".equals(level)) {
                long days = s.daysLate(today);
                late.add(new Alert(s, "LATE", who + " is " + days + (days == 1 ? " day" : " days")
                        + " late. It was due on " + s.getExpectedOn() + ". Please call the courier."));
            } else if ("DUE_SOON".equals(level)) {
                soon.add(new Alert(s, "DUE_SOON", who + " is due " + (s.getExpectedOn().equals(today) ? "today" : "tomorrow")
                        + " and has not been delivered yet."));
            } else if (Shipment.HIGH.equals(s.getRiskAtDispatch())) {
                risky.add(new Alert(s, "AT_RISK", who + " was flagged as high delay risk: " + s.getRiskReason()));
            }
        }
        List<Alert> all = new ArrayList<>(late);
        all.addAll(soon);
        all.addAll(risky);
        return all;
    }

    public long alertCount() {
        return alerts().stream().filter(a -> !"AT_RISK".equals(a.level())).count();
    }

    public List<CourierStat> courierStats() {
        List<CourierStat> stats = new ArrayList<>();
        for (Courier c : courierRepository.findByActiveTrueOrderByNameAsc()) {
            List<Shipment> done = shipmentRepository.findByCourierIdAndStatus(c.getId(), Shipment.DELIVERED);
            int onTime = (int) done.stream().filter(Shipment::wasOnTime).count();
            int percent = done.isEmpty() ? c.getBaselineOnTimePercent() : Math.round(100f * onTime / done.size());
            stats.add(new CourierStat(c, done.size(), onTime, percent,
                    shipmentRepository.countByCourierIdAndStatusNot(c.getId(), Shipment.DELIVERED)));
        }
        return stats;
    }

    public Advice recommend(SubOrder sub) {
        Order order = sub.getOrder();
        boolean intl = order != null && order.isInternational();
        String origin = sub.getWeaver() == null ? null : districtIn(sub.getWeaver().getDistrict());
        String country = order == null ? CountryCatalog.DOMESTIC : order.getDeliveryCountry();
        String destination;
        if (intl) {
            String city = order.getDeliveryCity();
            destination = (city != null && !city.isBlank()) ? city + ", " + country : country;
        } else {
            destination = order == null ? null : districtIn(order.getDeliveryAddress());
        }
        boolean sameDistrict = !intl && origin != null && origin.equalsIgnoreCase(destination);

        List<Courier> couriers = courierRepository.findByActiveTrueOrderByNameAsc().stream()
                .filter(c -> c.isInternational() == intl)
                .toList();

        List<double[]> numbers = new ArrayList<>();
        double minFee = Double.MAX_VALUE;
        double minDays = Double.MAX_VALUE;

        for (Courier c : couriers) {
            boolean originOk = intl || origin == null || c.coversDistrict(origin);
            boolean destOk = intl ? c.coversDestination(country, null) : (destination == null || c.coversDistrict(destination));
            double fee = c.getBaseFee() + (destOk ? 0 : OUT_OF_AREA_FEE);
            double days = c.getStandardDays();
            if (sameDistrict) {
                days = Math.max(1, days - 1);
            }
            if (!destOk) {
                days += OUT_OF_AREA_DAYS;
            }

            List<Shipment> done = shipmentRepository.findByCourierIdAndStatus(c.getId(), Shipment.DELIVERED);
            int onTimeCount = (int) done.stream().filter(Shipment::wasOnTime).count();
            double onTime = done.size() >= MIN_HISTORY ? Math.round(100.0 * onTimeCount / done.size())
                    : c.getBaselineOnTimePercent();
            long busy = shipmentRepository.countByCourierIdAndStatusNot(c.getId(), Shipment.DELIVERED);

            numbers.add(new double[]{fee, days, onTime, done.size(), busy, originOk ? 1 : 0, destOk ? 1 : 0});
            minFee = Math.min(minFee, fee);
            minDays = Math.min(minDays, days);
        }

        List<Recommendation> options = new ArrayList<>();
        for (int i = 0; i < couriers.size(); i++) {
            Courier c = couriers.get(i);
            double[] n = numbers.get(i);
            double fee = n[0], days = n[1], onTime = n[2];
            int history = (int) n[3];
            long busy = (long) n[4];
            boolean originOk = n[5] == 1, destOk = n[6] == 1;

            double score = (originOk ? 15 : 0) + (destOk ? 15 : 0)
                    + 0.40 * onTime
                    + 15.0 * minDays / days
                    + 15.0 * minFee / fee;

            String risk = Shipment.LOW;
            List<String> why = new ArrayList<>();
            if (!destOk) {
                risk = higher(risk, Shipment.HIGH);
                why.add("does not serve " + destination);
            }
            if (onTime < 60) {
                risk = higher(risk, Shipment.HIGH);
                why.add("only " + (int) onTime + "% of its parcels arrive on time");
            } else if (onTime < 80) {
                risk = higher(risk, Shipment.MEDIUM);
                why.add((int) onTime + "% of its parcels arrive on time");
            }
            if (!originOk) {
                risk = higher(risk, Shipment.MEDIUM);
                why.add("does not usually collect from " + origin);
            }
            if (busy >= BUSY_LIMIT) {
                risk = higher(risk, Shipment.MEDIUM);
                why.add("already carrying " + busy + " Bunon parcels");
            }
            String defaultReason = intl
                    ? "Handles international export from Dhaka hub with a strong on-time record."
                    : "Serves this route and has a good on-time record.";
            String reason = why.isEmpty() ? defaultReason : String.join("; ", why) + ".";

            options.add(new Recommendation(c, (int) Math.round(score), fee, (int) days, (int) onTime,
                    history, history >= MIN_HISTORY, risk, reason));
        }
        options.sort(Comparator.comparingInt(Recommendation::score).reversed());
        return new Advice(intl ? "Dhaka Export Hub (" + (origin != null ? origin : "BD") + ")" : origin,
                destination, intl, options);
    }

    @Transactional
    public Shipment dispatch(Long subOrderId, Long courierId, String trackingNumber, LocalDate dispatchedOn,
                             String adminEmail) {
        SubOrder sub = subOrderRepository.findById(subOrderId)
                .orElseThrow(() -> new IllegalArgumentException("We could not find that order."));
        if (sub.getOrder() == null) {
            throw new IllegalArgumentException("Only customer orders can be dispatched.");
        }
        if (!SubOrder.COMPLETED.equals(sub.getStatus())) {
            throw new IllegalArgumentException("This order is not finished yet. The weaver must complete all four stages first.");
        }
        if (shipmentRepository.existsBySubOrderId(subOrderId)) {
            throw new IllegalArgumentException("A parcel was already recorded for this order.");
        }
        if (!paymentService.isFullyPaid(sub)) {
            throw new IllegalArgumentException("The customer has not paid every production stage yet. Dispatch after the payment is complete.");
        }
        Courier courier = courierRepository.findById(courierId)
                .orElseThrow(() -> new IllegalArgumentException("Please choose a courier."));
        if (!courier.isActive()) {
            throw new IllegalArgumentException("That courier is not available.");
        }
        boolean intl = sub.getOrder().isInternational();
        if (courier.isInternational() != intl) {
            throw new IllegalArgumentException(intl
                    ? "Please choose an international export courier for an overseas order."
                    : "Please choose a domestic courier for a Bangladesh delivery.");
        }
        String tracking = trackingNumber == null ? "" : trackingNumber.trim().toUpperCase();
        if (!tracking.matches("[A-Z0-9-]{5,30}")) {
            throw new IllegalArgumentException("The tracking number must be 5 to 30 letters, numbers or dashes.");
        }
        if (shipmentRepository.existsByTrackingNumber(tracking)) {
            throw new IllegalArgumentException("This tracking number is already used for another parcel.");
        }
        LocalDate today = LocalDate.now();
        LocalDate sent = dispatchedOn == null ? today : dispatchedOn;
        if (sent.isAfter(today)) {
            throw new IllegalArgumentException("The dispatch date cannot be in the future.");
        }
        if (sub.getOrder().getPlacedOn() != null && sent.isBefore(sub.getOrder().getPlacedOn().toLocalDate())) {
            throw new IllegalArgumentException("The dispatch date cannot be before the order was placed.");
        }

        Recommendation chosen = recommend(sub).options().stream()
                .filter(r -> r.courier().getId().equals(courierId)).findFirst().orElseThrow();
        User admin = userRepository.findByEmail(adminEmail).orElseThrow();
        Shipment saved = shipmentRepository.save(new Shipment(sub, courier, tracking, sent,
                sent.plusDays(chosen.expectedDays()), chosen.risk(), chosen.reason(), admin));

        sub.setShipment(saved);
        return saved;
    }

    @Transactional
    public void updateStatus(Long shipmentId, String status, LocalDate deliveredOn) {
        Shipment shipment = shipmentRepository.findById(shipmentId)
                .orElseThrow(() -> new IllegalArgumentException("We could not find that parcel."));
        if (shipment.isDelivered()) {
            throw new IllegalArgumentException("This parcel is already delivered.");
        }
        if (Shipment.IN_TRANSIT.equals(status)) {
            if (!Shipment.DISPATCHED.equals(shipment.getStatus())) {
                throw new IllegalArgumentException("This parcel is already in transit.");
            }
            shipment.setStatus(Shipment.IN_TRANSIT);
        } else if (Shipment.DELIVERED.equals(status)) {
            LocalDate today = LocalDate.now();
            LocalDate date = deliveredOn == null ? today : deliveredOn;
            if (date.isAfter(today)) {
                throw new IllegalArgumentException("The delivery date cannot be in the future.");
            }
            if (date.isBefore(shipment.getDispatchedOn())) {
                throw new IllegalArgumentException("The delivery date cannot be before the dispatch date.");
            }
            shipment.setStatus(Shipment.DELIVERED);
            shipment.setDeliveredOn(date);
        } else {
            throw new IllegalArgumentException("Please choose a status.");
        }
        shipmentRepository.save(shipment);
    }

    static String districtIn(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        for (String district : DISTRICTS) {
            if (contains(text, district)) {
                return district;
            }
        }
        for (Map.Entry<String, String> alias : ALIASES.entrySet()) {
            if (contains(text, alias.getKey())) {
                return alias.getValue();
            }
        }
        return null;
    }

    private static boolean contains(String text, String word) {
        return Pattern.compile("\\b" + Pattern.quote(word) + "\\b", Pattern.CASE_INSENSITIVE).matcher(text).find();
    }

    private static String higher(String a, String b) {
        return rank(b) > rank(a) ? b : a;
    }

    private static int rank(String risk) {
        return switch (risk) {
            case Shipment.HIGH -> 2;
            case Shipment.MEDIUM -> 1;
            default -> 0;
        };
    }
}
