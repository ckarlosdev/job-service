package com.hmbrandt.job_management_service.dto.cost;

import java.math.BigDecimal;
import java.util.List;

public record TaskCostsResponse(
        Long taskId,
        BigDecimal subtotal,
        List<CostLineResponse> lines
) {}
