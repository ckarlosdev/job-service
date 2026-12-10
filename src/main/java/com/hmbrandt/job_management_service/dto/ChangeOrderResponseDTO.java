package com.hmbrandt.job_management_service.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record ChangeOrderResponseDTO(
        Long id,
        Long jobId,
        Long employeeId,
        LocalDate orderDate,
        Integer orderNumber,
        BigDecimal amount,
        BigDecimal adjustmentPercent,
        String adjustmentLabel,
        String orderStatus,
        String createdBy,
        LocalDateTime createdAt,
        List<OrderTaskResponseDto> tasks,
        List<OrderSignatureResponseDto> signatures
) {}
