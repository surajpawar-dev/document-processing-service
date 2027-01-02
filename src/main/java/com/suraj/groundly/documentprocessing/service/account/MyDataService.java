package com.suraj.groundly.documentprocessing.service.account;

import com.suraj.groundly.documentprocessing.dto.MyDataDeletion;
import com.suraj.groundly.documentprocessing.dto.MyDataExport;
import com.suraj.groundly.documentprocessing.exception.SignInRequiredException;
import com.suraj.groundly.documentprocessing.platform.security.Caller;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import com.suraj.groundly.documentprocessing.service.deletion.DocumentDeletionService;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Download my data" and "delete my data" for the signed-in person, used when they download or
 * delete their account. Only their own sign-in counts; an admin or another service cannot use it on
 * someone else.
 */
@Service
@RequiredArgsConstructor
public class MyDataService {

    private static final Logger log = LoggerFactory.getLogger(MyDataService.class);

    private final DocumentRepository documents;
    private final CollectionRepository collections;
    private final DocumentDeletionService deletion;
    private final Caller caller;
    private final Clock clock;

    @Transactional(readOnly = true)
    public MyDataExport export() {
        String owner = person();
        return new MyDataExport(
                clock.instant(),
                documents.findAllByOwnerIdOrderByCreatedAtAsc(owner).stream()
                        .map(MyDataExport.DocumentEntry::from)
                        .toList(),
                collections.findAllByOwnerId(owner).stream()
                        .map(MyDataExport.CollectionEntry::from)
                        .toList());
    }

    /**
     * Deletes the person's collections, takes them off collections others shared with them, and
     * deletes their documents. Safe to call again; documents still being processed are left and
     * counted, so the caller can try again once they finish.
     */
    @Transactional
    public MyDataDeletion delete() {
        String owner = person();
        collections.deleteAll(collections.findAllByOwnerId(owner));
        caller.email().ifPresent(collections::removeMemberEverywhere);
        int busy = deletion.deleteAllOwnedBy(owner);
        log.info("Deleted the data of owner={} stillProcessing={}", owner, busy);
        return new MyDataDeletion(busy, busy == 0);
    }

    private String person() {
        return caller.personId().orElseThrow(SignInRequiredException::new);
    }
}
