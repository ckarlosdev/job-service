package com.hmbrandt.job_management_service.dto.cost;

import java.math.BigDecimal;
import java.util.List;

/**
 * Costos del change order con sus totales, todos calculados por el servidor a partir de las líneas:
 * {@code subtotal = Σ tasks[].subtotal},
 * {@code adjustmentAmount = round(subtotal × adjustmentPercent / 100, 2, HALF_UP)},
 * {@code amount = subtotal + adjustmentAmount}.
 *
 * @param adjustmentPercent en puntos porcentuales (8.25 = 8.25 %); 0 si no hay ajuste
 * @param adjustmentLabel   concepto del ajuste (p. ej. "Sales Tax"); null si no se indicó
 */
public record ChangeOrderCostsResponse(
        Long changeOrderId,
        BigDecimal subtotal,
        BigDecimal adjustmentPercent,
        String adjustmentLabel,
        BigDecimal adjustmentAmount,
        BigDecimal amount,
        List<TaskCostsResponse> tasks
) {}
