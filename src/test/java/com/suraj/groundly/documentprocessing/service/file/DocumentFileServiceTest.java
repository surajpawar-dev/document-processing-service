package com.suraj.groundly.documentprocessing.service.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.client.s3.S3DocumentClient;
import com.suraj.groundly.documentprocessing.entity.Document;
import com.suraj.groundly.documentprocessing.exception.DocumentNotFoundException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.access.DocumentAccess;
import com.suraj.groundly.documentprocessing.service.storage.DocumentStorageService;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DocumentFileServiceTest {

    private static final String OWNER = "user-1";
    private static final UUID ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private final DocumentStorageService storageService = mock(DocumentStorageService.class);
    private final S3DocumentClient s3 = mock(S3DocumentClient.class);
    private final DocumentFileService service =
            new DocumentFileService(
                    storageService,
                    s3,
                    new DocumentAccess(
                            new Caller(),
                            mock(CollectionRepository.class),
                            mock(DocumentRepository.class)));

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theOwnerGetsTheirPdfToShowInThePage() {
        signIn(OWNER);
        InputStream bytes = new ByteArrayInputStream(new byte[] {1});
        when(storageService.getDocument(ID)).thenReturn(document("report.pdf", "application/pdf"));
        when(s3.readObject("bucket", "key")).thenReturn(bytes);

        DocumentFile file = service.open(ID);

        assertThat(file.fileName()).isEqualTo("report.pdf");
        assertThat(file.mediaType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(file.disposition()).isEqualTo(DocumentFileService.INLINE);
        assertThat(file.content()).isSameAs(bytes);
    }

    @Test
    void anUploadedPageIsOnlyEverDownloaded() {
        signIn(OWNER);
        when(storageService.getDocument(ID)).thenReturn(document("page.html", "text/html"));

        assertThat(service.open(ID).disposition()).isEqualTo(DocumentFileService.ATTACHMENT);
    }

    @Test
    void someoneElsesFileIsNotFoundAndNeverRead() {
        signIn("user-2");
        when(storageService.getDocument(ID)).thenReturn(document("report.pdf", "application/pdf"));

        assertThatThrownBy(() -> service.open(ID)).isInstanceOf(DocumentNotFoundException.class);
        verify(s3, never()).readObject(any(), any());
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "a.pdf, null, application/pdf",
                "notes.TXT, null, text/plain",
                "b.docx, null, application/octet-stream",
                "null, null, application/octet-stream",
                "c.txt, text/plain;charset=UTF-8, text/plain",
                "d.bin, not a type, application/octet-stream",
                "e.md, '  ', application/octet-stream"
            },
            nullValues = "null")
    void theTypeComesFromTheStoredValueOrTheName(String name, String stored, String expected) {
        assertThat(DocumentFileService.mediaTypeOf(document(name, stored)))
                .isEqualTo(MediaType.parseMediaType(expected));
    }

    private static Document document(String name, String contentType) {
        Document document = new Document();
        document.setId(ID);
        document.setFileName(name);
        document.setContentType(contentType);
        document.setSourceBucket("bucket");
        document.setSourceKey("key");
        document.setOwnerId(OWNER);
        return document;
    }

    private static void signIn(String subject) {
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .subject(subject)
                        .claim(Caller.ROLES_CLAIM, List.of("USER"))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
