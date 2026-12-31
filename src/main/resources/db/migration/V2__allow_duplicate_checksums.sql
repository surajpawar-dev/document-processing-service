-- The same file can be uploaded more than once (for example by different users), so the
-- checksum is no longer unique. The non-unique index from V1 keeps lookups by checksum fast.
ALTER TABLE documents DROP CONSTRAINT IF EXISTS documents_checksum_key;
