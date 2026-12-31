package com.suraj.rag.documentprocessing.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A named group of one person's documents, used to limit a question to those documents. */
@Getter
@Setter
@Entity
@Table(name = "document_collections")
public class DocumentCollection extends BaseEntity {

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Column(nullable = false)
    private String name;

    private String description;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "collection_documents",
            joinColumns = @JoinColumn(name = "collection_id"))
    @Column(name = "document_id", nullable = false)
    private Set<UUID> documentIds = new LinkedHashSet<>();
}
