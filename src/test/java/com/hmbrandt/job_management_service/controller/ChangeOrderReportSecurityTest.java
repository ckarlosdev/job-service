package com.hmbrandt.job_management_service.controller;

import com.hmbrandt.job_management_service.config.SecurityConfig;
import com.hmbrandt.job_management_service.dto.report.GeneratedReport;
import com.hmbrandt.job_management_service.service.report.ChangeOrderReportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Cadena de seguridad de PRODUCCIÓN para el PDF: requiere JWT y expone Content-Disposition por CORS. */
@WebMvcTest(
        controllers = ChangeOrderReportController.class,
        properties = {
                "ENV_PROFILE=prod",
                "JWT_SECRET_KEY=dGVzdC1vbmx5LXNlY3JldC1rZXktMzItYnl0ZXMtb2s=",
                "UPLOAD_DIR=target/test-uploads"
        }
)
@Import(SecurityConfig.class)
class ChangeOrderReportSecurityTest {

    private static final String PDF_URL = "/api/v2/job-management/reports/change-orders/20/pdf";
    private static final String COMBINED_URL = "/api/v2/job-management/reports/change-orders/pdf";
    private static final String COMBINED_BODY = "[{\"changeOrderId\": 20}, {\"changeOrderId\": 21}]";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ChangeOrderReportService reportService;

    // Requerido por @EnableJpaAuditing en la clase principal
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    void withoutToken_returns401AndDoesNotGenerate() throws Exception {
        mvc.perform(get(PDF_URL)).andExpect(status().isUnauthorized());

        verifyNoInteractions(reportService);
    }

    @Test
    void withInvalidToken_returns401() throws Exception {
        mvc.perform(get(PDF_URL).header(HttpHeaders.AUTHORIZATION, "Bearer not-a-valid-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void combinedPdf_withoutToken_returns401AndDoesNotGenerate() throws Exception {
        mvc.perform(post(COMBINED_URL).contentType(MediaType.APPLICATION_JSON).content(COMBINED_BODY))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(reportService);
    }

    @Test
    void combinedPdf_withValidJwt_returnsPdfAndExposesContentDisposition() throws Exception {
        when(reportService.generateCombinedPdf(any()))
                .thenReturn(new GeneratedReport("%PDF-1.7".getBytes(), "change-orders.pdf"));

        mvc.perform(post(COMBINED_URL).with(jwt())
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(COMBINED_BODY))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        containsString(HttpHeaders.CONTENT_DISPOSITION)));
    }

    @Test
    void withValidJwt_returnsPdfAndExposesContentDispositionToAllowedOrigin() throws Exception {
        when(reportService.generatePdf(anyLong(), any()))
                .thenReturn(new GeneratedReport("%PDF-1.7".getBytes(), "change-order-20.pdf"));

        mvc.perform(get(PDF_URL).with(jwt()).header(HttpHeaders.ORIGIN, "http://localhost:5173"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                        containsString(HttpHeaders.CONTENT_DISPOSITION)));
    }
}
