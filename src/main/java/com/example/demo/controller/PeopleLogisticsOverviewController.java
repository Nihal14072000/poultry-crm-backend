package com.example.demo.controller;

import com.example.demo.dto.PeopleLogisticsOverviewResponse;
import com.example.demo.service.PeopleLogisticsOverviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class PeopleLogisticsOverviewController {
    private final PeopleLogisticsOverviewService service;

    public PeopleLogisticsOverviewController(PeopleLogisticsOverviewService service) {
        this.service = service;
    }

    @GetMapping("/people-logistics-overview")
    public PeopleLogisticsOverviewResponse peopleLogisticsOverview() {
        return service.getOverview();
    }
}
