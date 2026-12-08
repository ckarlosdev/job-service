package com.hmbrandt.job_management_service.report.changeorder;

import com.hmbrandt.job_management_service.exception.ResourceNotFoundException;
import com.hmbrandt.job_management_service.report.core.GeneratedReport;
import com.hmbrandt.job_management_service.report.core.ReportGenerationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrato HTTP del PDF de change order: 200 (headers + bytes) / 400 / 403 / 404 / 500, errores en JSON. */
@WebMvcTest(
        controllers = ChangeOrderReportController.class,
        properties = {
                "ENV_PROFILE=dev",
                "JWT_SECRET_KEY=dGVzdC1vbmx5LXNlY3JldC1rZXktMzItYnl0ZXMtb2s=",
                "UPLOAD_DIR=target/test-uploads"
        }
)
@AutoConfigureMockMvc(addFilters = false)
class ChangeOrderReportControllerTest {

    private static final String PDF_URL = "/api/v2/job-management/reports/change-orders/{id}/pdf";
    private static final byte[] PDF = "%PDF-1.7 test".getBytes();

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ChangeOrderReportService reportService;

    // Requerido por @EnableJpaAuditing en la clase principal
    @MockBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    void returnsPdfAsAttachment() throws Exception {
        when(reportService.generatePdf(eq(20L), any()))
                .thenReturn(new GeneratedReport(PDF, "change-order-24-015-co3.pdf"));

        mvc.perform(get(PDF_URL, 20)
                        .param("jobNumber", " 24-015 ")
                        .param("jobName", "Main St.")
                        .param("employeeName", "Jane Foreman"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"change-order-24-015-co3.pdf\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, PDF.length))
                .andExpect(content().bytes(PDF));

        verify(reportService).generatePdf(20L, new ChangeOrderReportParams("24-015", "Main St.", "Jane Foreman"));
    }

    @Test
    void worksWithoutOptionalParams() throws Exception {
        when(reportService.generatePdf(20L, ChangeOrderReportParams.EMPTY))
                .thenReturn(new GeneratedReport(PDF, "change-order-20.pdf"));

        mvc.perform(get(PDF_URL, 20)).andExpect(status().isOk());
    }

    @Test
    void invalidParams_return400WithAllErrors() throws Exception {
        mvc.perform(get(PDF_URL, 20)
                        .param("jobNumber", "x".repeat(51))
                        .param("employeeName", "line\u0000break"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors[0].path").value("jobNumber"))
                .andExpect(jsonPath("$.errors[1].path").value("employeeName"));

        verifyNoInteractions(reportService);
    }

    @Test
    void nonPositiveId_returns400() throws Exception {
        mvc.perform(get(PDF_URL, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].path").value("changeOrderId"));

        verifyNoInteractions(reportService);
    }

    @Test
    void nonNumericId_returns400() throws Exception {
        mvc.perform(get(PDF_URL, "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].path").value("changeOrderId"));
    }

    @Test
    void missingChangeOrder_returns404Json() throws Exception {
        when(reportService.generatePdf(anyLong(), any()))
                .thenThrow(new ResourceNotFoundException("Change order not found with id: 99"));

        mvc.perform(get(PDF_URL, 99))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Change order not found with id: 99"));
    }

    @Test
    void accessDenied_returns403Json() throws Exception {
        when(reportService.generatePdf(anyLong(), any())).thenThrow(new AccessDeniedException("denied"));

        mvc.perform(get(PDF_URL, 20))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void generationFailure_returns500WithoutInternalDetails() throws Exception {
        when(reportService.generatePdf(anyLong(), any())).thenThrow(new ReportGenerationException(
                "Could not generate PDF from template 'change-order'", new IOException("disk path C:/secret")));

        mvc.perform(get(PDF_URL, 20).accept(MediaType.APPLICATION_JSON, MediaType.ALL))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("The report could not be generated."))
                .andExpect(content().string(not(containsString("secret"))));
    }
}
