package com.hmbrandt.job_management_service.dto.cost;

import java.util.List;

public record TaskCostsRequest(
        Long taskId,
        List<CostLineRequest> lines
) {}
