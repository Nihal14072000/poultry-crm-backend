package com.example.demo.dto;

import java.math.BigDecimal;

public record PeopleLogisticsPartyDueResponse(
        Integer id,
        String name,
        String contact,
        String location,
        BigDecimal due
) {
}
