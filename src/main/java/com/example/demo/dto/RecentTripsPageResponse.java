package com.example.demo.dto;

import java.util.List;

public record RecentTripsPageResponse(
        List<PeopleLogisticsTripResponse> content,
        int number,
        int size,
        long totalElements,
        int totalPages,
        long activeTrips
) {
}
