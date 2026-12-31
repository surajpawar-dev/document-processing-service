package com.suraj.rag.documentprocessing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.rag.documentprocessing.config.SecurityConfig;
import com.suraj.rag.documentprocessing.dto.DocumentResponse;
import com.suraj.rag.documentprocessing.dto.DocumentStatusResponse;
import com.suraj.rag.documentprocessing.dto.PagedResponse;
import com.suraj.rag.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.rag.documentprocessing.enums.DocumentSourceType;
import com.suraj.rag.documentprocessing.exception.DocumentBusyException;
import com.suraj.rag.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.rag.documentprocessing.exception.DocumentReadException;
import com.suraj.rag.documentprocessing.platform.config.PlatformWebConfig;
import com.suraj.rag.documentprocessing.platform.security.ProblemSecurityHandlers;
import com.suraj.rag.documentprocessing.properties.JwtSecurityProperties;
import com.suraj.rag.documentprocessing.service.DocumentProcessingService;
import com.suraj.rag.documentprocessing.service.deletion.DocumentDeletionService;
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
                "user-1");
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
}
