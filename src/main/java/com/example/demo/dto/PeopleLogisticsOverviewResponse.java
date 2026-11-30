package com.example.demo.dto;

import java.util.List;

public record PeopleLogisticsOverviewResponse(
        long employeeCount,
        long activeEmployeeCount,
        List<PeopleLogisticsTripResponse> trips,
        List<PeopleLogisticsPartyDueResponse> sellingPartiesWithDues,
        List<PeopleLogisticsPartyDueResponse> buyingPartiesToClear
) {
}
