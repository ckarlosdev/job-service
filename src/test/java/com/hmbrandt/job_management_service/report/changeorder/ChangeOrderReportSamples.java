package com.hmbrandt.job_management_service.report.changeorder;

import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.CostGroup;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.CostLine;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.CostSummary;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.DumpsterLine;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.Header;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.ResourceLine;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.SignatureBlock;
import com.hmbrandt.job_management_service.report.changeorder.ChangeOrderReportData.TaskSection;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/** Datos de ejemplo para las pruebas del reporte de change order. */
final class ChangeOrderReportSamples {

    static final ZonedDateTime GENERATED_AT = ZonedDateTime.of(2026, 12, 8, 14, 30, 0, 0, ZoneId.of("UTC"));

    private ChangeOrderReportSamples() {
    }

    static Header header(String jobNumber, String jobName) {
        return new Header(20L, 3, LocalDate.of(2026, 12, 1), "FINALIZED", new BigDecimal("1234.50"),
                jobNumber, jobName, "Jane Foreman", "jdoe", LocalDateTime.of(2026, 12, 1, 9, 15));
    }

    static TaskSection task(String name) {
        return new TaskSection(
                name,
                "Remove existing drywall on the second floor.\nHaul debris to the dumpster.",
                1, 3, 0, new BigDecimal("24.50"),
                "Work done after hours.",
                List.of(new ResourceLine("Skid steer", 1)), "Rented for two days.",
                List.of(new ResourceLine("Demo hammer", 2)), null,
                List.of(new DumpsterLine("Drywall", "20 yd", 1)), null
        );
    }

    static CostSummary costs() {
        CostGroup group = new CostGroup("Demolition", List.of(
                new CostLine("Labor", "Laborers", new BigDecimal("3"), new BigDecimal("8"),
                        new BigDecimal("45.00"), new BigDecimal("1080.00")),
                new CostLine("Dumpster", "1/2 load", BigDecimal.ONE, null,
                        new BigDecimal("154.50"), new BigDecimal("154.50"))
        ), new BigDecimal("1234.50"));
        return new CostSummary(List.of(group), new BigDecimal("1234.50"));
    }

    static ChangeOrderReportData report() {
        return new ChangeOrderReportData(header("24-015", "Main St. Renovation"),
                List.of(task("Demolition")), costs(),
                List.of(new SignatureBlock("FOREMAN", "Jane Foreman", pngDataUri()),
                        new SignatureBlock("CLIENT", "John Client", null)),
                GENERATED_AT);
    }

    static ChangeOrderReportData reportWithTasks(int taskCount) {
        List<TaskSection> tasks = new ArrayList<>();
        for (int i = 1; i <= taskCount; i++) {
            tasks.add(task("Task number " + i));
        }
        return new ChangeOrderReportData(header("24-015", "Main St. Renovation"), tasks, costs(),
                List.of(), GENERATED_AT);
    }

    static ChangeOrderReportData reportWithCostLines(int lineCount) {
        List<CostLine> lines = new ArrayList<>();
        for (int i = 1; i <= lineCount; i++) {
            lines.add(new CostLine("Material", "Material line " + i, BigDecimal.ONE, null,
                    new BigDecimal("10.00"), new BigDecimal("10.00")));
        }
        BigDecimal total = new BigDecimal("10.00").multiply(BigDecimal.valueOf(lineCount));
        CostSummary costs = new CostSummary(List.of(new CostGroup("Demolition", lines, total)), total);
        return new ChangeOrderReportData(header("24-015", "Main St. Renovation"), List.of(), costs,
                List.of(), GENERATED_AT);
    }

    static ChangeOrderReportData reportWith(Header header, TaskSection task) {
        return new ChangeOrderReportData(header, List.of(task), new CostSummary(List.of(), BigDecimal.ZERO),
                List.of(), GENERATED_AT);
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
        return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(png());
    }
}
