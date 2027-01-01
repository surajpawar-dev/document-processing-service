package com.suraj.groundly.documentprocessing.controller;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictReport;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictRequest;
import com.suraj.groundly.documentprocessing.service.conflict.ConflictService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Finds places where two of the caller's documents say different things. */
@RestController
@RequestMapping(ApplicationConstants.DOCUMENTS)
@RequiredArgsConstructor
public class ConflictController {

    private final ConflictService conflictService;

    /** Compares the named documents, or the caller's newest ones when none are named. */
    @PostMapping(ApplicationConstants.DOCUMENT_CONFLICTS)
    public ConflictReport conflicts(@Valid @RequestBody(required = false) ConflictRequest request) {
        return conflictService.find(request == null ? new ConflictRequest(null) : request);
    }
}
