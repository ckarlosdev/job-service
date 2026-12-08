package com.hmbrandt.job_management_service.dto.cost;

import java.math.BigDecimal;

public record CostLineResponse(
        Long id,
        String category,
        String description,
        BigDecimal quantity,
        BigDecimal hours,
        BigDecimal rate,
        BigDecimal total
) {}
