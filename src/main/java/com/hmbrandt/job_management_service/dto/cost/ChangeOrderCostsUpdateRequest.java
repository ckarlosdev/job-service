package com.hmbrandt.job_management_service.dto.cost;

import java.util.List;

/**
 * Estado completo de los costos del change order: las líneas existentes que no
 * vengan en el payload (incluidas las de tareas omitidas) se eliminan.
 */
public record ChangeOrderCostsUpdateRequest(
        List<TaskCostsRequest> tasks
) {}
