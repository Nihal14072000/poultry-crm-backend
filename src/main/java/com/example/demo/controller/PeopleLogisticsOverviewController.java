package com.example.demo.controller;

import com.example.demo.dto.PeopleLogisticsOverviewResponse;
import com.example.demo.dto.RecentTripsPageResponse;
import com.example.demo.service.PeopleLogisticsOverviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class PeopleLogisticsOverviewController {
    private final PeopleLogisticsOverviewService service;

    public PeopleLogisticsOverviewController(PeopleLogisticsOverviewService service) {
        this.service = service;
    }

    @GetMapping("/people-logistics-overview/recent-trips")
    public RecentTripsPageResponse recentTrips(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return service.getRecentTrips(page, size);
    }

    @GetMapping("/people-logistics-overview")
    public PeopleLogisticsOverviewResponse peopleLogisticsOverview(
            @RequestParam(defaultValue = "true") boolean includeEmployees,
            @RequestParam(defaultValue = "true") boolean includeTrips,
            @RequestParam(defaultValue = "true") boolean includeSellingParties,
            @RequestParam(defaultValue = "true") boolean includeBuyingParties
    ) {
        return service.getOverview(includeEmployees, includeTrips, includeSellingParties, includeBuyingParties);
    }
}
