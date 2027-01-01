package com.suraj.groundly.documentprocessing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.groundly.documentprocessing.config.SecurityConfig;
import com.suraj.groundly.documentprocessing.dto.DocumentResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentStatusResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentUsageResponse;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.enums.DocumentSourceType;
import com.suraj.groundly.documentprocessing.exception.DocumentBusyException;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.exception.DocumentReadException;
import com.suraj.groundly.documentprocessing.platform.config.PlatformWebConfig;
import com.suraj.groundly.documentprocessing.platform.security.ProblemSecurityHandlers;
import com.suraj.groundly.documentprocessing.properties.JwtSecurityProperties;
import com.suraj.groundly.documentprocessing.service.DocumentProcessingService;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.deletion.DocumentDeletionService;
import com.suraj.groundly.documentprocessing.service.file.DocumentFile;
import com.suraj.groundly.documentprocessing.service.file.DocumentFileService;
import com.suraj.groundly.documentprocessing.service.usage.DocumentUsageService;
import com.suraj.groundly.documentprocessing.service.version.DocumentVersionService;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DocumentController.class)
@Import({SecurityConfig.class, ProblemSecurityHandlers.class, PlatformWebConfig.class})
@EnableConfigurationProperties(JwtSecurityProperties.class)
class DocumentControllerTest {

    private static final UUID ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Autowired private MockMvc mvc;

    @MockitoBean private DocumentProcessingService service;

    @MockitoBean private DocumentDeletionService deletionService;

    @MockitoBean private DocumentVersionService versionService;

    @MockitoBean private DocumentFileService fileService;

    @MockitoBean private DocumentAccess documentAccess;

    @MockitoBean private DocumentUsageService usageService;

    @MockitoBean private JpaMetamodelMappingContext jpaMappingContext;

    private static DocumentResponse response(DocumentProcessingStatus status) {
        return new DocumentResponse(
                ID,
                "a.pdf",
                "application/pdf",
                DocumentSourceType.S3,
                "bucket",
                "key",
                "c",
                status,
                "en",
                null,
                0,
                null,
                Map.of(),
                Instant.EPOCH,
                Instant.EPOCH,
                0L,
                "user-1",
                1);
    }

