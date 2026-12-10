package com.hmbrandt.job_management_service.dto.report;

import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.ValidationException;

import java.util.ArrayList;
import java.util.List;

/**
 * Un elemento del body de {@code POST /reports/change-orders/pdf}: el change order a imprimir y los datos de
 * presentación que este servicio no almacena (mismas reglas que los query params del PDF individual).
 */
public record ChangeOrderReportRequest(Long changeOrderId, String jobNumber, String jobName, String employeeName) {

    /** Máximo de change orders por petición: cada PDF se renderiza en memoria antes de unirlos. */
    public static final int MAX_BATCH_SIZE = 50;

    /**
     * Valida la lista completa y la convierte en items normalizados, en el mismo orden (se permiten repetidos).
     *
     * @throws ValidationException con todos los errores, cada uno con su ruta ({@code [1].changeOrderId})
     */
    public static List<ChangeOrderReportItem> validateAll(List<ChangeOrderReportRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new ValidationException(List.of(
                    new FieldErrorDetail("", "At least one change order is required.")));
        }
        if (requests.size() > MAX_BATCH_SIZE) {
            throw new ValidationException(List.of(new FieldErrorDetail("",
                    "At most " + MAX_BATCH_SIZE + " change orders can be printed at once.")));
        }

        List<FieldErrorDetail> errors = new ArrayList<>();
        List<ChangeOrderReportItem> items = new ArrayList<>(requests.size());
        for (int i = 0; i < requests.size(); i++) {
            String path = "[" + i + "]";
            ChangeOrderReportRequest request = requests.get(i);
            if (request == null) {
                errors.add(new FieldErrorDetail(path, "Change order entry must not be null."));
                continue;
            }
            if (request.changeOrderId() == null || request.changeOrderId() <= 0) {
                errors.add(new FieldErrorDetail(path + ".changeOrderId", "changeOrderId must be greater than 0."));
            }
            ChangeOrderReportParams params = ChangeOrderReportParams.of(path + ".", request.jobNumber(),
                    request.jobName(), request.employeeName(), errors);
            if (errors.isEmpty()) {
                items.add(new ChangeOrderReportItem(request.changeOrderId(), params));
            }
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        return List.copyOf(items);
    }
}
