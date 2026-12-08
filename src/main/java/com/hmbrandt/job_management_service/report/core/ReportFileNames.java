package com.hmbrandt.job_management_service.report.core;

import java.util.Locale;
import java.util.StringJoiner;

/** Nombres de archivo seguros para {@code Content-Disposition}: solo [a-z0-9._-], sin rutas ni comillas. */
public final class ReportFileNames {

    private static final int MAX_LENGTH = 120;

    private ReportFileNames() {
    }

    /**
     * Une las partes no vacías con "-", las sanea y agrega la extensión.
     * Ej.: {@code pdf("change-order", "24-015", "CO3")} → {@code change-order-24-015-co3.pdf}.
     */
    public static String pdf(String... parts) {
        StringJoiner joiner = new StringJoiner("-");
        for (String part : parts) {
            String clean = sanitize(part);
            if (!clean.isEmpty()) {
                joiner.add(clean);
            }
        }
        String base = joiner.length() == 0 ? "report" : joiner.toString();
        if (base.length() > MAX_LENGTH) {
            base = base.substring(0, MAX_LENGTH);
        }
        return base + ".pdf";
    }

    static String sanitize(String value) {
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
