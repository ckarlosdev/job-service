package com.hmbrandt.job_management_service.controller;

import com.hmbrandt.job_management_service.dto.cost.ChangeOrderCostsResponse;
import com.hmbrandt.job_management_service.exception.ConflictException;
import com.hmbrandt.job_management_service.exception.FieldErrorDetail;
import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import com.hmbrandt.job_management_service.exception.ValidationException;
import com.hmbrandt.job_management_service.service.ChangeOrderCostService;
import com.hmbrandt.job_management_service.service.ChangeOrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP del PUT de costos: 200 / 400 (con errors) / 404 / 409. */
@WebMvcTest(
        controllers = ChangeOrderController.class,
        properties = {
                "ENV_PROFILE=dev",
                "JWT_SECRET_KEY=dGVzdC1vbmx5LXNlY3JldC1rZXktMzItYnl0ZXMtb2s=",
                "UPLOAD_DIR=target/test-uploads"
        }
)
@AutoConfigureMockMvc(addFilters = false)
class ChangeOrderCostsControllerTest {

    private static final String COSTS = "/api/v2/job-management/change-order/20/costs";

    private static final String VALID_BODY = """
            { "tasks": [ { "taskId": 19, "lines": [
                { "id": null, "category": "DUMPSTER", "description": "1/2 load",
                  "quantity": 1, "hours": null, "rate": 300.00 }
            ] } ] }
            """;

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ChangeOrderService changeOrderService;

    @MockBean
    private ChangeOrderCostService costService;

    // Requerido por @EnableJpaAuditing en la clase principal
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    void put_valid_200() throws Exception {
        when(costService.replaceCosts(eq(20L), any()))
                .thenReturn(new ChangeOrderCostsResponse(20L, new BigDecimal("300.00"), List.of()));

        mvc.perform(put(COSTS).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changeOrderId").value(20))
                .andExpect(jsonPath("$.amount").value(300.00));
    }

    @Test
    void put_validationErrors_400WithAllErrors() throws Exception {
        when(costService.replaceCosts(eq(20L), any())).thenThrow(new ValidationException(List.of(
                new FieldErrorDetail("tasks[0].lines[0].category", "Invalid category: FOO."),
                new FieldErrorDetail("tasks[0].lines[0].quantity", "quantity must be greater than 0.")
        )));

        mvc.perform(put(COSTS).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.timestamp", notNullValue()))
                .andExpect(jsonPath("$.errors", hasSize(2)))
                .andExpect(jsonPath("$.errors[0].path").value("tasks[0].lines[0].category"))
                .andExpect(jsonPath("$.errors[0].message").value("Invalid category: FOO."))
                .andExpect(jsonPath("$.errors[1].path").value("tasks[0].lines[0].quantity"));
    }

    @Test
    void put_notFinalized_409() throws Exception {
        when(costService.replaceCosts(eq(20L), any())).thenThrow(new ConflictException(
                "Costs can only be edited on FINALIZED change orders. Current status: DRAFT"));

        mvc.perform(put(COSTS).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(
                        "Costs can only be edited on FINALIZED change orders. Current status: DRAFT"))
                .andExpect(jsonPath("$.timestamp", notNullValue()));
    }

    @Test
    void put_notFound_404() throws Exception {
        when(costService.replaceCosts(eq(20L), any()))
                .thenThrow(new ResourceNotFoundException("Change order not found with id: 20"));

        mvc.perform(put(COSTS).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void put_wrongType_400WithFieldPath() throws Exception {
        String body = """
                { "tasks": [ { "taskId": 19, "lines": [
                    { "id": null, "category": "LABOR", "quantity": "abc", "rate": 10 }
                ] } ] }
                """;

        mvc.perform(put(COSTS).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.timestamp", notNullValue()))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].path").value("tasks[0].lines[0].quantity"))
                .andExpect(jsonPath("$.errors[0].message").value("Invalid value"));

        verifyNoInteractions(costService);
    }

    @Test
    void put_emptyBody_400() throws Exception {
        mvc.perform(put(COSTS).contentType(MediaType.APPLICATION_JSON).content(""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors", hasSize(1)))
                .andExpect(jsonPath("$.errors[0].path").value(""))
                .andExpect(jsonPath("$.errors[0].message").value("Malformed JSON request"));

        verifyNoInteractions(costService);
    }
}
