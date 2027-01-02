-- Rows as they stood after V1, so later migrations are tested over real data.
INSERT INTO documents (id, created_at, updated_at, version, file_name, content_type, source,
                       source_bucket, source_key, checksum, processing_status, language,
                       page_count, chunk_count, failure_reason, metadata)
VALUES ('20000000-0000-0000-0000-000000000001', now(), now(), 0, 'handbook.pdf', 'application/pdf',
        'S3', 'groundly-documents', 'uploads/handbook.pdf', repeat('a', 64), 'COMPLETED', 'en', 12,
        2, NULL, '{"title":"Employee handbook"}'),
       ('20000000-0000-0000-0000-000000000002', now(), now(), 0, 'broken.pdf', 'application/pdf',
        'S3', 'groundly-documents', 'uploads/broken.pdf', repeat('b', 64), 'FAILED', NULL, NULL,
        NULL, 'The file could not be read', NULL);

INSERT INTO document_chunks (id, created_at, updated_at, version, document_id, chunk_order,
                             content, checksum, page_number, section, title, language, source,
                             parent_chunk_id, metadata)
VALUES ('20000000-0000-0000-0001-000000000001', now(), now(), 0,
        '20000000-0000-0000-0000-000000000001', 0, 'You get 24 days of leave a year.',
        repeat('c', 64), 4, 'Leave', 'Employee handbook', 'en', 'handbook.pdf', NULL, NULL),
       ('20000000-0000-0000-0001-000000000002', now(), now(), 0,
        '20000000-0000-0000-0000-000000000001', 1, 'Unused days carry over for one year.',
        repeat('d', 64), 4, 'Leave', 'Employee handbook', 'en', 'handbook.pdf',
        '20000000-0000-0000-0001-000000000001', '{"charStart":34}');

INSERT INTO document_processing_history (id, created_at, updated_at, version, document_id, status,
                                         message, metadata)
VALUES ('20000000-0000-0000-0002-000000000001', now(), now(), 0,
        '20000000-0000-0000-0000-000000000001', 'COMPLETED', 'Split into 2 chunks', NULL);
