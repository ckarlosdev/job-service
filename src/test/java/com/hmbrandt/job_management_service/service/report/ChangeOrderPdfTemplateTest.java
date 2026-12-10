package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.SignatureBlock;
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
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renderiza la plantilla real de change order a PDF y valida el resultado con PDFBox:
 * documento válido, contenido, formatos, costos por tarea, paginación, encabezado/pie, escape, desbordes,
 * logo, firmas y fuentes.
 * Los PDF de ejemplo quedan en {@code target/report-samples/} para revisión visual.
 */
class ChangeOrderPdfTemplateTest {

    private static final Path SAMPLES_DIR = Path.of("target", "report-samples");

    private static PdfGenerator generator;
    private static PdfGenerator noLogoGenerator;

    @BeforeAll
    static void setUp() throws IOException {
        generator = new PdfGenerator(new ReportTemplateRenderer("HMBrandt"));
        noLogoGenerator = new PdfGenerator(new ReportTemplateRenderer("HMBrandt", "reports/images/missing.png"));
        Files.createDirectories(SAMPLES_DIR);
    }

    @Test
    void generatesValidPdfWithContentAndFormats() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.report(), "change-order-sample.pdf");

        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = sortedStripper().getText(document);

            assertThat(document.getDocumentInformation().getTitle()).isEqualTo("Change Order #2538-01");
            assertThat(text)
                    .contains("Change Order #2538-01")              // jobNumber + orderNumber (2 dígitos)
                    .contains("Main St. Renovation")
                    .contains("10/22/2025")                         // fecha MM/dd/yyyy
                    .contains("$1,512.00")                          // separador de miles y 2 decimales
                    .contains("1. Removal of drywall ceiling")
                    .contains("2. Cleanup")
                    .contains("CREW")
                    .contains("Work done after hours.")
                    .contains("Skid steer")
                    .contains("Equipment: Rented for two days.")
                    .contains("Disposal 1/2 load")
                    .contains("Subtotal $1,512.00")
                    .contains("Change the original contract amount by: $1,512.00")
                    .contains("Jane Foreman")
                    .contains("Signature unavailable")              // firma sin imagen
                    .contains("SUBCONTRACTOR 12/05/2026")          // fecha de firma junto al rol, sin hora
                    .contains("CONTRACTOR 12/06/2026")
                    .contains("Generated 12/08/2026 14:30 UTC")
                    .contains("Page 1 of " + document.getNumberOfPages())
                    .doesNotContain("Status")
                    .doesNotContain("FINALIZED")
                    .doesNotContain("Created");
        }
    }

    @Test
    void showsAdjustmentBreakdownBeforeTotal() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.reportWithAdjustment("Sales Tax"),
                "change-order-adjustment-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = sortedStripper().getText(document);
            int subtotal = text.lastIndexOf("Subtotal $1,512.00");
            int tax = text.indexOf("Sales Tax (8.25%) $124.74");
            int total = text.indexOf("Change the original contract amount by: $1,636.74");

            assertThat(subtotal).isNotNegative();
            assertThat(tax).isGreaterThan(subtotal);
            assertThat(total).isGreaterThan(tax);
        }
    }

    @Test
    void labelsAdjustmentGenericallyWhenLabelIsMissing() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.reportWithAdjustment(null),
                "change-order-adjustment-no-label-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(sortedStripper().getText(document)).contains("Adjustment (8.25%) $124.74");
        }
    }

    @Test
    void omitsAdjustmentRowsWithoutAdjustment() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.report(), "change-order-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(sortedStripper().getText(document))
                    .doesNotContain("Adjustment")
                    .doesNotContain("%)");
        }
    }

    @Test
    void showsLegalTermsUnderSubcontractorAndContractorSignatures() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.report(), "change-order-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            // Las firmas van lado a lado: por posición se intercalarían sus líneas, así que se lee en orden de
            // dibujo (cada párrafo completo). El ajuste automático parte líneas: se normalizan los espacios.
            String text = normalizeSpaces(new PDFTextStripper().getText(document));
            assertThat(text)
                    .contains(ChangeOrderReportSamples.SUBCONTRACTOR_TERMS)
                    .contains(ChangeOrderReportSamples.CONTRACTOR_TERMS);
        }
    }

    @Test
    void matchesSignatureRoleIgnoringCaseAndSpacesAndSkipsOtherRoles() throws IOException {
        ChangeOrderReportData data = ChangeOrderReportSamples.reportWithSignatures(
                new SignatureBlock(" subcontractor ", "Jane Foreman", null, null),
                new SignatureBlock("FOREMAN", "Joe Foreman", null, LocalDate.of(2026, 12, 6)));
        byte[] pdf = render(data, "change-order-roles-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = normalizeSpaces(sortedStripper().getText(document));
            assertThat(text)
                    .contains(ChangeOrderReportSamples.SUBCONTRACTOR_TERMS)
                    .doesNotContain("Above additional work")
                    .contains("FOREMAN 12/06/2026");
        }
    }

    @Test
    void keepsThreeSignaturesWithTermsInsidePageMargins() throws IOException {
        ChangeOrderReportData data = ChangeOrderReportSamples.reportWithSignatures(
                new SignatureBlock("SUBCONTRACTOR", "Jane Foreman", ChangeOrderReportSamples.pngDataUri(),
                        LocalDate.of(2026, 12, 5)),
                new SignatureBlock("CONTRACTOR", "John Client", ChangeOrderReportSamples.pngDataUri(),
                        LocalDate.of(2026, 12, 6)),
                new SignatureBlock("SUBCONTRACTOR", "Second Subcontractor With A Long Name", null,
                        LocalDate.of(2026, 12, 7)));
        byte[] pdf = render(data, "change-order-three-signatures-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = normalizeSpaces(sortedStripper().getText(document));
            assertThat(text).contains("12/05/2026").contains("12/06/2026").contains("12/07/2026");

            RightmostGlyphStripper stripper = new RightmostGlyphStripper();
            stripper.getText(document);
            float printableRight = document.getPage(0).getMediaBox().getWidth() - 30;
            assertThat(stripper.maxX).isLessThan(printableRight);
        }
    }

    @Test
    void showsCostsInsideTheirTask() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.report(), "change-order-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = sortedStripper().getText(document);
            int drywall = text.indexOf("1. Removal of drywall ceiling");
            int disposal = text.indexOf("Disposal 1/2 load");
            int cleanup = text.indexOf("2. Cleanup");

            assertThat(drywall).isNotNegative();
            assertThat(disposal).isGreaterThan(drywall).isLessThan(cleanup);
            // La tarea sin costos no muestra tabla de costos
            assertThat(text.substring(cleanup)).doesNotContain("COSTS");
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
                        .contains("Change Order #2538-01")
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
                    .contains("Subtotal $900.00")
                    .contains("Change the original contract amount by: $900.00");
        }
    }

    @Test
    void escapesUserProvidedValues() throws IOException {
        String injected = "<b>Bold</b> & <img src=\"http://127.0.0.1:1/x.png\"/>";
        ChangeOrderReportData data = ChangeOrderReportSamples.reportWith(
                ChangeOrderReportSamples.header("2538", injected),
                ChangeOrderReportSamples.task("Task"));

        byte[] pdf = noLogoGenerator.generate("change-order", Map.of("report", data));
        Files.write(SAMPLES_DIR.resolve("change-order-escaped-sample.pdf"), pdf);

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document)).contains("<b>Bold</b> &");
            assertThat(countImages(document)).isZero();
        }
    }

    @Test
    void wrapsLongTextInsidePageMargins() throws IOException {
        String longWord = "X".repeat(300);
        ChangeOrderReportData.TaskSection task = new ChangeOrderReportData.TaskSection(
                "Task " + longWord, longWord,
                new ChangeOrderReportData.Crew(1, 1, 1, null, "Comment " + "lorem ipsum ".repeat(80)),
                List.of(new ChangeOrderReportData.ResourceItem("Equipment", longWord, longWord, 1)),
                List.of(new ChangeOrderReportData.ResourceNote("Tool", longWord)),
                List.of(new ChangeOrderReportData.CostLine("Other", longWord, BigDecimal.ONE, null,
                        BigDecimal.TEN, BigDecimal.TEN)),
                BigDecimal.TEN);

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
    void embedsLogoSignatureImagesAndFonts() throws IOException {
        byte[] pdf = render(ChangeOrderReportSamples.report(), "change-order-sample.pdf");

        try (PDDocument document = Loader.loadPDF(pdf)) {
            // logo del encabezado en cada página + la única firma con imagen
            assertThat(countImages(document)).isEqualTo(document.getNumberOfPages() + 1);

            PDPage page = document.getPage(0);
            for (COSName name : page.getResources().getFontNames()) {
                PDFont font = page.getResources().getFont(name);
                assertThat(font.getName()).contains("NotoSans");
                assertThat(font.isEmbedded()).isTrue();
            }
        }
    }

    @Test
    void fallsBackToCompanyNameWithoutLogo() throws IOException {
        byte[] pdf = noLogoGenerator.generate("change-order",
                Map.of("report", ChangeOrderReportSamples.reportWith(
                        ChangeOrderReportSamples.header(null, null), ChangeOrderReportSamples.task("Task"))));

        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(countImages(document)).isZero();
            assertThat(sortedStripper().getText(document)).contains("HMBrandt").contains("Change Order #01");
        }
    }

    private static byte[] render(ChangeOrderReportData data, String sampleName) throws IOException {
        byte[] pdf = generator.generate("change-order", Map.of("report", data));
        Files.write(SAMPLES_DIR.resolve(sampleName), pdf);
        return pdf;
    }

    private static String normalizeSpaces(String text) {
        return text.replaceAll("\\s+", " ");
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
