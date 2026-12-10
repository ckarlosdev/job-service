package com.hmbrandt.job_management_service.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * @param adjustmentPercent porcentaje aplicado al subtotal, en puntos (8.25 = 8.25 %); 0–100, hasta 4 decimales;
 *                          null → se conservan el porcentaje y la etiqueta guardados.
 *                          Lo valida {@code ChangeOrderServiceImpl}.
 * @param adjustmentLabel   concepto del ajuste (p. ej. "Sales Tax"), hasta 50 caracteres;
 *                          solo se aplica si viene el porcentaje
 */
public record ChangeOrderUpdateDTO(
        Long employeeId,
        LocalDate orderDate,
        Integer orderNumber,
        BigDecimal amount,
        BigDecimal adjustmentPercent,
        String adjustmentLabel,
        String orderStatus,
        List<OrderTaskResponseDto>tasks,
        List<OrderSignatureRequestDto> signatures
) {}
