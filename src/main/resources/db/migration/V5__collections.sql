-- Named groups of one person's documents. Deleting a document or a collection removes its links.
CREATE TABLE document_collections (
    id UUID PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT,
    owner_id VARCHAR(255) NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(1000)
);

CREATE UNIQUE INDEX uq_document_collections_owner_name
    ON document_collections (owner_id, LOWER(name));

CREATE TABLE collection_documents (
    collection_id UUID NOT NULL REFERENCES document_collections (id) ON DELETE CASCADE,
    document_id UUID NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    PRIMARY KEY (collection_id, document_id)
);

CREATE INDEX idx_collection_documents_document ON collection_documents (document_id);
