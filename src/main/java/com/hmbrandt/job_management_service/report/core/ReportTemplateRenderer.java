package com.hmbrandt.job_management_service.report.core;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.exceptions.TemplateEngineException;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/**
 * Renderiza las plantillas de {@code classpath:/reports/templates/} a XHTML con Thymeleaf.
 * <p>
 * Usa un {@link TemplateEngine} propio (Thymeleaf core, sin el starter de Spring MVC) para no registrar
 * ViewResolvers en esta API REST. Los valores se insertan con {@code th:text}, que escapa el contenido:
 * los datos de entrada nunca se interpretan como HTML.
 */
@Component
public class ReportTemplateRenderer {

    static final String TEMPLATES_LOCATION = "reports/templates/";

    /** Formato de fechas y números de los documentos (montos en USD). */
    private static final Locale REPORT_LOCALE = Locale.US;

    private final TemplateEngine templateEngine;
    private final String companyName;

    public ReportTemplateRenderer(@Value("${application.report.company-name:HMBrandt}") String companyName) {
        this.companyName = companyName;
        this.templateEngine = new TemplateEngine();
        this.templateEngine.setTemplateResolver(templateResolver());
    }

    /**
     * @return XHTML bien formado (requisito del conversor a PDF). Además del modelo, la plantilla recibe
     * {@code brand.companyName} para el encabezado común.
     */
    public String render(String templateName, Map<String, Object> model) {
        Context context = new Context(REPORT_LOCALE);
        context.setVariables(model);
        context.setVariable("brand", new Brand(companyName));
        try {
            return templateEngine.process(templateName, context);
        } catch (TemplateEngineException ex) {
            throw new ReportGenerationException("Could not render report template '" + templateName + "'", ex);
        }
    }

    private static ClassLoaderTemplateResolver templateResolver() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix(TEMPLATES_LOCATION);
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setCacheable(true);
        resolver.setCheckExistence(true);
        return resolver;
    }

    /** Datos de marca comunes a todos los reportes. */
    public record Brand(String companyName) {
    }
}
