package com.hmbrandt.job_management_service.entity;

import java.util.Locale;
import java.util.Optional;

public enum CostCategory {
    FOREMAN,
    LABOR,
    EQUIPMENT,
    TOOL,
    DUMPSTER,
    MATERIAL,
    OTHER;

    /** Devuelve la categoría (sin distinguir mayúsculas) o vacío si es nula, vacía o no válida. */
    public static Optional<CostCategory> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(CostCategory.valueOf(value.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
