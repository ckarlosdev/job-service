package com.hmbrandt.job_management_service.controller;

import com.hmbrandt.job_management_service.dto.schedule.PublishedDayResponse;
import com.hmbrandt.job_management_service.exception.UnprocessableEntityException;
import com.hmbrandt.job_management_service.service.PublishedDayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP de published-days: formato JSON (fechas ISO, publishedAt en UTC), 200 / 204 / 400 / 422. */
@WebMvcTest(
        controllers = PublishedDayController.class,
        properties = {
                "ENV_PROFILE=dev",
                "JWT_SECRET_KEY=dGVzdC1vbmx5LXNlY3JldC1rZXktMzItYnl0ZXMtb2s=",
                "UPLOAD_DIR=target/test-uploads"
        }
)
@AutoConfigureMockMvc(addFilters = false)
class PublishedDayControllerTest {

    private static final String URL = "/api/v2/job-management/published-days";
    private static final PublishedDayResponse DAY = new PublishedDayResponse(
            LocalDate.of(2026, 11, 2), Instant.parse("2026-11-02T16:05:00Z"), "Demo User");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private PublishedDayService service;

    // Requerido por @EnableJpaAuditing en la clase principal
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    void getPublishedDays_returnsArrayInContractFormat() throws Exception {
        when(service.getPublishedDays(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)))
                .thenReturn(List.of(DAY));

        mvc.perform(get(URL).param("from", "2026-11-01").param("to", "2026-11-30"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{ "date": "2026-11-02", "publishedAt": "2026-11-02T16:05:00Z", "publishedBy": "Demo User" }]
                        """, true));
    }

    @Test
    void getPublishedDays_withoutParams_returns400() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isBadRequest());
    }

    @Test
    void getPublishedDays_withFromAfterTo_returns422() throws Exception {
        when(service.getPublishedDays(any(), any()))
                .thenThrow(new UnprocessableEntityException("La fecha 'from' no puede ser posterior a 'to'."));

        mvc.perform(get(URL).param("from", "2026-12-31").param("to", "2026-12-01"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void publishDay_returnsPublishedDay() throws Exception {
        when(service.publishDay(LocalDate.of(2026, 11, 2))).thenReturn(DAY);

        mvc.perform(put(URL + "/2026-11-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-11-02"))
                .andExpect(jsonPath("$.publishedAt").value("2026-11-02T16:05:00Z"))
                .andExpect(jsonPath("$.publishedBy").value("Demo User"));
    }

    @Test
    void publishDay_withInvalidDate_returns400() throws Exception {
        mvc.perform(put(URL + "/02-11-2026"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].path").value("date"));
        verifyNoInteractions(service);
    }

    @Test
    void unpublishDay_returns204() throws Exception {
        mvc.perform(delete(URL + "/2026-11-02")).andExpect(status().isNoContent());
        verify(service).unpublishDay(LocalDate.of(2026, 11, 2));
    }
}
