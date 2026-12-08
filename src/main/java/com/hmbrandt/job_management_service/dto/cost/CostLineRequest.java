package com.hmbrandt.job_management_service.dto.cost;

import java.math.BigDecimal;

/**
 * Línea de costo enviada por el cliente. {@code id == null} crea una línea nueva.
 * El total no se recibe: lo calcula el servidor.
 */
public record CostLineRequest(
        Long id,
        String category,
        String description,
        BigDecimal quantity,
        BigDecimal hours,
        BigDecimal rate
) {}
