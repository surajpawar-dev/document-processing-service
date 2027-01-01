package com.suraj.groundly.documentprocessing.controller;

import com.suraj.groundly.documentprocessing.constants.ApplicationConstants;
import com.suraj.groundly.documentprocessing.service.change.VersionChangeService;
import com.suraj.groundly.documentprocessing.service.change.VersionChanges;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Says what differs between a version of a document and the one before it. */
@RestController
@RequestMapping(ApplicationConstants.DOCUMENTS)
@RequiredArgsConstructor
public class VersionChangeController {

    private final VersionChangeService versionChangeService;

    @GetMapping(ApplicationConstants.DOCUMENT_CHANGES)
    public VersionChanges changes(@PathVariable UUID id) {
        return versionChangeService.changes(id);
    }
}
