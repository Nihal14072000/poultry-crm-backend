package com.example.demo.dto;

import java.time.LocalDate;

public record PeopleLogisticsTripResponse(
        Integer id,
        String tripNumber,
        LocalDate date,
        Integer vehicleId,
        String vehicleName,
        Integer driverId,
        String driverName,
        String route,
        String status
) {
    public PeopleLogisticsTripResponse(
            Integer id,
            LocalDate date,
            Integer vehicleId,
            String vehicleName,
            Integer driverId,
            String driverName,
            String route,
            String status
    ) {
        this(id, null, date, vehicleId, vehicleName, driverId, driverName, route, status);
    }
}
