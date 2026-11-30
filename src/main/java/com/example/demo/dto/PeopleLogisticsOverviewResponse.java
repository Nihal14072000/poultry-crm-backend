package com.example.demo.dto;

import java.util.List;

public record PeopleLogisticsOverviewResponse(
        List<PeopleLogisticsEmployeeResponse> employees,
        List<PeopleLogisticsTripResponse> trips,
        List<PeopleLogisticsPartyDueResponse> sellingPartiesWithDues,
        List<PeopleLogisticsPartyDueResponse> buyingPartiesToClear
) {
}
