package com.hmbrandt.job_management_service.report.core;

import org.springframework.security.access.AccessDeniedException;

/**
 * Punto único de autorización a nivel de recurso para los reportes. Se evalúa antes de leer datos,
 * de modo que un ID manipulado no revela si el recurso existe.
 */
public interface ReportAccessPolicy {

    /**
     * @param reportName nombre lógico del reporte (p. ej. {@code "change-order"})
     * @param resourceId ID del recurso principal del reporte
     * @throws AccessDeniedException si el usuario actual no puede ver el reporte (→ 403)
     */
    void checkCanView(String reportName, long resourceId);
}
