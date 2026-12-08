package com.hmbrandt.job_management_service.report.changeorder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Modelo del reporte de Change Order: exactamente lo que la plantilla necesita, ya filtrado y agrupado.
 * Desacopla el formato del documento de las entidades JPA y de los DTOs de la API.
 */
public record ChangeOrderReportData(
        Header header,
        List<TaskSection> tasks,
        CostSummary costs,
        List<SignatureBlock> signatures,
        ZonedDateTime generatedAt
) {

    public record Header(
            Long changeOrderId,
            Integer orderNumber,
            LocalDate orderDate,
            String status,
            BigDecimal amount,
            String jobNumber,
            String jobName,
            String employeeName,
            String createdBy,
            LocalDateTime createdAt
    ) {}

    public record TaskSection(
            String name,
            String description,
            Integer foreman,
            Integer labor,
            Integer other,
            BigDecimal totalHours,
            String comments,
            List<ResourceLine> equipments,
            String equipmentComments,
            List<ResourceLine> tools,
            String toolComments,
            List<DumpsterLine> dumpsters,
            String dumpsterComments
    ) {}

    public record ResourceLine(String name, Integer quantity) {}

    public record DumpsterLine(String materialType, String size, Integer quantity) {}

    /** Líneas de costo agrupadas por tarea. {@code total} es el monto del change order. */
    public record CostSummary(List<CostGroup> groups, BigDecimal total) {

        public boolean hasLines() {
            return !groups.isEmpty();
        }
    }

    public record CostGroup(String taskName, List<CostLine> lines, BigDecimal subtotal) {}

    public record CostLine(
            String category,
            String description,
            BigDecimal quantity,
            BigDecimal hours,
            BigDecimal rate,
            BigDecimal total
    ) {}

    /** {@code imageDataUri} es null si el archivo de la firma no está disponible. */
    public record SignatureBlock(String role, String name, String imageDataUri) {}
}
