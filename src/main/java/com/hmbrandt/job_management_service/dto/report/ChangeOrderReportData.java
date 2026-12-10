package com.hmbrandt.job_management_service.dto.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Modelo del reporte de Change Order: exactamente lo que la plantilla necesita, ya filtrado y agrupado.
 * Desacopla el formato del documento de las entidades JPA y de los DTOs de la API.
 *
 * @param totals subtotal de costos, ajuste porcentual y total ("Change the original contract amount by")
 */
public record ChangeOrderReportData(
        Header header,
        List<TaskSection> tasks,
        Totals totals,
        List<SignatureBlock> signatures,
        ZonedDateTime generatedAt
) {

    /**
     * Totales del change order. Regla única (la misma que usa el frontend):
     * {@code adjustmentAmount = round(subtotal × adjustmentPercent / 100, 2, HALF_UP)},
     * {@code total = subtotal + adjustmentAmount}.
     *
     * @param adjustmentPercent en puntos porcentuales (8.25 = 8.25 %); 0 si no hay ajuste
     * @param adjustmentLabel   concepto del ajuste (p. ej. "Sales Tax"); null si no se indicó
     */
    public record Totals(
            BigDecimal subtotal,
            BigDecimal adjustmentPercent,
            String adjustmentLabel,
            BigDecimal adjustmentAmount,
            BigDecimal total
    ) {

        public boolean hasAdjustment() {
            return adjustmentPercent != null && adjustmentPercent.signum() > 0;
        }

        /** Porcentaje sin ceros sobrantes: 8.2500 → "8.25", 8.8750 → "8.875", 10.0000 → "10". */
        public String adjustmentPercentText() {
            return adjustmentPercent == null ? "0" : adjustmentPercent.stripTrailingZeros().toPlainString();
        }
    }

    /**
     * @param changeOrderNumber número visible del documento: {@code <jobNumber>-<orderNumber 2 dígitos>}
     *                          (p. ej. {@code 2538-01}), o solo el número de orden si no se envió el Job
     */
    public record Header(
            Long changeOrderId,
            Integer orderNumber,
            String changeOrderNumber,
            LocalDate orderDate,
            BigDecimal amount,
            String jobNumber,
            String jobName,
            String employeeName,
            String createdBy
    ) {}

    /** Una tarea del change order con su cuadrilla, recursos y las líneas de costo registradas para ella. */
    public record TaskSection(
            String name,
            String description,
            Crew crew,
            List<ResourceItem> resources,
            List<ResourceNote> resourceNotes,
            List<CostLine> costs,
            BigDecimal costSubtotal
    ) {

        public boolean hasResources() {
            return !resources.isEmpty() || !resourceNotes.isEmpty();
        }

        public boolean hasCosts() {
            return !costs.isEmpty();
        }
    }

    /** Cuadrilla de la tarea: personas, horas totales y comentario general. */
    public record Crew(Integer foreman, Integer labor, Integer other, BigDecimal totalHours, String comments) {}

    /**
     * Equipo, herramienta o dumpster, en una sola tabla compacta.
     *
     * @param type   Equipment, Tool o Dumpster
     * @param detail tamaño del dumpster; null en los demás
     */
    public record ResourceItem(String type, String name, String detail, Integer quantity) {}

    /** Comentario de un tipo de recurso (p. ej. "Equipment: rented for two days"). */
    public record ResourceNote(String type, String comment) {}

    public record CostLine(
            String category,
            String description,
            BigDecimal quantity,
            BigDecimal hours,
            BigDecimal rate,
            BigDecimal total
    ) {}

    /**
     * @param role         SUBCONTRACTOR, CONTRACTOR u otro; la plantilla agrega el texto legal de los dos primeros
     * @param imageDataUri null si el archivo de la firma no está disponible
     * @param signedDate   fecha en que se registró la firma (sin hora); null si no se conoce
     */
    public record SignatureBlock(String role, String name, String imageDataUri, LocalDate signedDate) {}
}
