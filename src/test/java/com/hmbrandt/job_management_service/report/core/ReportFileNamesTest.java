package com.hmbrandt.job_management_service.report.core;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReportFileNamesTest {

    @Test
    void joinsAndSanitizesParts() {
        assertThat(ReportFileNames.pdf("change-order", "24-015", "CO3")).isEqualTo("change-order-24-015-co3.pdf");
        assertThat(ReportFileNames.pdf("Work Order", "Año #125")).isEqualTo("work-order-a-o-125.pdf");
    }

    @Test
    void removesPathAndHeaderSpecialCharacters() {
        assertThat(ReportFileNames.pdf("../../etc/passwd")).isEqualTo("etc-passwd.pdf");
        assertThat(ReportFileNames.pdf("a\"b;c\r\nd")).isEqualTo("a-b-c-d.pdf");
    }

    @Test
    void skipsEmptyPartsAndFallsBackToReport() {
        assertThat(ReportFileNames.pdf("change-order", null, " ", "20")).isEqualTo("change-order-20.pdf");
        assertThat(ReportFileNames.pdf(null, "!!!")).isEqualTo("report.pdf");
    }

    @Test
    void limitsLength() {
        assertThat(ReportFileNames.pdf("x".repeat(500))).hasSize(120 + ".pdf".length());
    }
}
