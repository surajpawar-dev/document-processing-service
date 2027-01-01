package com.suraj.groundly.documentprocessing.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.groundly.documentprocessing.config.SecurityConfig;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.platform.config.PlatformWebConfig;
import com.suraj.groundly.documentprocessing.platform.security.ProblemSecurityHandlers;
import com.suraj.groundly.documentprocessing.properties.JwtSecurityProperties;
import com.suraj.groundly.documentprocessing.service.change.ChangeKind;
import com.suraj.groundly.documentprocessing.service.change.ChangeSide;
import com.suraj.groundly.documentprocessing.service.change.SentenceChange;
import com.suraj.groundly.documentprocessing.service.change.VersionChangeService;
import com.suraj.groundly.documentprocessing.service.change.VersionChanges;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(VersionChangeController.class)
@Import({SecurityConfig.class, ProblemSecurityHandlers.class, PlatformWebConfig.class})
@EnableConfigurationProperties(JwtSecurityProperties.class)
class VersionChangeControllerTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private VersionChangeService service;
    @MockitoBean private JpaMetamodelMappingContext jpaMappingContext;

    @Test
    void returnsTheChangesBetweenVersions() throws Exception {
        UUID id = UUID.randomUUID();
        ChangeSide added =
                new ChangeSide(
                        "Parking is free.",
                        List.of(),
                        UUID.randomUUID(),
                        2,
                        null,
                        "Parking is free.");
        when(service.changes(id))
                .thenReturn(
                        new VersionChanges(
                                id,
                                "policy.pdf",
                                2,
                                Instant.parse("2026-06-01T00:00:00Z"),
                                UUID.randomUUID(),
                                1,
                                Instant.parse("2026-01-01T00:00:00Z"),
                                true,
                                "1 sentence added.",
                                0,
                                1,
                                0,
                                4,
                                List.of(new SentenceChange(ChangeKind.ADDED, null, null, added)),
                                false));

        mvc.perform(get("/documents/{id}/changes", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("1 sentence added."))
                .andExpect(jsonPath("$.previousVersionNumber").value(1))
                .andExpect(jsonPath("$.changes[0].kind").value("ADDED"))
                .andExpect(jsonPath("$.changes[0].before").doesNotExist())
                .andExpect(jsonPath("$.changes[0].after.sentence").value("Parking is free."));
    }

    @Test
    void anUnknownDocumentIsNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.changes(id)).thenThrow(new DocumentNotFoundException(id));

        mvc.perform(get("/documents/{id}/changes", id)).andExpect(status().isNotFound());
    }
}
