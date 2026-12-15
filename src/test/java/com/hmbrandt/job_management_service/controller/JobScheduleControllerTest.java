package com.hmbrandt.job_management_service.controller;

import com.hmbrandt.job_management_service.dto.schedule.CopySchedulesRequest;
import com.hmbrandt.job_management_service.dto.schedule.ScheduleResponse;
import com.hmbrandt.job_management_service.exception.UnprocessableEntityException;
import com.hmbrandt.job_management_service.service.JobScheduleService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de POST schedules/copy: 201 con array de copias, 422 en errores de entrada. */
@WebMvcTest(
        controllers = JobScheduleController.class,
        properties = {
                "ENV_PROFILE=dev",
                "JWT_SECRET_KEY=dGVzdC1vbmx5LXNlY3JldC1rZXktMzItYnl0ZXMtb2s=",
                "UPLOAD_DIR=target/test-uploads"
        }
)
@AutoConfigureMockMvc(addFilters = false)
class JobScheduleControllerTest {

    private static final String COPY_URL = "/api/v2/job-management/schedules/copy";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JobScheduleService service;

    // Requerido por @EnableJpaAuditing en la clase principal
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    void copySchedules_returns201WithCopiesInContractFormat() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 3);
        when(service.copySchedules(new CopySchedulesRequest(List.of(101L, 102L), "2026-11-03")))
                .thenReturn(List.of(
                        new ScheduleResponse(501L, 13, date, LocalTime.of(6, 30), null, Set.of(3), NOW, NOW),
                        new ScheduleResponse(502L, 7, date, LocalTime.of(7, 0), "Llevar escalera", Set.of(3, 5), NOW, NOW)));

        mvc.perform(post(COPY_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "jobSchedulesIds": [101, 102], "date": "2026-11-03" }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].jobSchedulesId").value(501))
                .andExpect(jsonPath("$[0].jobsId").value(13))
                .andExpect(jsonPath("$[0].date").value("2026-11-03"))
                .andExpect(jsonPath("$[0].employeesIds[0]").value(3))
                .andExpect(jsonPath("$[0].scheduleComment").doesNotExist())
                .andExpect(jsonPath("$[1].jobSchedulesId").value(502))
                .andExpect(jsonPath("$[1].scheduleComment").value("Llevar escalera"));
    }

    @Test
    void copySchedules_invalidDateReachesServiceAndReturns422() throws Exception {
        when(service.copySchedules(new CopySchedulesRequest(List.of(101L), "not-a-date")))
                .thenThrow(new UnprocessableEntityException("Formato de fecha inválido en 'date'. Use YYYY-MM-DD."));

        mvc.perform(post(COPY_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "jobSchedulesIds": [101], "date": "not-a-date" }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Formato de fecha inválido en 'date'. Use YYYY-MM-DD."));
    }

    @Test
    void copySchedules_withoutBody_reachesServiceAndReturns422() throws Exception {
        when(service.copySchedules(isNull()))
                .thenThrow(new UnprocessableEntityException("jobSchedulesIds es obligatorio y no puede estar vacío."));

        mvc.perform(post(COPY_URL).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnprocessableEntity());
        verify(service).copySchedules(isNull());
    }

    @Test
    void copySchedules_emptyIds_returns422() throws Exception {
        when(service.copySchedules(any()))
                .thenThrow(new UnprocessableEntityException("jobSchedulesIds es obligatorio y no puede estar vacío."));

        mvc.perform(post(COPY_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "jobSchedulesIds": [], "date": "2026-11-03" }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("UNPROCESSABLE_ENTITY"));
    }
}
