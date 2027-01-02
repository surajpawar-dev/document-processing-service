INSERT INTO outbox_events (id, aggregate_id, event_type, destination, message_group,
                           deduplication_id, payload, status, attempts, next_attempt_at,
                           last_error, created_at, sent_at)
VALUES ('20000000-0000-0000-0003-000000000001', '20000000-0000-0000-0000-000000000001',
        'DOCUMENT_READY', 'document-ready', 'doc-1', 'doc-1-ready', '{"documentId":"doc-1"}', 'SENT',
        1, now(), NULL, now(), now()),
       ('20000000-0000-0000-0003-000000000002', '20000000-0000-0000-0000-000000000002',
        'DOCUMENT_READY', 'document-ready', 'doc-2', 'doc-2-ready', '{"documentId":"doc-2"}',
        'PENDING', 3, now(), 'Queue unavailable', now(), NULL);
