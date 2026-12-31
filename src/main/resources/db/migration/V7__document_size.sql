-- Size of the stored file, so each person's storage can be totalled for their usage limit.
-- Documents saved before this have no size and do not count toward storage.
ALTER TABLE documents ADD COLUMN size_bytes BIGINT;
