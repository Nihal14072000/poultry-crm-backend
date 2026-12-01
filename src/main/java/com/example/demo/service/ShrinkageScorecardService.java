package com.example.demo.service;

import com.example.demo.dto.ShrinkageScorecardResponse;
import com.example.demo.dto.ShrinkageScorecardResponse.ScorecardRow;
import com.example.demo.dto.ShrinkageScorecardResponse.Summary;
import com.example.demo.repository.ShrinkageScorecardRepository;
import com.example.demo.repository.ShrinkageScorecardRepository.SupplierTripPickup;
import com.example.demo.repository.ShrinkageScorecardRepository.TripMetrics;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ShrinkageScorecardService {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ShrinkageScorecardRepository repository;

    public ShrinkageScorecardService(ShrinkageScorecardRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public ShrinkageScorecardResponse getScorecard(LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fromDate must be on or before toDate");
        }
        long tenantId = TenantContext.requireTenantId();

        List<TripMetrics> trips = repository.fetchCompletedTripMetrics(tenantId, fromDate, toDate);
        Map<Integer, TripMetrics> tripById = new LinkedHashMap<>();
        for (TripMetrics trip : trips) {
            tripById.put(trip.tripId(), trip);
        }

        long totalTrips = trips.size();
        long loadedBirds = 0;
        long deliveredBirds = 0;
        long mortalityBirds = 0;
        BigDecimal loadedWeight = ZERO;
        BigDecimal deliveredWeight = ZERO;

        Map<String, Bucket> byDriver = new LinkedHashMap<>();
        Map<String, Bucket> byVehicle = new LinkedHashMap<>();
        Map<String, Bucket> byRoute = new LinkedHashMap<>();

        for (TripMetrics trip : trips) {
            loadedBirds += trip.loadedBirds();
            deliveredBirds += trip.deliveredBirds();
            mortalityBirds += trip.mortalityBirds();
            loadedWeight = loadedWeight.add(trip.loadedWeight());
            deliveredWeight = deliveredWeight.add(trip.deliveredWeight());

            String driverKey = trip.driverId() == null ? "unassigned" : String.valueOf(trip.driverId());
            String driverLabel = trip.driverName() != null && !trip.driverName().isBlank()
                    ? trip.driverName()
                    : "Unassigned driver";
            byDriver.computeIfAbsent(driverKey, k -> new Bucket(k, driverLabel)).add(trip);

            String vehicleKey = trip.vehicleId() == null ? "unassigned" : String.valueOf(trip.vehicleId());
            String vehicleLabel = trip.vehicleName() != null && !trip.vehicleName().isBlank()
                    ? trip.vehicleName()
                    : "Unassigned vehicle";
            byVehicle.computeIfAbsent(vehicleKey, k -> new Bucket(k, vehicleLabel)).add(trip);

            String routeLabel = trip.route() != null && !trip.route().isBlank()
                    ? trip.route().trim()
                    : "Unspecified route";
            byRoute.computeIfAbsent(routeLabel.toLowerCase(), k -> new Bucket(routeLabel, routeLabel)).add(trip);
        }

        List<SupplierTripPickup> pickups = repository.fetchCompletedSupplierPickups(tenantId, fromDate, toDate);
        Map<String, Bucket> bySupplier = buildSupplierBuckets(pickups, tripById);

        BigDecimal shrinkageWeight = loadedWeight.subtract(deliveredWeight).setScale(2, RoundingMode.HALF_UP);
        Summary summary = new Summary(
                totalTrips,
                loadedBirds,
                deliveredBirds,
                mortalityBirds,
                loadedWeight.setScale(2, RoundingMode.HALF_UP),
                deliveredWeight.setScale(2, RoundingMode.HALF_UP),
                shrinkageWeight,
                percent(shrinkageWeight, loadedWeight),
                percent(BigDecimal.valueOf(mortalityBirds), BigDecimal.valueOf(loadedBirds))
        );

        return new ShrinkageScorecardResponse(
                summary,
                toSortedRows(byDriver),
                toSortedRows(byVehicle),
                toSortedRows(byRoute),
                toSortedRows(bySupplier)
        );
    }

    private Map<String, Bucket> buildSupplierBuckets(
            List<SupplierTripPickup> rows,
            Map<Integer, TripMetrics> tripById
    ) {
        Map<String, Bucket> bySupplier = new LinkedHashMap<>();
        for (SupplierTripPickup pickup : rows) {
            TripMetrics trip = tripById.get(pickup.tripId());
            if (trip == null) {
                continue;
            }
            // Attribute trip-level delivered weight & mortality proportionally by pickup share for multi-supplier trips.
            BigDecimal weightShare = trip.loadedWeight().signum() > 0
                    ? pickup.loadedWeight().divide(trip.loadedWeight(), 6, RoundingMode.HALF_UP)
                    : ZERO;
            BigDecimal birdShare = trip.loadedBirds() > 0
                    ? BigDecimal.valueOf(pickup.loadedBirds()).divide(BigDecimal.valueOf(trip.loadedBirds()), 6, RoundingMode.HALF_UP)
                    : ZERO;

            BigDecimal deliveredWeight = trip.deliveredWeight().multiply(weightShare);
            long deliveredBirds = BigDecimal.valueOf(trip.deliveredBirds()).multiply(birdShare).setScale(0, RoundingMode.HALF_UP).longValue();
            long mortalityBirds = BigDecimal.valueOf(trip.mortalityBirds()).multiply(birdShare).setScale(0, RoundingMode.HALF_UP).longValue();

            Bucket bucket = bySupplier.computeIfAbsent(
                    String.valueOf(pickup.supplierId()),
                    k -> new Bucket(k, pickup.supplierName())
            );
            bucket.addValues(pickup.loadedBirds(), deliveredBirds, mortalityBirds, pickup.loadedWeight(), deliveredWeight);
        }
        return bySupplier;
    }

    private List<ScorecardRow> toSortedRows(Map<String, Bucket> buckets) {
        List<ScorecardRow> rows = new ArrayList<>(buckets.size());
        for (Bucket bucket : buckets.values()) {
            rows.add(bucket.toRow());
        }
        rows.sort(Comparator
                .comparing(ScorecardRow::shrinkagePct, Comparator.reverseOrder())
                .thenComparing(ScorecardRow::mortalityPct, Comparator.reverseOrder())
                .thenComparing(ScorecardRow::loadedWeight, Comparator.reverseOrder()));
        return rows;
    }

    private static BigDecimal percent(BigDecimal numerator, BigDecimal denominator) {
        if (denominator == null || denominator.signum() <= 0) {
            return ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return numerator.multiply(HUNDRED).divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private static final class Bucket {
        private final String key;
        private final String label;
        private long tripCount;
        private long loadedBirds;
        private long deliveredBirds;
        private long mortalityBirds;
        private BigDecimal loadedWeight = ZERO;
        private BigDecimal deliveredWeight = ZERO;

        private Bucket(String key, String label) {
            this.key = key;
            this.label = label;
        }

        private void add(TripMetrics trip) {
            addValues(trip.loadedBirds(), trip.deliveredBirds(), trip.mortalityBirds(), trip.loadedWeight(), trip.deliveredWeight());
        }

        private void addValues(
                long loadedBirds,
                long deliveredBirds,
                long mortalityBirds,
                BigDecimal loadedWeight,
                BigDecimal deliveredWeight
        ) {
            this.tripCount++;
            this.loadedBirds += loadedBirds;
            this.deliveredBirds += deliveredBirds;
            this.mortalityBirds += mortalityBirds;
            this.loadedWeight = this.loadedWeight.add(loadedWeight);
            this.deliveredWeight = this.deliveredWeight.add(deliveredWeight);
        }

        private ScorecardRow toRow() {
            BigDecimal lw = loadedWeight.setScale(2, RoundingMode.HALF_UP);
            BigDecimal dw = deliveredWeight.setScale(2, RoundingMode.HALF_UP);
            BigDecimal sw = lw.subtract(dw).setScale(2, RoundingMode.HALF_UP);
            return new ScorecardRow(
                    key,
                    label,
                    tripCount,
                    loadedBirds,
                    deliveredBirds,
                    mortalityBirds,
                    lw,
                    dw,
                    sw,
                    percent(sw, lw),
                    percent(BigDecimal.valueOf(mortalityBirds), BigDecimal.valueOf(loadedBirds))
            );
        }
    }
}
