package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportItem;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportParams;
import com.hmbrandt.job_management_service.dto.report.GeneratedReport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.stream.Collectors;

/**
 * Coordina el reporte PDF de change orders: datos (DTO) → PDF, uno solo o varios unidos en un documento.
 * Devuelve un {@link GeneratedReport} independiente de HTTP, reutilizable si en el futuro el reporte
 * se genera de forma asíncrona o se almacena.
 */
@Service
@RequiredArgsConstructor
public class ChangeOrderReportService {

    static final String TEMPLATE = "change-order";
    static final String COMBINED_TITLE = "Change Orders";
    private static final String FILE_PREFIX = "change-order";
    private static final String COMBINED_FILE_PREFIX = "change-orders";
    private static final int MAX_FILE_NAME_LENGTH = 120;

    private final ChangeOrderReportAssembler assembler;
    private final PdfGenerator pdfGenerator;
    private final PdfMerger pdfMerger;

    public GeneratedReport generatePdf(long changeOrderId, ChangeOrderReportParams params) {
        ChangeOrderReportData data = assembler.assemble(changeOrderId, params);

        return new GeneratedReport(render(data), fileName(data.header()));
    }

    /**
     * Un solo PDF con los reportes de varios change orders, en el orden recibido.
     * Primero se cargan todos los datos: si falta un change order (404) no se renderiza ningún PDF.
     * Cada reporte se renderiza por separado (conserva su encabezado y su numeración) y luego se unen.
     *
     * @throws com.hmbrandt.job_management_service.exception.ResourceNotFoundException si algún change order no existe
     */
    public GeneratedReport generateCombinedPdf(List<ChangeOrderReportItem> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("At least one change order is required");
        }
        List<ChangeOrderReportData> reports = items.stream()
                .map(item -> assembler.assemble(item.changeOrderId(), item.params()))
                .toList();

        if (reports.size() == 1) {
            ChangeOrderReportData data = reports.get(0);
            return new GeneratedReport(render(data), fileName(data.header()));
        }

        List<byte[]> pdfs = reports.stream().map(this::render).toList();
        return new GeneratedReport(pdfMerger.merge(pdfs, COMBINED_TITLE), combinedFileName(reports));
    }

    private byte[] render(ChangeOrderReportData data) {
        return pdfGenerator.generate(TEMPLATE, Map.of("report", data));
    }

    /** change-orders-&lt;jobNumber&gt;.pdf si todos son del mismo Job; si no, change-orders.pdf. */
    static String combinedFileName(List<ChangeOrderReportData> reports) {
        Set<String> jobNumbers = reports.stream()
                .map(report -> report.header().jobNumber())
                .collect(Collectors.toCollection(HashSet::new));
        String jobNumber = jobNumbers.size() == 1 ? jobNumbers.iterator().next() : null;
        return pdfFileName(COMBINED_FILE_PREFIX, jobNumber);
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
