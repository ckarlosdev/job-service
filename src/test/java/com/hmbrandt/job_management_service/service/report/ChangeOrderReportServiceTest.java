package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportParams;
import com.hmbrandt.job_management_service.dto.report.GeneratedReport;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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

    @InjectMocks
    private ChangeOrderReportService service;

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
