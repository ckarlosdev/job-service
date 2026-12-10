package com.hmbrandt.job_management_service.dto.cost;

import java.math.BigDecimal;
import java.util.List;

/**
 * Estado completo de los costos del change order: las líneas existentes que no
 * vengan en el payload (incluidas las de tareas omitidas) se eliminan.
 * Líneas, ajuste y {@code amount} se guardan en la misma transacción.
 *
 * @param adjustmentPercent porcentaje aplicado al subtotal, en puntos (8.25 = 8.25 %); 0–100, hasta 4 decimales;
 *                          null = se conservan el porcentaje y la etiqueta guardados
 * @param adjustmentLabel   concepto del ajuste (p. ej. "Sales Tax"), hasta 50 caracteres; vacío → null.
 *                          Solo se aplica cuando viene {@code adjustmentPercent}
 */
public record ChangeOrderCostsUpdateRequest(
        List<TaskCostsRequest> tasks,
        BigDecimal adjustmentPercent,
        String adjustmentLabel
) {}
