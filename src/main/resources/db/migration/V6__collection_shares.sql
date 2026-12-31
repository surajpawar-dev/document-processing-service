-- A collection can be shared read-only with teammates by their sign-in email. They can search it
-- and open its documents' passages and files, but cannot change it. Deleting the collection
-- removes its shares. owner_email is shown to teammates as who shared it.
ALTER TABLE document_collections ADD COLUMN owner_email VARCHAR(320);

CREATE TABLE collection_shares (
    collection_id UUID NOT NULL REFERENCES document_collections (id) ON DELETE CASCADE,
    member_email VARCHAR(320) NOT NULL,
    PRIMARY KEY (collection_id, member_email)
);

CREATE INDEX idx_collection_shares_member ON collection_shares (member_email);
