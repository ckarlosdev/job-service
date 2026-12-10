package com.hmbrandt.job_management_service.dto.create;

import com.hmbrandt.job_management_service.dto.OrderSignatureRequestDto;
import com.hmbrandt.job_management_service.dto.OrderSignatureResponseDto;
import com.hmbrandt.job_management_service.dto.OrderTaskResponseDto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * @param adjustmentPercent porcentaje aplicado al subtotal, en puntos (8.25 = 8.25 %); 0–100, hasta 4 decimales;
 *                          null → 0. Lo valida {@code ChangeOrderServiceImpl}.
 * @param adjustmentLabel   concepto del ajuste (p. ej. "Sales Tax"), hasta 50 caracteres
 */
public record ChangeOrderCreateDto(
        Long id,
        Long jobId,
        Long employeeId,
        LocalDate orderDate,
        Integer orderNumber,
        BigDecimal amount,
        BigDecimal adjustmentPercent,
        String adjustmentLabel,
        String orderStatus,
        List<OrderTaskResponseDto> tasks,
        List<OrderSignatureRequestDto> signatures
) {}
