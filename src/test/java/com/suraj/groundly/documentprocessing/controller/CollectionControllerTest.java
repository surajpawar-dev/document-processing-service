package com.suraj.groundly.documentprocessing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.groundly.documentprocessing.config.SecurityConfig;
import com.suraj.groundly.documentprocessing.dto.CollectionRequest;
import com.suraj.groundly.documentprocessing.dto.CollectionResponse;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.exception.CollectionNameTakenException;
import com.suraj.groundly.documentprocessing.exception.CollectionNotFoundException;
import com.suraj.groundly.documentprocessing.exception.CollectionReadOnlyException;
import com.suraj.groundly.documentprocessing.platform.config.PlatformWebConfig;
import com.suraj.groundly.documentprocessing.platform.security.ProblemSecurityHandlers;
import com.suraj.groundly.documentprocessing.properties.JwtSecurityProperties;
import com.suraj.groundly.documentprocessing.service.collection.CollectionService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CollectionController.class)
@Import({SecurityConfig.class, ProblemSecurityHandlers.class, PlatformWebConfig.class})
@EnableConfigurationProperties(JwtSecurityProperties.class)
class CollectionControllerTest {

    private static final UUID ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String BODY =
            "{\"name\":\"Policies\",\"documentIds\":[\"11111111-1111-1111-1111-111111111111\"]}";

    @Autowired private MockMvc mvc;

    @MockitoBean private CollectionService service;

    @MockitoBean private JpaMetamodelMappingContext jpaMappingContext;

    private static CollectionResponse collection() {
        return new CollectionResponse(
                ID,
                "Policies",
                null,
                List.of(),
                Instant.EPOCH,
                Instant.EPOCH,
                false,
                "asha@example.com",
                List.of("ravi@example.com"));
    }

    @Test
    void collectionsAreListedByName() throws Exception {
        when(service.list(any()))
                .thenReturn(new PagedResponse<>(List.of(collection()), 0, 20, 1, 1, true, true));

        mvc.perform(get("/collections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Policies"));
        verify(service).list(PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "name")));
    }

    @Test
    void aCreatedCollectionHasItsLocation() throws Exception {
        when(service.create(any(CollectionRequest.class))).thenReturn(collection());

        mvc.perform(post("/collections").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/collections/" + ID));
    }

    @Test
    void aCollectionWithoutANameIsRefused() throws Exception {
        mvc.perform(
                        post("/collections")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aTakenNameIsAConflict() throws Exception {
        when(service.update(eq(ID), any())).thenThrow(new CollectionNameTakenException("Policies"));

        mvc.perform(
                        put("/collections/{id}", ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COLLECTION_NAME_TAKEN"));
    }

    @Test
    void anUnknownCollectionIsNotFound() throws Exception {
        when(service.get(ID)).thenThrow(new CollectionNotFoundException(ID));

        mvc.perform(get("/collections/{id}", ID)).andExpect(status().isNotFound());
    }

    @Test
    void collectionsSharedWithTheCallerAreListedByName() throws Exception {
        when(service.listShared(any()))
                .thenReturn(new PagedResponse<>(List.of(collection()), 0, 20, 1, 1, true, true));

        mvc.perform(get("/collections/shared"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].ownerEmail").value("asha@example.com"));
        verify(service).listShared(PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "name")));
    }

    @Test
    void aCollectionIsSharedByEmail() throws Exception {
        when(service.share(ID, "ravi@example.com")).thenReturn(collection());

        mvc.perform(
                        post("/collections/{id}/shares", ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"ravi@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sharedWith[0]").value("ravi@example.com"));
    }

    @Test
    void sharingNeedsAnEmail() throws Exception {
        mvc.perform(
                        post("/collections/{id}/shares", ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"not an email\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sharingCanBeStopped() throws Exception {
        mvc.perform(delete("/collections/{id}/shares", ID).param("email", "ravi@example.com"))
                .andExpect(status().isNoContent());
        verify(service).unshare(ID, "ravi@example.com");
    }

    @Test
    void aTeammateCannotChangeACollectionSharedWithThem() throws Exception {
        when(service.update(eq(ID), any())).thenThrow(new CollectionReadOnlyException(ID));

        mvc.perform(
                        put("/collections/{id}", ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COLLECTION_READ_ONLY"));
    }

    @Test
    void aDeletedCollectionHasNoContent() throws Exception {
        mvc.perform(delete("/collections/{id}", ID)).andExpect(status().isNoContent());
        verify(service).delete(ID);
    }
}