    @Test
    void processingIsAcceptedWithTheDocumentLocation() throws Exception {
        when(service.process(any())).thenReturn(response(DocumentProcessingStatus.RECEIVED));

        mvc.perform(
                        post("/documents/process")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"fileName\":\"a.pdf\",\"s3Bucket\":\"b\","
                                                + "\"s3Key\":\"k\",\"checksum\":\"c\"}"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "http://localhost/documents/" + ID))
                .andExpect(jsonPath("$.processingStatus").value("RECEIVED"));
    }

    @Test
    void aMissingFieldIsABadRequestProblem() throws Exception {
        mvc.perform(
                        post("/documents/process")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"fileName\":\"a.pdf\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void anUnknownDocumentIsANotFoundProblem() throws Exception {
        when(service.getDocument(ID)).thenThrow(new DocumentNotFoundException(ID));

        mvc.perform(get("/documents/{id}", ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DOCUMENT_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Document not found: " + ID));
    }

    @Test
    void anUnreadableDocumentIsUnprocessable() throws Exception {
        when(service.reprocess(ID))
                .thenThrow(new DocumentReadException("bad pdf", new IllegalStateException()));

        mvc.perform(post("/documents/{id}/reprocess", ID))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DOCUMENT_READ_FAILED"));
    }

    @Test
    void statusAndChunksAreReturned() throws Exception {
        when(service.getStatus(ID))
                .thenReturn(
                        new DocumentStatusResponse(
                                ID, DocumentProcessingStatus.READY, null, Instant.EPOCH));
        when(service.getChunks(eq(ID), any(Pageable.class)))
                .thenReturn(new PagedResponse<>(List.of(), 1, 10, 0, 0, false, true));

        mvc.perform(get("/documents/{id}/status", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));
        mvc.perform(get("/documents/{id}/chunks", ID).param("page", "1").param("size", "10"))
                .andExpect(status().isOk());
        verify(service)
                .getChunks(ID, PageRequest.of(1, 10, Sort.by(Sort.Direction.ASC, "chunkOrder")));
    }

    @Test
    void chunksCanBeFilteredToOnePage() throws Exception {
        when(service.getPageChunks(eq(ID), eq(3), any(Pageable.class)))
                .thenReturn(new PagedResponse<>(List.of(), 0, 50, 0, 0, true, true));

        mvc.perform(get("/documents/{id}/chunks", ID).param("pageNumber", "3"))
                .andExpect(status().isOk());

        verify(service)
                .getPageChunks(
                        ID, 3, PageRequest.of(0, 50, Sort.by(Sort.Direction.ASC, "chunkOrder")));
    }

    @Test
    void aPageNumberBelowOneIsRefused() throws Exception {
        mvc.perform(get("/documents/{id}/chunks", ID).param("pageNumber", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theOriginalFileIsSentWithSafeHeaders() throws Exception {
        when(fileService.open(ID))
                .thenReturn(
                        new DocumentFile(
                                "report.pdf",
                                MediaType.APPLICATION_PDF,
                                "inline",
                                new ByteArrayInputStream("%PDF".getBytes(StandardCharsets.UTF_8))));

        mvc.perform(get("/documents/{id}/file", ID))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(
                        header().string("Content-Disposition", "inline; filename=\"report.pdf\""))
                .andExpect(header().string("Content-Security-Policy", "sandbox"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().string("%PDF"));
    }

    @Test
    void aNameOutsidePlainLettersIsEncoded() throws Exception {
        when(fileService.open(ID))
                .thenReturn(
                        new DocumentFile(
                                "résumé.pdf",
                                MediaType.APPLICATION_PDF,
                                "attachment",
                                new ByteArrayInputStream(new byte[0])));

        mvc.perform(get("/documents/{id}/file", ID))
                .andExpect(
                        header().string(
                                        "Content-Disposition",
                                        org.hamcrest.Matchers.containsString(
                                                "filename*=UTF-8''r%C3%A9sum%C3%A9.pdf")));
    }

    @Test
    void aFileWithoutANameIsStillSent() throws Exception {
        when(fileService.open(ID))
                .thenReturn(
                        new DocumentFile(
                                null,
                                MediaType.TEXT_PLAIN,
                                "inline",
                                new ByteArrayInputStream(new byte[0])));

        mvc.perform(get("/documents/{id}/file", ID))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "inline"));
    }

    @Test
    void someoneElsesFileIsNotFound() throws Exception {
        when(fileService.open(ID)).thenThrow(new DocumentNotFoundException(ID));

        mvc.perform(get("/documents/{id}/file", ID)).andExpect(status().isNotFound());
    }

    @Test
    void aPageLargerThanTheLimitIsRefused() throws Exception {
        mvc.perform(get("/documents/{id}/chunks", ID).param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void documentsAreListedNewestFirst() throws Exception {
        when(service.listDocuments(any(Pageable.class)))
                .thenReturn(
                        new PagedResponse<>(
                                List.of(response(DocumentProcessingStatus.INDEXED)),
                                0,
                                20,
                                1,
                                1,
                                true,
                                true));

        mvc.perform(get("/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(ID.toString()));
        verify(service)
                .listDocuments(PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @Test
    void aDeletedDocumentHasNoContent() throws Exception {
        mvc.perform(delete("/documents/{id}", ID)).andExpect(status().isNoContent());
        verify(deletionService).delete(ID);
    }

    @Test
    void aDocumentBeingProcessedCannotBeDeleted() throws Exception {
        doThrow(new DocumentBusyException(ID)).when(deletionService).delete(ID);

        mvc.perform(delete("/documents/{id}", ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCUMENT_BUSY"));
    }

    @Test
    void theReadableDocumentsAmongThoseAskedAboutAreReturned() throws Exception {
        UUID other = UUID.fromString("33333333-3333-3333-3333-333333333333");
        when(documentAccess.readable(List.of(ID, other))).thenReturn(List.of(ID));

        mvc.perform(
                        post("/documents/readable")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"documentIds\":[\"" + ID + "\",\"" + other + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentIds.length()").value(1))
                .andExpect(jsonPath("$.documentIds[0]").value(ID.toString()));
    }

    @Test
    void theCallersUsageIsReturned() throws Exception {
        when(usageService.usage()).thenReturn(new DocumentUsageResponse(2, 2_048));

        mvc.perform(get("/documents/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentCount").value(2))
                .andExpect(jsonPath("$.storageBytes").value(2048));
    }

    @Test
    void theReadableCheckNeedsAList() throws Exception {
        mvc.perform(
                        post("/documents/readable")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
