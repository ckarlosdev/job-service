package com.hmbrandt.job_management_service.dto.report;

import java.util.Objects;

/** Un change order a incluir en el PDF combinado, ya validado y con sus datos de presentación normalizados. */
public record ChangeOrderReportItem(long changeOrderId, ChangeOrderReportParams params) {

    public ChangeOrderReportItem {
        Objects.requireNonNull(params, "params");
    }
}
