package com.example.demo.dto;

import java.math.BigDecimal;
import java.util.List;

public record ShrinkageScorecardResponse(
        Summary summary,
        List<ScorecardRow> byDriver,
        List<ScorecardRow> byVehicle,
        List<ScorecardRow> byRoute,
        List<ScorecardRow> bySupplier
) {
    public record Summary(
            long totalTrips,
            long loadedBirds,
            long deliveredBirds,
            long mortalityBirds,
            BigDecimal loadedWeight,
            BigDecimal deliveredWeight,
            BigDecimal shrinkageWeight,
            BigDecimal shrinkagePct,
            BigDecimal mortalityPct
    ) {}

    public record ScorecardRow(
            String key,
            String label,
            long tripCount,
            long loadedBirds,
            long deliveredBirds,
            long mortalityBirds,
            BigDecimal loadedWeight,
            BigDecimal deliveredWeight,
            BigDecimal shrinkageWeight,
            BigDecimal shrinkagePct,
            BigDecimal mortalityPct
    ) {}
}
