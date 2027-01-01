package com.suraj.groundly.documentprocessing.entity;

import com.suraj.groundly.documentprocessing.enums.DocumentProcessingStatus;
import com.suraj.groundly.documentprocessing.enums.DocumentSourceType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@Entity
@Table(name = "documents")
public class Document extends BaseEntity {

    @Column(nullable = false)
    private String fileName;

    /** Who uploaded the document; empty for documents stored before owners were kept. */
    @Column(name = "owner_id")
    private String ownerId;

    @Column(nullable = false)
    private String contentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentSourceType source = DocumentSourceType.S3;

    @Column(nullable = false)
    private String sourceBucket;

    @Column(nullable = false)
    private String sourceKey;

    @Column(name = "size_bytes")
    private Long sizeBytes;

    @Column(nullable = false)
    private String checksum;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentProcessingStatus processingStatus = DocumentProcessingStatus.RECEIVED;

    private String language;

    private Integer pageCount;

    private Integer chunkCount;

    @Column(length = 2048)
    private String failureReason;

    /*
     * The version columns are only changed by the version queries in DocumentRepository, never by
     * saving the entity, so processing that runs at the same time cannot overwrite them.
     */

    /** Shared by every version of one document: the first version's id. Empty if never replaced. */
    @Column(name = "version_group_id", updatable = false)
    private UUID versionGroupId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber = 1;

    /** When a newer version became ready and replaced this one in search. */
    @Column(name = "superseded_at", updatable = false)
    private Instant supersededAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> metadata = new HashMap<>();

    @OneToMany(mappedBy = "document", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DocumentChunk> chunks = new ArrayList<>();
}
