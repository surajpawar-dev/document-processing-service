package com.suraj.groundly.documentprocessing.controller;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.dto.CollectionRequest;
import com.suraj.groundly.documentprocessing.dto.CollectionResponse;
import com.suraj.groundly.documentprocessing.dto.CollectionShareRequest;
import com.suraj.groundly.documentprocessing.dto.PagedResponse;
import com.suraj.groundly.documentprocessing.service.collection.CollectionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping(ApplicationConstants.COLLECTIONS)
public class CollectionController {

    private final CollectionService collectionService;

    @GetMapping
    public PagedResponse<CollectionResponse> list(
            @RequestParam(defaultValue = "0") @PositiveOrZero int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ApplicationConstants.MAX_LIST_PAGE_SIZE) int size) {
        return collectionService.list(
                PageRequest.of(
                        page, size, Sort.by(Sort.Direction.ASC, ApplicationConstants.NAME_FIELD)));
    }

    /** Collections teammates shared with the caller, to read only. */
    @GetMapping(ApplicationConstants.COLLECTIONS_SHARED)
    public PagedResponse<CollectionResponse> listShared(
            @RequestParam(defaultValue = "0") @PositiveOrZero int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ApplicationConstants.MAX_LIST_PAGE_SIZE) int size) {
        return collectionService.listShared(
                PageRequest.of(
                        page, size, Sort.by(Sort.Direction.ASC, ApplicationConstants.NAME_FIELD)));
    }

    @GetMapping(ApplicationConstants.COLLECTION_BY_ID)
    public CollectionResponse get(@PathVariable UUID id) {
        return collectionService.get(id);
    }

    @PostMapping
    public ResponseEntity<CollectionResponse> create(
            @Valid @RequestBody CollectionRequest request) {
        CollectionResponse created = collectionService.create(request);
        var location =
                ServletUriComponentsBuilder.fromCurrentRequest()
                        .path(ApplicationConstants.COLLECTION_BY_ID)
                        .buildAndExpand(created.id())
                        .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping(ApplicationConstants.COLLECTION_BY_ID)
    public CollectionResponse update(
            @PathVariable UUID id, @Valid @RequestBody CollectionRequest request) {
        return collectionService.update(id, request);
    }

    @DeleteMapping(ApplicationConstants.COLLECTION_BY_ID)
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        collectionService.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** Shares a collection read-only with a teammate, by their sign-in email. */
    @PostMapping(ApplicationConstants.COLLECTION_SHARES)
    public CollectionResponse share(
            @PathVariable UUID id, @Valid @RequestBody CollectionShareRequest request) {
        return collectionService.share(id, request.email());
    }

    /** Stops sharing with a teammate, or lets a teammate leave a collection shared with them. */
    @DeleteMapping(ApplicationConstants.COLLECTION_SHARES)
    public ResponseEntity<Void> unshare(
            @PathVariable UUID id, @RequestParam @NotBlank @Email String email) {
        collectionService.unshare(id, email);
        return ResponseEntity.noContent().build();
    }
}
