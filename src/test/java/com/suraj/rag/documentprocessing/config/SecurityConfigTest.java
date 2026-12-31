package com.suraj.rag.documentprocessing.config;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.rag.documentprocessing.controller.DocumentController;
import com.suraj.rag.documentprocessing.dto.PagedResponse;
import com.suraj.rag.documentprocessing.properties.JwtSecurityProperties;
import com.suraj.rag.documentprocessing.service.DocumentProcessingService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DocumentController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(JwtSecurityProperties.class)
@TestPropertySource(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
class SecurityConfigTest {

    @Autowired private MockMvc mvc;

    @MockBean private DocumentProcessingService service;

    /** The application class turns on JPA auditing, which a web-only test has no model for. */
    @MockBean private JpaMetamodelMappingContext jpaMappingContext;

    @Test
    void chunksNeedAToken() throws Exception {
        mvc.perform(get("/documents/{id}/chunks", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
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
}
