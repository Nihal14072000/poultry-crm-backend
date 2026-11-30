package com.example.demo.dto;

import java.time.LocalDate;

public record PeopleLogisticsTripResponse(
        Integer id,
        LocalDate date,
        Integer vehicleId,
        String vehicleName,
        Integer driverId,
        String driverName,
        String route,
        String status
) {
}
