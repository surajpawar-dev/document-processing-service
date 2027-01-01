package com.suraj.groundly.documentprocessing.config;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.groundly.documentprocessing.controller.DocumentController;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.platform.config.PlatformWebConfig;
import com.suraj.groundly.documentprocessing.platform.security.ProblemSecurityHandlers;
import com.suraj.groundly.documentprocessing.properties.JwtSecurityProperties;
import com.suraj.groundly.documentprocessing.service.DocumentProcessingService;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.deletion.DocumentDeletionService;
import com.suraj.groundly.documentprocessing.service.file.DocumentFileService;
import com.suraj.groundly.documentprocessing.service.usage.DocumentUsageService;
import com.suraj.groundly.documentprocessing.service.version.DocumentVersionService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DocumentController.class)
@Import({SecurityConfig.class, ProblemSecurityHandlers.class, PlatformWebConfig.class})
@EnableConfigurationProperties(JwtSecurityProperties.class)
@TestPropertySource(
        properties = {
            "security.jwt.enabled=true",
            "security.jwt.issuer-uri=http://auth.test",
            "platform.cors.allowed-origins=http://ui.test"
        })
class SecurityConfigTest {

    @Autowired private MockMvc mvc;

    @MockitoBean private DocumentProcessingService service;

    @MockitoBean private DocumentDeletionService deletionService;

    @MockitoBean private DocumentVersionService versionService;

    @MockitoBean private DocumentFileService fileService;

    @MockitoBean private DocumentAccess documentAccess;

    @MockitoBean private DocumentUsageService usageService;

    /** The application class turns on JPA auditing, which a web-only test has no model for. */
    @MockitoBean private JpaMetamodelMappingContext jpaMappingContext;

    @Test
    void chunksNeedATokenAndTheRefusalIsAProblem() throws Exception {
        mvc.perform(get("/documents/{id}/chunks", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("problem")))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void serviceTokenCanReadChunks() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.getChunks(eq(id), any()))
                .thenReturn(new PagedResponse<>(List.of(), 0, 50, 0, 0, true, true));
        mvc.perform(
                        get("/documents/{id}/chunks", id)
                                .with(jwt().jwt(token -> token.subject("embedding-service"))))
                .andExpect(status().isOk());
    }

    @Test
    void theUiOriginIsAllowedAndOthersAreNot() throws Exception {
        mvc.perform(
                        options("/documents/{id}", UUID.randomUUID())
                                .header(HttpHeaders.ORIGIN, "http://ui.test")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(
                        header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://ui.test"));
        mvc.perform(
                        options("/documents/{id}", UUID.randomUUID())
                                .header(HttpHeaders.ORIGIN, "http://evil.test")
                                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }
}
