package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportItem;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportParams;
import com.hmbrandt.job_management_service.dto.report.GeneratedReport;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChangeOrderReportServiceTest {

    private static final byte[] PDF = "%PDF-1.7".getBytes();

    @Mock
    private ChangeOrderReportAssembler assembler;
    @Mock
    private PdfGenerator pdfGenerator;
    @Mock
    private PdfMerger pdfMerger;

    @InjectMocks
    private ChangeOrderReportService service;

    @Test
    void combinedPdfAssemblesAllBeforeRenderingAndMergesInOrder() {
        ChangeOrderReportParams first = new ChangeOrderReportParams("2538", null, null);
        ChangeOrderReportParams second = new ChangeOrderReportParams("2538", "Main St.", null);
        ChangeOrderReportData dataA = ChangeOrderReportSamples.report();
        ChangeOrderReportData dataB = ChangeOrderReportSamples.reportWithTasks(1);
        byte[] pdfA = "%PDF-A".getBytes();
        byte[] pdfB = "%PDF-B".getBytes();
        byte[] merged = "%PDF-AB".getBytes();
        when(assembler.assemble(20L, first)).thenReturn(dataA);
        when(assembler.assemble(21L, second)).thenReturn(dataB);
        when(pdfGenerator.generate("change-order", Map.of("report", dataA))).thenReturn(pdfA);
        when(pdfGenerator.generate("change-order", Map.of("report", dataB))).thenReturn(pdfB);
        when(pdfMerger.merge(List.of(pdfA, pdfB), "Change Orders")).thenReturn(merged);

        GeneratedReport report = service.generateCombinedPdf(List.of(
                new ChangeOrderReportItem(20L, first), new ChangeOrderReportItem(21L, second)));

        assertThat(report.content()).isEqualTo(merged);
        assertThat(report.fileName()).isEqualTo("change-orders-2538.pdf");
        InOrder order = inOrder(assembler, pdfGenerator, pdfMerger);
        order.verify(assembler).assemble(20L, first);
        order.verify(assembler).assemble(21L, second);
        order.verify(pdfGenerator).generate("change-order", Map.of("report", dataA));
        order.verify(pdfGenerator).generate("change-order", Map.of("report", dataB));
        order.verify(pdfMerger).merge(List.of(pdfA, pdfB), "Change Orders");
    }

    @Test
    void combinedPdfFailsBeforeRenderingWhenAChangeOrderIsMissing() {
        when(assembler.assemble(20L, ChangeOrderReportParams.EMPTY)).thenReturn(ChangeOrderReportSamples.report());
        when(assembler.assemble(99L, ChangeOrderReportParams.EMPTY))
                .thenThrow(new ResourceNotFoundException("Change order not found with id: 99"));

        assertThatThrownBy(() -> service.generateCombinedPdf(List.of(
                new ChangeOrderReportItem(20L, ChangeOrderReportParams.EMPTY),
                new ChangeOrderReportItem(99L, ChangeOrderReportParams.EMPTY))))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");
        verifyNoInteractions(pdfGenerator, pdfMerger);
    }

    @Test
    void combinedPdfWithOneItemIsNotMerged() {
        ChangeOrderReportParams params = new ChangeOrderReportParams("2538", null, null);
        ChangeOrderReportData data = ChangeOrderReportSamples.report();
        when(assembler.assemble(20L, params)).thenReturn(data);
        when(pdfGenerator.generate("change-order", Map.of("report", data))).thenReturn(PDF);

        GeneratedReport report = service.generateCombinedPdf(List.of(new ChangeOrderReportItem(20L, params)));

        assertThat(report.content()).isEqualTo(PDF);
        assertThat(report.fileName()).isEqualTo("change-order-2538-01.pdf");
        verifyNoInteractions(pdfMerger);
    }

    @Test
    void combinedFileNameUsesJobNumberOnlyWhenShared() {
        ChangeOrderReportData job2538 = reportFor("2538");
        ChangeOrderReportData job2600 = reportFor("2600");
        ChangeOrderReportData noJob = reportFor(null);

        assertThat(ChangeOrderReportService.combinedFileName(List.of(job2538, job2538)))
                .isEqualTo("change-orders-2538.pdf");
        assertThat(ChangeOrderReportService.combinedFileName(List.of(job2538, job2600)))
                .isEqualTo("change-orders.pdf");
        assertThat(ChangeOrderReportService.combinedFileName(List.of(job2538, noJob)))
                .isEqualTo("change-orders.pdf");
        assertThat(ChangeOrderReportService.combinedFileName(List.of(noJob, noJob)))
                .isEqualTo("change-orders.pdf");
    }

    private static ChangeOrderReportData reportFor(String jobNumber) {
        return ChangeOrderReportSamples.reportWith(ChangeOrderReportSamples.header(jobNumber, null),
                ChangeOrderReportSamples.task("Task"));
    }

    @Test
    void assemblesDataThenGeneratesPdf() {
        ChangeOrderReportParams params = new ChangeOrderReportParams("2538", "Main St.", null);
        ChangeOrderReportData data = ChangeOrderReportSamples.report();
        when(assembler.assemble(20L, params)).thenReturn(data);
        when(pdfGenerator.generate("change-order", Map.of("report", data))).thenReturn(PDF);

        GeneratedReport report = service.generatePdf(20L, params);

        assertThat(report.content()).isEqualTo(PDF);
        assertThat(report.fileName()).isEqualTo("change-order-2538-01.pdf");
        InOrder order = inOrder(assembler, pdfGenerator);
        order.verify(assembler).assemble(20L, params);
        order.verify(pdfGenerator).generate("change-order", Map.of("report", data));
    }

    @Test
    void missingChangeOrderDoesNotGeneratePdf() {
        when(assembler.assemble(99L, ChangeOrderReportParams.EMPTY))
                .thenThrow(new ResourceNotFoundException("Change order not found with id: 99"));

        assertThatThrownBy(() -> service.generatePdf(99L, ChangeOrderReportParams.EMPTY))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(pdfGenerator);
    }

    @Test
    void fileNameUsesChangeOrderNumber() {
        assertThat(ChangeOrderReportService.fileName(ChangeOrderReportSamples.header("2538", null)))
                .isEqualTo("change-order-2538-01.pdf");
    }

    @Test
    void fileNameFallsBackToIdWithoutJobNumber() {
        assertThat(ChangeOrderReportService.fileName(ChangeOrderReportSamples.header(null, null)))
                .isEqualTo("change-order-20.pdf");
    }

    @Test
    void fileNameIsSanitized() {
        assertThat(ChangeOrderReportService.fileName(ChangeOrderReportSamples.header("../25/38 \"x\"", null)))
                .isEqualTo("change-order-25-38-x-01.pdf");
    }

    @Test
    void pdfFileNameJoinsAndSanitizesParts() {
        assertThat(ChangeOrderReportService.pdfFileName("change-order", "2538-01")).isEqualTo("change-order-2538-01.pdf");
        assertThat(ChangeOrderReportService.pdfFileName("Work Order", "Año #125")).isEqualTo("work-order-a-o-125.pdf");
    }

    @Test
    void pdfFileNameRemovesPathAndHeaderSpecialCharacters() {
        assertThat(ChangeOrderReportService.pdfFileName("../../etc/passwd")).isEqualTo("etc-passwd.pdf");
        assertThat(ChangeOrderReportService.pdfFileName("a\"b;c\r\nd")).isEqualTo("a-b-c-d.pdf");
    }

    @Test
    void pdfFileNameSkipsEmptyPartsAndFallsBackToReport() {
        assertThat(ChangeOrderReportService.pdfFileName("change-order", null, " ", "20")).isEqualTo("change-order-20.pdf");
        assertThat(ChangeOrderReportService.pdfFileName(null, "!!!")).isEqualTo("report.pdf");
    }

    @Test
    void pdfFileNameLimitsLength() {
        assertThat(ChangeOrderReportService.pdfFileName("x".repeat(500))).hasSize(120 + ".pdf".length());
    }
}
