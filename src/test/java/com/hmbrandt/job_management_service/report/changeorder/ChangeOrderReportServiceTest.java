package com.hmbrandt.job_management_service.report.changeorder;

import com.hmbrandt.job_management_service.report.core.GeneratedReport;
import com.hmbrandt.job_management_service.report.core.PdfGenerator;
import com.hmbrandt.job_management_service.report.core.ReportAccessPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChangeOrderReportServiceTest {

    private static final byte[] PDF = "%PDF-1.7".getBytes();

    @Mock
    private ReportAccessPolicy accessPolicy;
    @Mock
    private ChangeOrderReportDataProvider dataProvider;
    @Mock
    private PdfGenerator pdfGenerator;

    @InjectMocks
    private ChangeOrderReportService service;

    @Test
    void checksAccessThenLoadsDataThenGeneratesPdf() {
        ChangeOrderReportParams params = new ChangeOrderReportParams("24-015", "Main St.", null);
        ChangeOrderReportData data = ChangeOrderReportSamples.report();
        when(dataProvider.load(20L, params)).thenReturn(data);
        when(pdfGenerator.generate("change-order", Map.of("report", data))).thenReturn(PDF);

        GeneratedReport report = service.generatePdf(20L, params);

        assertThat(report.content()).isEqualTo(PDF);
        assertThat(report.fileName()).isEqualTo("change-order-24-015-co3.pdf");
        InOrder order = inOrder(accessPolicy, dataProvider, pdfGenerator);
        order.verify(accessPolicy).checkCanView("change-order", 20L);
        order.verify(dataProvider).load(20L, params);
        order.verify(pdfGenerator).generate("change-order", Map.of("report", data));
    }

    @Test
    void deniedAccessDoesNotReadDataNorGeneratePdf() {
        doThrow(new AccessDeniedException("denied")).when(accessPolicy).checkCanView("change-order", 20L);

        assertThatThrownBy(() -> service.generatePdf(20L, ChangeOrderReportParams.EMPTY))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(dataProvider, pdfGenerator);
    }

    @Test
    void fileNameFallsBackToIdWithoutJobNumber() {
        assertThat(ChangeOrderReportService.fileName(ChangeOrderReportSamples.header(null, null)))
                .isEqualTo("change-order-20.pdf");
    }

    @Test
    void fileNameIsSanitized() {
        assertThat(ChangeOrderReportService.fileName(ChangeOrderReportSamples.header("../24/015 \"x\"", null)))
                .isEqualTo("change-order-24-015-x-co3.pdf");
    }
}
