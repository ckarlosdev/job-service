package com.hmbrandt.job_management_service.dto.cost;

import java.math.BigDecimal;
import java.util.List;

public record ChangeOrderCostsResponse(
        Long changeOrderId,
        BigDecimal amount,
        List<TaskCostsResponse> tasks
) {}
