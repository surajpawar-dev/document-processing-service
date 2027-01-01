package com.suraj.groundly.documentprocessing.controller;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.AddVersionRequest;
import com.suraj.groundly.documentprocessing.dto.ChunkResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentStatusResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentUsageResponse;
import com.suraj.groundly.documentprocessing.dto.DocumentVersionResponse;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.dto.ProcessDocumentRequest;
import com.suraj.groundly.documentprocessing.dto.ReadableDocumentsRequest;
import com.suraj.groundly.documentprocessing.dto.ReadableDocumentsResponse;
import com.suraj.groundly.documentprocessing.service.DocumentProcessingService;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.deletion.DocumentDeletionService;
import com.suraj.groundly.documentprocessing.service.file.DocumentFile;
import com.suraj.groundly.documentprocessing.service.file.DocumentFileService;
import com.suraj.groundly.documentprocessing.service.usage.DocumentUsageService;
import com.suraj.groundly.documentprocessing.service.version.DocumentVersionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping(ApplicationConstants.DOCUMENTS)
public class DocumentController {

    private static final String CONTENT_SECURITY_POLICY = "Content-Security-Policy";
    private static final String SANDBOXED = "sandbox";
    private static final String CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final String NO_SNIFF = "nosniff";

    private final DocumentProcessingService documentProcessingService;
    private final DocumentDeletionService documentDeletionService;
    private final DocumentFileService documentFileService;
    private final DocumentAccess documentAccess;
    private final DocumentUsageService documentUsageService;
    private final DocumentVersionService documentVersionService;

    @PostMapping(ApplicationConstants.PROCESS)
    public ResponseEntity<DocumentResponse> process(
            @Valid @RequestBody ProcessDocumentRequest request) {
        var response = documentProcessingService.process(request);
        return accepted(response);
    }

    @GetMapping
    public PagedResponse<DocumentResponse> listDocuments(
            @RequestParam(defaultValue = "0") @PositiveOrZero int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ApplicationConstants.MAX_LIST_PAGE_SIZE) int size) {
        return documentProcessingService.listDocuments(
                PageRequest.of(
                        page,
                        size,
                        Sort.by(Sort.Direction.DESC, ApplicationConstants.CREATED_AT_FIELD)));
    }

    @DeleteMapping(ApplicationConstants.DOCUMENT_BY_ID)
    public ResponseEntity<Void> deleteDocument(@PathVariable UUID id) {
        documentDeletionService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping(ApplicationConstants.DOCUMENT_BY_ID)
    public DocumentResponse getDocument(@PathVariable UUID id) {
        return documentProcessingService.getDocument(id);
    }

    @GetMapping(ApplicationConstants.DOCUMENT_STATUS)
    public DocumentStatusResponse getStatus(@PathVariable UUID id) {
        return documentProcessingService.getStatus(id);
    }

    @GetMapping(ApplicationConstants.DOCUMENT_CHUNKS)
    public PagedResponse<ChunkResponse> getChunks(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") @PositiveOrZero int page,
            @RequestParam(defaultValue = "50")
                    @Min(1) @Max(ApplicationConstants.MAX_CHUNK_PAGE_SIZE) int size,
            @RequestParam(required = false) @Min(1) Integer pageNumber) {
        Pageable pageable = chunkPageRequest(page, size);
        return pageNumber == null
                ? documentProcessingService.getChunks(id, pageable)
                : documentProcessingService.getPageChunks(id, pageNumber, pageable);
    }

    @GetMapping(ApplicationConstants.DOCUMENT_FILE)
    public ResponseEntity<InputStreamResource> getFile(@PathVariable UUID id) {
        DocumentFile file = documentFileService.open(id);
        return ResponseEntity.ok()
                .contentType(file.mediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(file).toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header(CONTENT_SECURITY_POLICY, SANDBOXED)
                .header(CONTENT_TYPE_OPTIONS, NO_SNIFF)
                .body(new InputStreamResource(file.content()));
    }

    /**
     * Which of these documents the caller may read: their own and those shared with them through a
     * collection. The search checks this before searching documents it was asked to limit to.
     */
    @PostMapping(ApplicationConstants.READABLE_DOCUMENTS)
    public ReadableDocumentsResponse readable(
            @Valid @RequestBody ReadableDocumentsRequest request) {
        return new ReadableDocumentsResponse(documentAccess.readable(request.documentIds()));
    }

    /** How many documents the caller keeps and how much storage their files take. */
    @GetMapping(ApplicationConstants.DOCUMENT_USAGE)
    public DocumentUsageResponse usage() {
        return documentUsageService.usage();
    }

    /** Every version of a document, newest first. */
    @GetMapping(ApplicationConstants.DOCUMENT_VERSIONS)
    public List<DocumentVersionResponse> versions(@PathVariable UUID id) {
        return documentVersionService.versions(id);
    }

    /** Makes an uploaded document the newest version of this one. */
    @PostMapping(ApplicationConstants.DOCUMENT_VERSIONS)
    public List<DocumentVersionResponse> addVersion(
            @PathVariable UUID id, @Valid @RequestBody AddVersionRequest request) {
        return documentVersionService.addVersion(id, request.documentId());
    }

    @PostMapping(ApplicationConstants.DOCUMENT_REPROCESS)
    public ResponseEntity<DocumentResponse> reprocess(@PathVariable UUID id) {
        var response = documentProcessingService.reprocess(id);
        return accepted(response);
    }

    /** Plain names are sent as they are; others are encoded so any browser reads them. */
    private static ContentDisposition contentDisposition(DocumentFile file) {
        var builder = ContentDisposition.builder(file.disposition());
        String name = file.fileName();
        if (name == null || name.isBlank()) {
            return builder.build();
        }
        return StandardCharsets.US_ASCII.newEncoder().canEncode(name)
                ? builder.filename(name).build()
                : builder.filename(name, StandardCharsets.UTF_8).build();
    }

    private ResponseEntity<DocumentResponse> accepted(DocumentResponse response) {
        var location =
                ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path(ApplicationConstants.DOCUMENTS)
                        .path(ApplicationConstants.DOCUMENT_BY_ID)
                        .buildAndExpand(response.id())
                        .toUri();
        return ResponseEntity.status(HttpStatus.ACCEPTED).location(location).body(response);
    }

    private Pageable chunkPageRequest(int page, int size) {
        return PageRequest.of(
                page, size, Sort.by(Sort.Direction.ASC, ApplicationConstants.CHUNK_ORDER_FIELD));
    }
}
