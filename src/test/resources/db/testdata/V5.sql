INSERT INTO document_collections (id, created_at, updated_at, version, owner_id, name, description)
VALUES ('20000000-0000-0000-0005-000000000001', now(), now(), 0, 'asha@example.com', 'HR policies',
        'Everything about leave and pay');

INSERT INTO collection_documents (collection_id, document_id)
VALUES ('20000000-0000-0000-0005-000000000001', '20000000-0000-0000-0000-000000000001');
