package com.suraj.groundly.documentprocessing.service.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.suraj.groundly.documentprocessing.dto.DocumentUsageResponse;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class DocumentUsageServiceTest {

    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentUsageService service = new DocumentUsageService(new Caller(), documents);

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aPersonSeesTheirOwnDocumentsAndStorage() {
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .subject("user-1")
                        .claim(Caller.ROLES_CLAIM, List.of("USER"))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        when(documents.countByOwnerId("user-1")).thenReturn(3L);
        when(documents.storageBytes("user-1")).thenReturn(4_096L);

        assertThat(service.usage()).isEqualTo(new DocumentUsageResponse(3, 4_096));
    }

    @Test
    void withoutLoginEverythingCountsAsOnePersons() {
        when(documents.count()).thenReturn(7L);
        when(documents.storageBytes()).thenReturn(10_000L);

        assertThat(service.usage()).isEqualTo(new DocumentUsageResponse(7, 10_000));
    }
}
