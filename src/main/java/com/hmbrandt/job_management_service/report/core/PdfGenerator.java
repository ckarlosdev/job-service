package com.hmbrandt.job_management_service.report.core;

import java.util.Map;

/**
 * Genera un documento PDF a partir de una plantilla y de un modelo de datos ya preparado (DTOs del reporte).
 * Abstrae la tecnología de generación: los reportes no conocen ni Thymeleaf ni OpenHTMLtoPDF.
 */
public interface PdfGenerator {

    /**
     * @param templateName nombre lógico de la plantilla, relativo a {@code classpath:/reports/templates/}
     *                     y sin extensión (p. ej. {@code "change-order"})
     * @param model        variables disponibles en la plantilla; nunca entidades JPA
     * @return bytes del PDF generado
     * @throws ReportGenerationException si la plantilla o el renderizado fallan
     */
    byte[] generate(String templateName, Map<String, Object> model);
}
