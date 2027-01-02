package com.suraj.groundly.documentprocessing.constants;

public final class ApplicationConstants {

    public static final String DOCUMENTS = "/documents";

    /** The signed-in person's own data, for account download and delete. */
    public static final String MY_DATA = "/me/data";

    public static final String PROCESS = "/process";
    public static final String DOCUMENT_BY_ID = "/{id}";
    public static final String DOCUMENT_STATUS = "/{id}/status";
    public static final String DOCUMENT_EVENTS = "/events";
    public static final String DOCUMENT_CHUNKS = "/{id}/chunks";
    public static final String DOCUMENT_REPROCESS = "/{id}/reprocess";
    public static final String DOCUMENT_FILE = "/{id}/file";
    public static final String DOCUMENT_VERSIONS = "/{id}/versions";

    public static final String STATUS_RECEIVED = "Document processing request received";
    public static final String STATUS_READING = "Reading source document";
    public static final String STATUS_CLEANING = "Cleaning extracted text";
    public static final String STATUS_CHUNKING = "Chunking cleaned text";
    public static final String STATUS_STORING = "Storing chunks";
    public static final String STATUS_READY = "Document is ready for downstream consumption";
    public static final String STATUS_INDEXED = "Document embeddings are indexed and searchable";
    public static final String STATUS_FAILED = "Document processing failed";
    public static final String STATUS_EMBEDDING_FAILED = "Embedding failed";

    public static final int DEFAULT_CHUNK_PAGE_SIZE = 50;
    public static final int MAX_CHUNK_PAGE_SIZE = 200;
    public static final String CHUNK_ORDER_FIELD = "chunkOrder";

    public static final String COLLECTIONS = "/collections";
    public static final String COLLECTION_BY_ID = "/{id}";
    public static final String COLLECTIONS_SHARED = "/shared";
    public static final String COLLECTION_SHARES = "/{id}/shares";
    public static final String READABLE_DOCUMENTS = "/readable";
    public static final String DOCUMENT_CONFLICTS = "/conflicts";
    public static final String DOCUMENT_CHANGES = "/{id}/changes";
    public static final String DOCUMENT_USAGE = "/usage";
    public static final int MAX_COLLECTION_MEMBERS = 50;
    public static final int DEFAULT_LIST_PAGE_SIZE = 20;
    public static final int MAX_LIST_PAGE_SIZE = 100;
    public static final String CREATED_AT_FIELD = "createdAt";
    public static final String NAME_FIELD = "name";

    /** Owner of collections made while login is off, when no one is signed in. */
    public static final String LOCAL_OWNER = "local";

    public static final String METADATA_PAGE_COUNT = "pageCount";
    public static final String METADATA_FORMAT = "format";
    public static final String METADATA_OCR_PAGES = "ocrPages";
    public static final String METADATA_TITLE = "title";

    public static final String UNSUPPORTED_DOCUMENT_TYPE =
            "Only PDF, Word (.docx), plain text, Markdown and HTML documents are supported";
    public static final String UNKNOWN_CONTENT_TYPE = "application/octet-stream";

    public static final String ACTUATOR_HEALTH = "/actuator/health/**";
    public static final String ACTUATOR_INFO = "/actuator/info";
    public static final String ACTUATOR_PROMETHEUS = "/actuator/prometheus";
    public static final String OPENAPI = "/v3/api-docs/**";
    public static final String SWAGGER_UI = "/swagger-ui/**";
    public static final String SWAGGER_HTML = "/swagger-ui.html";
    public static final String ERROR = "/error";
    public static final String ACTUATOR_HEALTH_ROOT = "/actuator/health";

    private ApplicationConstants() {}
}
