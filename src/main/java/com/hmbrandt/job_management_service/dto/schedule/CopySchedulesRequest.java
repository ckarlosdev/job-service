package com.hmbrandt.job_management_service.dto.schedule;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * Copiar programaciones a otra fecha. Sin anotaciones de validación a propósito:
 * todos los errores de entrada deben responder 422 (no el 400 de Bean Validation ni de Jackson),
 * por eso date llega como String y se valida en el servicio.
 */
public record CopySchedulesRequest(
        @JsonProperty("jobSchedulesIds")
        List<Long> jobSchedulesIds,

        @Schema(type = "string", format = "date", example = "2026-11-03")
        String date
) {
}
