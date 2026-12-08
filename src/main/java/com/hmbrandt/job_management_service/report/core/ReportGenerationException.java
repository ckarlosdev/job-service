package com.hmbrandt.job_management_service.report.core;

/** Fallo técnico al generar un reporte (plantilla, renderizado o escritura del PDF). Se responde con 500. */
public class ReportGenerationException extends RuntimeException {

    public ReportGenerationException(String message, Throwable cause) {
        super(message, cause);
    }
}
