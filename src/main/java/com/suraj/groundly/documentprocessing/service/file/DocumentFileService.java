package com.suraj.groundly.documentprocessing.service.file;

import com.suraj.groundly.documentprocessing.client.s3.S3DocumentClient;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

/**
 * Opens the original file of a document, so a cited page can be shown. Only someone who may see the
 * document gets it, and someone else's document is reported as not found.
 */
@Service
@RequiredArgsConstructor
public class DocumentFileService {

    static final String INLINE = "inline";
    static final String ATTACHMENT = "attachment";

    /**
     * Types a browser shows without running anything in them. Other types, such as HTML, are sent
     * as a download so an uploaded page can never run scripts on this site.
     */
    private static final Set<MediaType> SHOWN_INLINE =
            Set.of(MediaType.APPLICATION_PDF, MediaType.TEXT_PLAIN);

    private final DocumentStorageService storageService;
    private final S3DocumentClient s3DocumentClient;
    private final DocumentAccess documentAccess;

    public DocumentFile open(UUID documentId) {
        Document document = storageService.getDocument(documentId);
        if (!documentAccess.canRead(document)) {
            throw new DocumentNotFoundException(documentId);
        }
        MediaType mediaType = mediaTypeOf(document);
        String disposition = SHOWN_INLINE.contains(mediaType) ? INLINE : ATTACHMENT;
        return new DocumentFile(
                document.getFileName(),
                mediaType,
                disposition,
                s3DocumentClient.readObject(document.getSourceBucket(), document.getSourceKey()));
    }

    /** The stored type, or one worked out from the file name when none was stored. */
    static MediaType mediaTypeOf(Document document) {
        String stored = document.getContentType();
        if (stored != null && !stored.isBlank()) {
            try {
                MediaType type = MediaType.parseMediaType(stored);
                return new MediaType(type.getType(), type.getSubtype());
            } catch (IllegalArgumentException ex) {
                return MediaType.APPLICATION_OCTET_STREAM;
            }
        }
        String name = document.getFileName() == null ? "" : document.getFileName();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) {
            return MediaType.APPLICATION_PDF;
        }
        if (lower.endsWith(".txt")) {
            return MediaType.TEXT_PLAIN;
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
