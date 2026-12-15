package com.hmbrandt.job_management_service.config;

import com.hmbrandt.job_management_service.controller.AbsenceController;
import com.hmbrandt.job_management_service.controller.JobScheduleController;
import com.hmbrandt.job_management_service.controller.PublishedDayController;
import com.hmbrandt.job_management_service.exception.UnprocessableEntityException;
import com.hmbrandt.job_management_service.service.AbsenceService;
import com.hmbrandt.job_management_service.service.JobScheduleService;
import com.hmbrandt.job_management_service.service.PublishedDayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifica la cadena de seguridad de PRODUCCIÓN (perfil "prod"):
 * los GET de schedules, absences y published-days son públicos; el resto sigue protegido.
 */
@WebMvcTest(
        controllers = {JobScheduleController.class, AbsenceController.class, PublishedDayController.class},
        properties = {
                "ENV_PROFILE=prod",
                "JWT_SECRET_KEY=dGVzdC1vbmx5LXNlY3JldC1rZXktMzItYnl0ZXMtb2s=",
                "UPLOAD_DIR=target/test-uploads"
        }
)
@Import(SecurityConfig.class)
class PublicEndpointsSecurityTest {

    private static final String SCHEDULES = "/api/v2/job-management/schedules";
    private static final String ABSENCES = "/api/v2/job-management/absences";
    private static final String PUBLISHED_DAYS = "/api/v2/job-management/published-days";
    private static final String INVALID_TOKEN = "Bearer not-a-valid-jwt";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JobScheduleService scheduleService;

    @MockBean
    private AbsenceService absenceService;

    @MockBean
    private PublishedDayService publishedDayService;

    // Requerido por @EnableJpaAuditing en la clase principal
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    // ---------- Endpoints públicos ----------

    @Test
    void getSchedules_withoutToken_returns200() throws Exception {
        when(scheduleService.getSchedulesByDateRange(any(), any())).thenReturn(List.of());

        mvc.perform(get(SCHEDULES).param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk());
    }

    @Test
    void getAbsences_withoutToken_returns200() throws Exception {
        when(absenceService.getAbsences(any(), any())).thenReturn(List.of());

        mvc.perform(get(ABSENCES).param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk());
    }

    @Test
    void getPublishedDays_withoutToken_returns200() throws Exception {
        when(publishedDayService.getPublishedDays(any(), any())).thenReturn(List.of());

        mvc.perform(get(PUBLISHED_DAYS).param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isOk());
    }

    @Test
    void getPublishedDays_withInvalidToken_isIgnoredAndReturns200() throws Exception {
        when(publishedDayService.getPublishedDays(any(), any())).thenReturn(List.of());

        mvc.perform(get(PUBLISHED_DAYS).param("from", "2026-12-01").param("to", "2026-12-31")
                        .header(HttpHeaders.AUTHORIZATION, INVALID_TOKEN))
                .andExpect(status().isOk());
    }

    @Test
    void getSchedules_withInvalidToken_isIgnoredAndReturns200() throws Exception {
        when(scheduleService.getSchedulesByDateRange(any(), any())).thenReturn(List.of());

        mvc.perform(get(SCHEDULES).param("from", "2026-12-01").param("to", "2026-12-31")
                        .header(HttpHeaders.AUTHORIZATION, INVALID_TOKEN))
                .andExpect(status().isOk());
    }

    @Test
    void getAbsences_withInvalidToken_isIgnoredAndReturns200() throws Exception {
        when(absenceService.getAbsences(any(), any())).thenReturn(List.of());

        mvc.perform(get(ABSENCES).param("from", "2026-12-01").param("to", "2026-12-31")
                        .header(HttpHeaders.AUTHORIZATION, INVALID_TOKEN))
                .andExpect(status().isOk());
    }

    // ---------- Validación de parámetros de GET absences ----------

    @Test
    void getAbsences_withoutParams_returns400() throws Exception {
        mvc.perform(get(ABSENCES)).andExpect(status().isBadRequest());
    }

    @Test
    void getAbsences_withOnlyFrom_returns400() throws Exception {
        mvc.perform(get(ABSENCES).param("from", "2026-12-01")).andExpect(status().isBadRequest());
    }

    @Test
    void getAbsences_withInvalidDate_returns400() throws Exception {
        mvc.perform(get(ABSENCES).param("from", "01/12/2026").param("to", "2026-12-31"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getAbsences_withFromAfterTo_returns422() throws Exception {
        when(absenceService.getAbsences(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 1)))
                .thenThrow(new UnprocessableEntityException("La fecha 'from' no puede ser posterior a 'to'."));

        mvc.perform(get(ABSENCES).param("from", "2026-12-31").param("to", "2026-12-01"))
                .andExpect(status().isUnprocessableEntity());
    }

    // ---------- El resto sigue protegido ----------

    @Test
    void postSchedule_withoutToken_returns401() throws Exception {
        mvc.perform(post(SCHEDULES).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void patchSchedule_withoutToken_returns401() throws Exception {
        mvc.perform(patch(SCHEDULES + "/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteSchedule_withoutToken_returns401() throws Exception {
        mvc.perform(delete(SCHEDULES + "/1")).andExpect(status().isUnauthorized());
    }

    @Test
    void postAbsence_withoutToken_returns401() throws Exception {
        mvc.perform(post(ABSENCES).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteAbsence_withoutToken_returns401() throws Exception {
        mvc.perform(delete(ABSENCES + "/1")).andExpect(status().isUnauthorized());
    }

    @Test
    void postAbsence_withInvalidToken_returns401() throws Exception {
        mvc.perform(post(ABSENCES).contentType(MediaType.APPLICATION_JSON).content("{}")
                        .header(HttpHeaders.AUTHORIZATION, INVALID_TOKEN))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publishDay_withoutToken_returns401() throws Exception {
        mvc.perform(put(PUBLISHED_DAYS + "/2026-11-02")).andExpect(status().isUnauthorized());
    }

    @Test
    void unpublishDay_withoutToken_returns401() throws Exception {
        mvc.perform(delete(PUBLISHED_DAYS + "/2026-11-02")).andExpect(status().isUnauthorized());
    }

    // ---------- CORS ----------

    @Test
    void corsPreflight_fromHmBrandtGithubPages_isAllowed() throws Exception {
        mvc.perform(options(ABSENCES)
                        .header(HttpHeaders.ORIGIN, "https://hm-brandt.github.io")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://hm-brandt.github.io"));
    }

    @Test
    void corsPreflight_fromUnknownOrigin_isRejected() throws Exception {
        mvc.perform(options(ABSENCES)
                        .header(HttpHeaders.ORIGIN, "https://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }
}
