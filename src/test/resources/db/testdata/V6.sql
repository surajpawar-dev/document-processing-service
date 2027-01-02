UPDATE document_collections SET owner_email = 'asha@example.com'
WHERE id = '20000000-0000-0000-0005-000000000001';

INSERT INTO collection_shares (collection_id, member_email)
VALUES ('20000000-0000-0000-0005-000000000001', 'ravi@example.com');
