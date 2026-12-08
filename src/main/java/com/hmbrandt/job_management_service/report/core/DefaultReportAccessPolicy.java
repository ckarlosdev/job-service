package com.hmbrandt.job_management_service.report.core;

import org.springframework.stereotype.Component;

/**
 * Política actual: la misma que el resto de endpoints de change orders. La autenticación (JWT en producción)
 * la exige {@code SecurityConfig}, y hoy no existen reglas por recurso (roles, propietario).
 * <p>
 * Para endurecerla, reemplazar este bean por una implementación que lea los claims del JWT y lance
 * {@link org.springframework.security.access.AccessDeniedException}; nada más del módulo cambia.
 */
@Component
public class DefaultReportAccessPolicy implements ReportAccessPolicy {

    @Override
    public void checkCanView(String reportName, long resourceId) {
        // Sin reglas a nivel de recurso por ahora: ver Javadoc de la clase.
    }
}
