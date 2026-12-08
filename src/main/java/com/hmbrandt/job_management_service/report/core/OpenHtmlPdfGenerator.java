package com.hmbrandt.job_management_service.report.core;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.outputdevice.helper.ExternalResourceControlPriority;
import com.openhtmltopdf.outputdevice.helper.ExternalResourceType;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;

/**
 * Implementación de {@link PdfGenerator}: plantilla Thymeleaf → XHTML → PDF con OpenHTMLtoPDF (PDFBox).
 * <ul>
 *   <li>Las fuentes se incrustan desde el classpath: el resultado no depende de las fuentes del sistema
 *       (la imagen Docker alpine no tiene ninguna).</li>
 *   <li>Solo se permiten recursos {@code data:} (imágenes ya incrustadas por el reporte): el renderizador
 *       nunca accede a la red ni al sistema de archivos aunque el HTML contenga una URL.</li>
 * </ul>
 */
@Component
public class OpenHtmlPdfGenerator implements PdfGenerator {

    /** Familia que deben usar las plantillas en {@code font-family}. */
    public static final String FONT_FAMILY = "Noto Sans";

    private static final String FONTS_LOCATION = "/reports/fonts/";
    private static final int INITIAL_BUFFER_SIZE = 64 * 1024;

    private final ReportTemplateRenderer templateRenderer;
    private final List<EmbeddedFont> fonts;
    private final String baseUri;

    public OpenHtmlPdfGenerator(ReportTemplateRenderer templateRenderer) {
        this.templateRenderer = templateRenderer;
        this.fonts = List.of(
                new EmbeddedFont(readClasspathResource(FONTS_LOCATION + "NotoSans-Regular.ttf"), 400),
                new EmbeddedFont(readClasspathResource(FONTS_LOCATION + "NotoSans-Bold.ttf"), 700)
        );
        this.baseUri = OpenHtmlPdfGenerator.class.getResource("/" + ReportTemplateRenderer.TEMPLATES_LOCATION)
                .toExternalForm();
    }

    @Override
    public byte[] generate(String templateName, Map<String, Object> model) {
        String xhtml = templateRenderer.render(templateName, model);

        try (ByteArrayOutputStream output = new ByteArrayOutputStream(INITIAL_BUFFER_SIZE)) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withHtmlContent(xhtml, baseUri);
            fonts.forEach(font -> builder.useFont(font::open, FONT_FAMILY, font.weight(), FontStyle.NORMAL, true));
            builder.useExternalResourceAccessControl(OpenHtmlPdfGenerator::isAllowedResource,
                    ExternalResourceControlPriority.RUN_BEFORE_RESOLVING_URI);
            builder.useExternalResourceAccessControl(OpenHtmlPdfGenerator::isAllowedResource,
                    ExternalResourceControlPriority.RUN_AFTER_RESOLVING_URI);
            builder.toStream(output);
            builder.run();
            return output.toByteArray();
        } catch (IOException | RuntimeException ex) {
            throw new ReportGenerationException("Could not generate PDF from template '" + templateName + "'", ex);
        }
    }

    private static boolean isAllowedResource(String uri, ExternalResourceType resourceType) {
        return uri != null && uri.startsWith("data:");
    }

    private static byte[] readClasspathResource(String location) {
        try (InputStream input = OpenHtmlPdfGenerator.class.getResourceAsStream(location)) {
            if (input == null) {
                throw new IllegalStateException("Report resource not found on classpath: " + location);
            }
            return input.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read report resource: " + location, ex);
        }
    }

    /** Fuente TTF leída una sola vez al arrancar; cada renderizado obtiene un stream nuevo en memoria. */
    private record EmbeddedFont(byte[] data, int weight) {
        InputStream open() {
            return new ByteArrayInputStream(data);
        }
    }
}
