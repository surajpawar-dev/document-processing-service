package com.suraj.groundly.documentprocessing.entity;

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

/**
 * A named group of one person's documents, used to limit a question to those documents. It can be
 * shared read-only with teammates, named by their sign-in email.
 */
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

    /** The owner's sign-in email, shown to teammates as who shared it. */
    @Column(name = "owner_email")
    private String ownerEmail;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "collection_documents",
            joinColumns = @JoinColumn(name = "collection_id"))
    @Column(name = "document_id", nullable = false)
    private Set<UUID> documentIds = new LinkedHashSet<>();

    /** Sign-in emails, in lower case, of the teammates it is shared with. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "collection_shares", joinColumns = @JoinColumn(name = "collection_id"))
    @Column(name = "member_email", nullable = false)
    private Set<String> sharedWith = new LinkedHashSet<>();
}
