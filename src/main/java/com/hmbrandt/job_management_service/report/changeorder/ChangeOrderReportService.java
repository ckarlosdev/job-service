package com.hmbrandt.job_management_service.report.changeorder;

import com.hmbrandt.job_management_service.report.core.GeneratedReport;
import com.hmbrandt.job_management_service.report.core.PdfGenerator;
import com.hmbrandt.job_management_service.report.core.ReportAccessPolicy;
import com.hmbrandt.job_management_service.report.core.ReportFileNames;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Coordina el reporte PDF de un change order: autorización → datos (DTO) → PDF.
 * No contiene lógica de negocio ni de diseño; devuelve un {@link GeneratedReport} independiente de HTTP,
 * reutilizable si en el futuro el reporte se genera de forma asíncrona o se almacena.
 */
@Service
@RequiredArgsConstructor
public class ChangeOrderReportService {

    static final String REPORT_NAME = "change-order";
    static final String TEMPLATE = "change-order";

    private final ReportAccessPolicy accessPolicy;
    private final ChangeOrderReportDataProvider dataProvider;
    private final PdfGenerator pdfGenerator;

    public GeneratedReport generatePdf(long changeOrderId, ChangeOrderReportParams params) {
        accessPolicy.checkCanView(REPORT_NAME, changeOrderId);

        ChangeOrderReportData data = dataProvider.load(changeOrderId, params);
        byte[] pdf = pdfGenerator.generate(TEMPLATE, Map.of("report", data));

        return new GeneratedReport(pdf, fileName(data.header()));
    }

    /** change-order-&lt;jobNumber&gt;-co&lt;orderNumber&gt;.pdf, o change-order-&lt;id&gt;.pdf si no se envió el Job. */
    static String fileName(ChangeOrderReportData.Header header) {
        if (header.jobNumber() != null && header.orderNumber() != null) {
            return ReportFileNames.pdf(REPORT_NAME, header.jobNumber(), "co" + header.orderNumber());
        }
        return ReportFileNames.pdf(REPORT_NAME, String.valueOf(header.changeOrderId()));
    }
}
