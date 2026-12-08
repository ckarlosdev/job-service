package com.hmbrandt.job_management_service.report.core;

import java.util.Objects;

/**
 * Resultado de generar un reporte, independiente del transporte HTTP: puede devolverse en una respuesta,
 * o en el futuro guardarse en un almacenamiento persistente o producirse desde un proceso asíncrono.
 *
 * @param content  bytes del documento
 * @param fileName nombre de archivo sugerido, ya saneado (solo caracteres seguros para un header HTTP)
 */
public record GeneratedReport(byte[] content, String fileName) {

    public static final String PDF_CONTENT_TYPE = "application/pdf";

    public GeneratedReport {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(fileName, "fileName");
    }
}
