package com.suraj.groundly.documentprocessing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.groundly.documentprocessing.config.SecurityConfig;
import com.suraj.groundly.documentprocessing.platform.config.PlatformWebConfig;
import com.suraj.groundly.documentprocessing.platform.security.ProblemSecurityHandlers;
import com.suraj.groundly.documentprocessing.properties.JwtSecurityProperties;
import com.suraj.groundly.documentprocessing.service.conflict.Conflict;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictKind;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictReport;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictService;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictSide;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ConflictController.class)
@Import({SecurityConfig.class, ProblemSecurityHandlers.class, PlatformWebConfig.class})
@EnableConfigurationProperties(JwtSecurityProperties.class)
class ConflictControllerTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private ConflictService service;
    @MockitoBean private JpaMetamodelMappingContext jpaMappingContext;

    private static ConflictSide side(String file, String sentence, String mark) {
        return new ConflictSide(
                UUID.randomUUID(),
                file,
                null,
                Instant.parse("2026-01-01T00:00:00Z"),
                1,
                UUID.randomUUID(),
                0,
                null,
                sentence,
                sentence,
                List.of(mark));
    }

    @Test
    void returnsTheDisagreementsWithBothSides() throws Exception {
        when(service.find(any()))
                .thenReturn(
                        new ConflictReport(
                                List.of(
                                        new Conflict(
                                                ConflictKind.NUMBERS,
                                                "One says 2, the other says 3.",
                                                side("old.pdf", "Two days remote.", "Two"),
                                                side("new.pdf", "Three days remote.", "Three"),
                                                0.75)),
                                2,
                                9,
                                false));

        mvc.perform(
                        post("/documents/conflicts")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentsChecked").value(2))
                .andExpect(jsonPath("$.conflicts[0].kind").value("NUMBERS"))
                .andExpect(jsonPath("$.conflicts[0].older.fileName").value("old.pdf"))
                .andExpect(jsonPath("$.conflicts[0].newer.marks[0]").value("Three"))
                .andExpect(jsonPath("$.conflicts[0].older.pageNumber").doesNotExist());
    }

    @Test
    void anEmptyBodyComparesTheNewestDocuments() throws Exception {
        when(service.find(any())).thenReturn(new ConflictReport(List.of(), 0, 0, false));

        mvc.perform(post("/documents/conflicts")).andExpect(status().isOk());
    }

    @Test
    void tooManyNamedDocumentsAreRefused() throws Exception {
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i <= ConflictService.MAX_DOCUMENTS; i++) {
            ids.append(i == 0 ? "" : ",").append('"').append(UUID.randomUUID()).append('"');
        }
        mvc.perform(
                        post("/documents/conflicts")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"documentIds\":[" + ids + "]}"))
                .andExpect(status().isBadRequest());
    }
}
