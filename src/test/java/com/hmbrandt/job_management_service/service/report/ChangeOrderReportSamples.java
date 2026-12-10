package com.hmbrandt.job_management_service.service.report;

import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.CostLine;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.Crew;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.Header;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.ResourceItem;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.ResourceNote;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.SignatureBlock;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.TaskSection;
import com.hmbrandt.job_management_service.dto.report.ChangeOrderReportData.Totals;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Datos de ejemplo para las pruebas del reporte de change order (basados en el CO 2538-01 firmado). */
final class ChangeOrderReportSamples {

    static final ZonedDateTime GENERATED_AT = ZonedDateTime.of(2026, 12, 8, 14, 30, 0, 0, ZoneId.of("UTC"));

    private ChangeOrderReportSamples() {
    }

    static Header header(String jobNumber, String jobName) {
        String number = ChangeOrderReportAssembler.changeOrderNumber(jobNumber, 1);
        return new Header(20L, 1, number, LocalDate.of(2025, 10, 22), new BigDecimal("1512.00"),
                jobNumber, jobName, "Jane Foreman", "jdoe");
    }

    /** Tarea sin costos. */
    static TaskSection task(String name) {
        return task(name, List.of());
    }

    static TaskSection task(String name, List<CostLine> costs) {
        BigDecimal subtotal = costs.stream().map(CostLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new TaskSection(
                name,
                "Remove existing drywall ceiling on the 3rd floor.\nHaul debris to the dumpster.",
                new Crew(1, 1, 0, new BigDecimal("12.00"), "Work done after hours."),
                List.of(new ResourceItem("Equipment", "Skid steer", null, 1),
                        new ResourceItem("Tool", "Demo hammer", null, 2),
                        new ResourceItem("Dumpster", "Drywall", "20 yd", 1)),
                List.of(new ResourceNote("Equipment", "Rented for two days.")),
                costs,
                subtotal
        );
    }

    /** Líneas del CO 2538-01: Foreman $117 x 6, Labor $85 x 6, Disposal 1/2 load $300. */
    static List<CostLine> drywallCosts() {
        return List.of(
                new CostLine("Foreman", "Foreman", BigDecimal.ONE, new BigDecimal("6"),
                        new BigDecimal("117.00"), new BigDecimal("702.00")),
                new CostLine("Labor", "Laborer", BigDecimal.ONE, new BigDecimal("6"),
                        new BigDecimal("85.00"), new BigDecimal("510.00")),
                new CostLine("Dumpster", "Disposal 1/2 load", BigDecimal.ONE, null,
                        new BigDecimal("300.00"), new BigDecimal("300.00"))
        );
    }

    static final String SUBCONTRACTOR_TERMS = "We agree to furnish labor & materials complete in accordance with "
            + "the above specifications at the price stated above.";
    static final String CONTRACTOR_TERMS = "Above additional work to be performed under the same conditions as "
            + "specified in the original contract unless otherwise stipulated in writing.";

    static ChangeOrderReportData report() {
        return reportWithSignatures(
                new SignatureBlock("SUBCONTRACTOR", "Jane Foreman", pngDataUri(), LocalDate.of(2026, 12, 5)),
                new SignatureBlock("CONTRACTOR", "John Client", null, LocalDate.of(2026, 12, 6)));
    }

    static ChangeOrderReportData reportWithSignatures(SignatureBlock... signatures) {
        return new ChangeOrderReportData(header("2538", "Main St. Renovation"),
                List.of(task("Removal of drywall ceiling", drywallCosts()), task("Cleanup")),
                totals("1512.00"),
                List.of(signatures),
                GENERATED_AT);
    }

    static ChangeOrderReportData reportWithTasks(int taskCount) {
        List<TaskSection> tasks = new ArrayList<>();
        for (int i = 1; i <= taskCount; i++) {
            tasks.add(task("Task number " + i, i % 2 == 0 ? drywallCosts() : List.of()));
        }
        return new ChangeOrderReportData(header("2538", "Main St. Renovation"), tasks,
                totals("1512.00"), List.of(), GENERATED_AT);
    }

    static ChangeOrderReportData reportWithCostLines(int lineCount) {
        List<CostLine> lines = new ArrayList<>();
        for (int i = 1; i <= lineCount; i++) {
            lines.add(new CostLine("Material", "Material line " + i, BigDecimal.ONE, null,
                    new BigDecimal("10.00"), new BigDecimal("10.00")));
        }
        BigDecimal total = new BigDecimal("10.00").multiply(BigDecimal.valueOf(lineCount));
        return new ChangeOrderReportData(header("2538", "Main St. Renovation"),
                List.of(task("Demolition", lines)), totals(total, null, null), List.of(), GENERATED_AT);
    }

    static ChangeOrderReportData reportWith(Header header, TaskSection task) {
        return new ChangeOrderReportData(header, List.of(task), totals("0"), List.of(), GENERATED_AT);
    }

    /** CO 2538-01 con Sales Tax de 8.25 %: subtotal $1,512.00 + $124.74 = $1,636.74. */
    static ChangeOrderReportData reportWithAdjustment(String label) {
        return new ChangeOrderReportData(header("2538", "Main St. Renovation"),
                List.of(task("Removal of drywall ceiling", drywallCosts()), task("Cleanup")),
                totals(new BigDecimal("1512.00"), new BigDecimal("8.2500"), label),
                List.of(), GENERATED_AT);
    }

    /** Totales sin ajuste: total = subtotal. */
    static Totals totals(String subtotal) {
        return totals(new BigDecimal(subtotal), null, null);
    }

    static Totals totals(BigDecimal subtotal, BigDecimal percent, String label) {
        return ChangeOrderReportAssembler.totals(subtotal, percent, label);
    }

    static byte[] png() {
        BufferedImage image = new BufferedImage(120, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.BLACK);
        graphics.drawLine(5, 30, 115, 10);
        graphics.dispose();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static String pngDataUri() {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png());
    }
}
