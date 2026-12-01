package com.example.demo.controller;

import com.example.demo.dto.ShrinkageScorecardResponse;
import com.example.demo.service.ShrinkageScorecardService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/analytics/shrinkage-scorecard")
public class ShrinkageScorecardController {
    private final ShrinkageScorecardService service;

    public ShrinkageScorecardController(ShrinkageScorecardService service) {
        this.service = service;
    }

    @GetMapping
    public ShrinkageScorecardResponse getScorecard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate
    ) {
        return service.getScorecard(fromDate, toDate);
    }
}
