package com.hmbrandt.job_management_service.report.changeorder;

import com.hmbrandt.job_management_service.report.core.OpenHtmlPdfGenerator;
import com.hmbrandt.job_management_service.report.core.ReportTemplateRenderer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renderiza la plantilla real de change order a PDF y valida el resultado con PDFBox:
 * documento válido, contenido, formatos, paginación, encabezado/pie, escape, desbordes, firmas y fuentes.
 * Los PDF de ejemplo quedan en {@code target/report-samples/} para revisión visual.
 */
class ChangeOrderPdfTemplateTest {

    private static final Path SAMPLES_DIR = Path.of("target", "report-samples");

    private static OpenHtmlPdfGenerator generator;

    @BeforeAll
    static void setUp() throws IOException {
        generator = new OpenHtmlPdfGenerator(new ReportTemplateRenderer("HMBrandt"));
        Files.createDirectories(SAMPLES_DIR);
    }

    @Test
    void generatesValidPdfWithContentAndFormats() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.report(), "change-order-sample.pdf");

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = sortedStripper().getText(document);

            assertThat(document.getDocumentInformation().getTitle()).isEqualTo("Change Order #3");
            assertThat(text)
                    .contains("HMBrandt")
                    .contains("Change Order #3")
                    .contains("Job 24-015 · Main St. Renovation")
                    .contains("12/01/2026")                      // fecha MM/dd/yyyy
                    .contains("$1,234.50")                       // separador de miles y 2 decimales
                    .contains("Demolition")
                    .contains("Skid steer")
                    .contains("Subtotal Demolition")
                    .contains("Jane Foreman")
                    .contains("Signature unavailable")           // firma sin imagen
                    .contains("Generated 12/08/2026 14:30 UTC")
                    .contains("Page 1 of " + document.getNumberOfPages());
        }
    }

    @Test
    void paginatesLongReportsRepeatingHeaderAndFooterOnEveryPage() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.reportWithTasks(40), "change-order-long-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            int pages = document.getNumberOfPages();
            assertThat(pages).isGreaterThan(1);

            PDFTextStripper stripper = sortedStripper();
            for (int page = 1; page <= pages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = stripper.getText(document);
                assertThat(pageText)
                        .as("page %d", page)
                        .contains("Change Order #3")
                        .contains("Page " + page + " of " + pages);
            }
        }
    }

    @Test
    void repeatsTableHeaderWhenCostTableSpansPages() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.reportWithCostLines(90), "change-order-costs-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            int pages = document.getNumberOfPages();
            assertThat(pages).isGreaterThan(1);

            PDFTextStripper stripper = sortedStripper();
            stripper.setStartPage(pages);
            stripper.setEndPage(pages);
            assertThat(stripper.getText(document))
                    .contains("Category Description Qty Hours Rate Total")
                    .contains("Material line 90")
                    .contains("Total $900.00");
        }
    }

    @Test
    void escapesUserProvidedValues() throws IOException {
        String injected = "<b>Bold</b> & <img src=\"http://127.0.0.1:1/x.png\"/>";
        ChangeOrderReportData data = ChangeOrderReportSamples.reportWith(
                ChangeOrderReportSamples.header("24-015", injected),
                ChangeOrderReportSamples.task("Task"));

        byte[] pdf = render(data, "change-order-escaped-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document)).contains("<b>Bold</b> &");
            assertThat(countImages(document)).isZero();
        }
    }

    @Test
    void wrapsLongTextInsidePageMargins() throws IOException {
        String longWord = "X".repeat(300);
        ChangeOrderReportData.TaskSection task = new ChangeOrderReportData.TaskSection(
                "Task " + longWord, longWord, 1, 1, 1, null, "Comment " + "lorem ipsum ".repeat(80),
                List.of(new ChangeOrderReportData.ResourceLine(longWord, 1)), null,
                List.of(), null, List.of(), null);

        byte[] pdf = render(ChangeOrderReportSamples.reportWith(
                ChangeOrderReportSamples.header(null, null), task), "change-order-long-text-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            RightmostGlyphStripper stripper = new RightmostGlyphStripper();
            stripper.getText(document);
            // margen derecho de 14 mm ≈ 40 pt; se deja tolerancia para el ancho del último glifo
            float printableRight = document.getPage(0).getMediaBox().getWidth() - 30;
            assertThat(stripper.maxX)
                    .as("ningún glifo debe salir del área imprimible")
                    .isLessThan(printableRight);
        }
    }

    @Test
    void embedsSignatureImagesAndFonts() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.report(), "change-order-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(countImages(document)).isEqualTo(1);

            PDPage page = document.getPage(0);
            for (COSName name : page.getResources().getFontNames()) {
                PDFont font = page.getResources().getFont(name);
                assertThat(font.getName()).contains("NotoSans");
                assertThat(font.isEmbedded()).isTrue();
            }
        }
    }

    private static byte[] render(ChangeOrderReportData data, String sampleName) throws IOException {
        byte[] pdf = generator.generate("change-order", Map.of("report", data));
        Files.write(SAMPLES_DIR.resolve(sampleName), pdf);
        return pdf;
    }

    /** Ordena el texto por posición: los contadores de página se escriben al final del flujo del PDF. */
    private static PDFTextStripper sortedStripper() throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        return stripper;
    }

    private static int countImages(PDDocument document) throws IOException {
        int images = 0;
        for (PDPage page : document.getPages()) {
            for (COSName name : page.getResources().getXObjectNames()) {
                if (page.getResources().getXObject(name) instanceof PDImageXObject) {
                    images++;
                }
            }
        }
        return images;
    }

    /** Registra la coordenada X más a la derecha de todos los glifos del documento. */
    private static final class RightmostGlyphStripper extends PDFTextStripper {
        private float maxX;

        @Override
        protected void writeString(String text, List<TextPosition> textPositions) throws IOException {
            for (TextPosition position : textPositions) {
                maxX = Math.max(maxX, position.getXDirAdj() + position.getWidthDirAdj());
            }
            super.writeString(text, textPositions);
        }
    }
}
