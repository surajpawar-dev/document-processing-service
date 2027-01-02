-- The same file uploaded twice, which V2 allows.
INSERT INTO documents (id, created_at, updated_at, version, file_name, content_type, source,
                       source_bucket, source_key, checksum, processing_status)
VALUES ('20000000-0000-0000-0000-000000000003', now(), now(), 0, 'handbook copy.pdf',
        'application/pdf', 'S3', 'groundly-documents', 'uploads/handbook-copy.pdf', repeat('a', 64),
        'PENDING');
