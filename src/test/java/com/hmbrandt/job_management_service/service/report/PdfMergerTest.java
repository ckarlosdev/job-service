package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.exception.ReportGenerationException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Une PDFs reales de la plantilla de change order y valida el resultado con PDFBox.
 * El PDF combinado de ejemplo queda en {@code target/report-samples/} para revisión visual.
 */
class PdfMergerTest {

    private static final Path SAMPLES_DIR = Path.of("target", "report-samples");

    private static PdfGenerator generator;
    private final PdfMerger merger = new PdfMerger();

    @BeforeAll
    static void setUp() throws IOException {
        generator = new PdfGenerator(new ReportTemplateRenderer("HMBrandt"));
        Files.createDirectories(SAMPLES_DIR);
    }

    @Test
    void mergesDocumentsInOrderKeepingEachReportPagination() throws IOException {
        byte[] first = generator.generate("change-order", Map.of("report", ChangeOrderReportSamples.report()));
        byte[] second = generator.generate("change-order", Map.of("report",
                ChangeOrderReportSamples.reportWith(ChangeOrderReportSamples.header("2600", "Oak Ave."),
                        ChangeOrderReportSamples.task("Painting"))));
        int firstPages = pageCount(first);
        int secondPages = pageCount(second);

        byte[] merged = merger.merge(List.of(first, second), "Change Orders");
        Files.write(SAMPLES_DIR.resolve("change-orders-combined-sample.pdf"), merged);

        try (PDDocument document = Loader.loadPDF(merged)) {
            assertThat(document.getNumberOfPages()).isEqualTo(firstPages + secondPages);
            assertThat(document.getDocumentInformation().getTitle()).isEqualTo("Change Orders");

            String firstPageText = pageText(document, 1);
            assertThat(firstPageText).contains("Change Order #2538-01").contains("Page 1 of " + firstPages);

            String secondReportText = pageText(document, firstPages + 1);
            assertThat(secondReportText).contains("Change Order #2600-01").contains("Page 1 of " + secondPages);
        }
    }

    @Test
    void invalidDocumentThrowsReportGenerationException() {
        assertThatThrownBy(() -> merger.merge(List.of("not a pdf".getBytes()), "Change Orders"))
                .isInstanceOf(ReportGenerationException.class);
    }

    private static int pageCount(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getNumberOfPages();
        }
    }

    private static String pageText(PDDocument document, int page) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(document);
    }
}
