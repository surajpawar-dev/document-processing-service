-- Who uploaded each document, so people only see their own. Older rows stay empty.
ALTER TABLE documents ADD COLUMN owner_id VARCHAR(255);
CREATE INDEX idx_documents_owner_id ON documents (owner_id);
