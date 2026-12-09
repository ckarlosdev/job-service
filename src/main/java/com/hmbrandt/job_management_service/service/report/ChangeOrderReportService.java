package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportParams;
import com.hmbrandt.job_management_service.dto.report.GeneratedReport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Coordina el reporte PDF de un change order: datos (DTO) → PDF.
 * Devuelve un {@link GeneratedReport} independiente de HTTP, reutilizable si en el futuro el reporte
 * se genera de forma asíncrona o se almacena.
 */
@Service
@RequiredArgsConstructor
public class ChangeOrderReportService {

    static final String TEMPLATE = "change-order";
    private static final String FILE_PREFIX = "change-order";
    private static final int MAX_FILE_NAME_LENGTH = 120;

    private final ChangeOrderReportAssembler assembler;
    private final PdfGenerator pdfGenerator;

    public GeneratedReport generatePdf(long changeOrderId, ChangeOrderReportParams params) {
        ChangeOrderReportData data = assembler.assemble(changeOrderId, params);
        byte[] pdf = pdfGenerator.generate(TEMPLATE, Map.of("report", data));

        return new GeneratedReport(pdf, fileName(data.header()));
    }

    /** change-order-&lt;jobNumber&gt;-&lt;NN&gt;.pdf (p. ej. change-order-2538-01.pdf), o change-order-&lt;id&gt;.pdf sin Job. */
    static String fileName(ChangeOrderReportData.Header header) {
        if (header.jobNumber() != null && header.changeOrderNumber() != null) {
            return pdfFileName(FILE_PREFIX, header.changeOrderNumber());
        }
        return pdfFileName(FILE_PREFIX, String.valueOf(header.changeOrderId()));
    }

    /**
     * Nombre seguro para {@code Content-Disposition}: une las partes no vacías con "-", deja solo
     * [a-z0-9._-] (sin rutas ni comillas) y limita la longitud.
     */
    static String pdfFileName(String... parts) {
        StringJoiner joiner = new StringJoiner("-");
        for (String part : parts) {
            String clean = sanitize(part);
            if (!clean.isEmpty()) {
                joiner.add(clean);
            }
        }
        String base = joiner.length() == 0 ? "report" : joiner.toString();
        if (base.length() > MAX_FILE_NAME_LENGTH) {
            base = base.substring(0, MAX_FILE_NAME_LENGTH);
        }
        return base + ".pdf";
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        String clean = value.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9._-]+", "-")
                .replaceAll("-{2,}", "-")
                .replaceAll("\\.{2,}", ".");
        return clean.replaceAll("^[-.]+|[-.]+$", "");
    }
}
