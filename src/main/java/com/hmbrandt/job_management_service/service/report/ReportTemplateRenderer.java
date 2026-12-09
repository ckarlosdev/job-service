package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.exception.ReportGenerationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.exceptions.TemplateEngineException;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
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

    private static final Logger log = LoggerFactory.getLogger(ReportTemplateRenderer.class);

    static final String TEMPLATES_LOCATION = "reports/templates/";
    static final String DEFAULT_LOGO_LOCATION = "reports/images/hmb-logo.png";

    /** Formato de fechas y números de los documentos (montos en USD). */
    private static final Locale REPORT_LOCALE = Locale.US;

    private final TemplateEngine templateEngine;
    private final Brand brand;

    @Autowired
    public ReportTemplateRenderer(@Value("${application.report.company-name:HMBrandt}") String companyName,
                                  @Value("${application.report.logo-path:" + DEFAULT_LOGO_LOCATION + "}")
                                  String logoLocation) {
        this.brand = new Brand(companyName, loadLogoDataUri(logoLocation));
        this.templateEngine = new TemplateEngine();
        this.templateEngine.setTemplateResolver(templateResolver());
    }

    /** Con el logo por defecto. */
    public ReportTemplateRenderer(String companyName) {
        this(companyName, DEFAULT_LOGO_LOCATION);
    }

    /**
     * @return XHTML bien formado (requisito del conversor a PDF). Además del modelo, la plantilla recibe
     * {@code brand} (nombre de la empresa y logo) para el encabezado común.
     */
    public String render(String templateName, Map<String, Object> model) {
        Context context = new Context(REPORT_LOCALE);
        context.setVariables(model);
        context.setVariable("brand", brand);
        try {
            return templateEngine.process(templateName, context);
        } catch (TemplateEngineException ex) {
            throw new ReportGenerationException("Could not render report template '" + templateName + "'", ex);
        }
    }

    Brand brand() {
        return brand;
    }

    /**
     * Lee el logo PNG del classpath una sola vez y lo convierte en data URI (el {@link PdfGenerator} solo
     * acepta recursos {@code data:}). Si no existe, el encabezado muestra el nombre de la empresa.
     */
    private static String loadLogoDataUri(String location) {
        if (location == null || location.isBlank()) {
            return null;
        }
        String path = location.startsWith("/") ? location.substring(1) : location;
        try (InputStream input = ReportTemplateRenderer.class.getClassLoader().getResourceAsStream(path)) {
            if (input == null) {
                log.warn("Report logo not found on classpath: {}", location);
                return null;
            }
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(input.readAllBytes());
        } catch (IOException ex) {
            log.warn("Could not read report logo {}: {}", location, ex.getMessage());
            return null;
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

    /**
     * Datos de marca comunes a todos los reportes.
     *
     * @param logoDataUri logo incrustado ({@code data:image/png;base64,...}) o null si no está disponible
     */
    public record Brand(String companyName, String logoDataUri) {
    }
}
