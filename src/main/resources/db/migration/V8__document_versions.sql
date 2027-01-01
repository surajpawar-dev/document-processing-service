-- A document can be replaced by a newer upload of the same file. Every version of one document
-- shares a group id (the first version's id) and has its own number. Once a newer version is ready,
-- the older ones are marked superseded: their rows and files stay for history, but they leave the
-- search index and the document list. Documents saved before this are version 1 of no group.
ALTER TABLE documents ADD COLUMN version_group_id UUID;
ALTER TABLE documents ADD COLUMN version_number INTEGER NOT NULL DEFAULT 1;
ALTER TABLE documents ADD COLUMN superseded_at TIMESTAMPTZ;
CREATE INDEX idx_documents_version_group ON documents (version_group_id, version_number DESC);
