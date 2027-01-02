package com.suraj.groundly.documentprocessing.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.documentprocessing.repository.CollectionRepository;
import com.suraj.groundly.documentprocessing.repository.DocumentRepository;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

/**
 * Runs document processing against real Postgres, S3 and SQS: an uploaded PDF is read, cleaned,
 * chunked, stored and announced as ready, and an embedding-created event marks it indexed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DocumentProcessingPipelineIT {

    private static final String BUCKET = "documents";
    private static final String UPLOADED_QUEUE = "document-uploaded";
    private static final String READY_QUEUE = "document-ready";
    private static final String EMBEDDED_QUEUE = "embedding-created";
    private static final String DELETED_QUEUE = "document-deleted";
    private static final Map<String, String> CHECKSUMS = new ConcurrentHashMap<>();

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("document_processing")
                    .withUsername("document_processing")
                    .withPassword("document_processing");

    static final LocalStackContainer LOCALSTACK =
            new LocalStackContainer(DockerImageName.parse("localstack/localstack:3"))
                    .withServices(LocalStackContainer.Service.S3, LocalStackContainer.Service.SQS);

    static {
        POSTGRES.start();
        LOCALSTACK.start();
        System.setProperty("aws.accessKeyId", LOCALSTACK.getAccessKey());
        System.setProperty("aws.secretAccessKey", LOCALSTACK.getSecretKey());
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.aws.region", LOCALSTACK::getRegion);
        registry.add("app.aws.s3.bucket", () -> BUCKET);
        registry.add("app.aws.s3.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("app.aws.s3.path-style-access-enabled", () -> "true");
        registry.add("app.aws.sqs.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("app.aws.sqs.listener-enabled", () -> "true");
        registry.add("app.aws.sqs.wait-time-seconds", () -> "1");
        registry.add("app.aws.sqs.document-uploaded-queue-url", () -> queueUrl(UPLOADED_QUEUE));
        registry.add("app.aws.sqs.document-ready-queue-url", () -> queueUrl(READY_QUEUE));
        registry.add("app.aws.sqs.embedding-created-queue-url", () -> queueUrl(EMBEDDED_QUEUE));
        registry.add("app.aws.sqs.document-deleted-queue-url", () -> queueUrl(DELETED_QUEUE));
        registry.add("app.events.publisher", () -> "sqs");
        registry.add("security.jwt.enabled", () -> "false");
    }

    @Autowired private TestRestTemplate rest;
    @Autowired private ObjectMapper mapper;
    @Autowired private CollectionRepository collectionRepository;
    @Autowired private DocumentRepository documentRepository;
    @Autowired private TransactionTemplate transactions;

    @BeforeAll
    static void createBucket() {
        try (S3Client s3 = s3()) {
            s3.createBucket(request -> request.bucket(BUCKET));
        }
    }

    @Test
    void anUploadedPdfIsChunkedAnnouncedAndThenIndexed() throws Exception {
        UUID documentId = UUID.randomUUID();
        String key = storePdf(documentId, leavePolicy());

        send(
                UPLOADED_QUEUE,
                Map.of(
                        "documentId",
                        documentId,
                        "fileName",
                        "leave-policy.pdf",
                        "contentType",
                        "application/pdf",
                        "sizeBytes",
                        1024,
                        "s3Bucket",
                        BUCKET,
                        "s3Key",
                        key,
                        "checksum",
                        checksum(key),
                        "language",
                        "en",
                        "uploadedAt",
                        Instant.now().toString()));

        awaitStatus(documentId, "READY");

        JsonNode document = get("/documents/" + documentId);
        assertThat(document.path("pageCount").asInt()).isEqualTo(2);
        assertThat(document.path("chunkCount").asInt()).isPositive();

        JsonNode chunks = get("/documents/" + documentId + "/chunks?page=0&size=100");
        assertThat(chunks.path("content")).isNotEmpty();
        StringBuilder text = new StringBuilder();
        chunks.path("content").forEach(chunk -> text.append(chunk.path("content").asText()));
        assertThat(text.toString()).contains("eighteen days").contains("carry over");

        JsonNode ready = receive(READY_QUEUE, documentId);
        assertThat(ready.path("chunkCount").asInt()).isEqualTo(document.path("chunkCount").asInt());

        send(EMBEDDED_QUEUE, Map.of("documentId", documentId, "status", "READY"));
        awaitStatus(documentId, "INDEXED");
        assertThat(get("/documents/usage").path("storageBytes").asLong())
                .isGreaterThanOrEqualTo(1024);
    }

    @Test
    void aTitleGivenOnUploadIsKeptAfterReading() throws Exception {
        UUID documentId = UUID.randomUUID();
        String key = storePdf(documentId, leavePolicy());
        Map<String, Object> event = new java.util.HashMap<>();
        event.put("documentId", documentId);
        event.put("fileName", "leave-policy.pdf");
        event.put("contentType", "application/pdf");
        event.put("sizeBytes", 1024);
        event.put("s3Bucket", BUCKET);
        event.put("s3Key", key);
        event.put("checksum", checksum(key));
        event.put("uploadedAt", Instant.now().toString());
        event.put("title", "Leave policy 2027");

        send(UPLOADED_QUEUE, event);
        awaitStatus(documentId, "READY");

        JsonNode metadata = get("/documents/" + documentId).path("metadata");
        assertThat(metadata.path("title").asText()).isEqualTo("Leave policy 2027");
        assertThat(metadata.path("pageCount").asInt()).isEqualTo(2);
    }

    @Test
    void aFailedEmbeddingIsRecordedOnTheDocument() throws Exception {
        UUID documentId = UUID.randomUUID();
        String key = storePdf(documentId, List.of(List.of("A short note about parking.")));
        ResponseEntity<String> accepted = processThroughTheApi(documentId, key);
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        awaitStatus(documentId, "READY");

        send(
                EMBEDDED_QUEUE,
                Map.of(
                        "documentId",
                        documentId,
                        "status",
                        "FAILED",
                        "errorMessage",
                        "model unavailable"));

        awaitStatus(documentId, "FAILED");
        assertThat(get("/documents/" + documentId + "/status").path("failureReason").asText())
                .isNotBlank();
    }

    @Test
    void aMissingFileFailsTheDocument() throws Exception {
        UUID documentId = UUID.randomUUID();

        processThroughTheApi(documentId, "documents/" + documentId + "/missing.pdf");

        awaitStatus(documentId, "FAILED");
    }

    @Test
    void aProcessedDocumentCanBeReprocessed() throws Exception {
        UUID documentId = UUID.randomUUID();
        String key = storePdf(documentId, List.of(List.of("Reprocessing keeps the same id.")));
        processThroughTheApi(documentId, key);
        awaitStatus(documentId, "READY");

        ResponseEntity<String> response =
                rest.postForEntity("/documents/" + documentId + "/reprocess", null, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getHeaders().getLocation()).isNotNull();
        awaitStatus(documentId, "READY");
    }

    @Test
    void aDeletedDocumentLeavesItsCollectionsTheListTheQueueAndStorage() throws Exception {
        UUID documentId = UUID.randomUUID();
        String key = storePdf(documentId, List.of(List.of("Delete me with my chunks.")));
        processThroughTheApi(documentId, key);
        awaitStatus(documentId, "READY");

        ResponseEntity<String> created =
                rest.postForEntity(
                        "/collections",
                        Map.of(
                                "name",
                                "Delete test " + documentId,
                                "documentIds",
                                List.of(documentId)),
                        String.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String collection = created.getHeaders().getLocation().getPath();
        assertThat(listedIds()).contains(documentId.toString());

        rest.delete("/documents/" + documentId);

        assertThat(rest.getForEntity("/documents/" + documentId, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(listedIds()).doesNotContain(documentId.toString());
        assertThat(get(collection).path("documentIds")).isEmpty();
        assertThat(receive(DELETED_QUEUE, documentId).path("deletedAt").asText()).isNotBlank();
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(
                        () -> {
                            try (S3Client s3 = s3()) {
                                assertThat(
                                                s3.listObjectsV2(
                                                                request ->
                                                                        request.bucket(BUCKET)
                                                                                .prefix(key))
                                                        .keyCount())
                                        .isZero();
                            }
                        });
    }

    @Test
    void aNewVersionReplacesTheOldOneOnceIndexedAndDeletingRemovesBoth() throws Exception {
        UUID first = UUID.randomUUID();
        String firstKey = storePdf(first, List.of(List.of("Version one of the travel policy.")));
        processThroughTheApi(first, firstKey);
        awaitStatus(first, "READY");
        send(EMBEDDED_QUEUE, Map.of("documentId", first, "status", "READY"));
        awaitStatus(first, "INDEXED");
        ResponseEntity<String> created =
                rest.postForEntity(
                        "/collections",
                        Map.of("name", "Versions " + first, "documentIds", List.of(first)),
                        String.class);
        String collection = created.getHeaders().getLocation().getPath();

        UUID second = UUID.randomUUID();
        String secondKey = storePdf(second, List.of(List.of("Version two of the travel policy.")));
        processThroughTheApi(second, secondKey);
        ResponseEntity<String> linked =
                rest.postForEntity(
                        "/documents/" + first + "/versions",
                        Map.of("documentId", second),
                        String.class);
        assertThat(linked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listedIds()).contains(second.toString()).doesNotContain(first.toString());
        awaitStatus(second, "READY");
        assertThat(get(collection).path("documentIds").toString()).contains(first.toString());

        send(EMBEDDED_QUEUE, Map.of("documentId", second, "status", "READY"));
        awaitStatus(second, "INDEXED");

        assertThat(receive(DELETED_QUEUE, first).path("documentId").asText())
                .isEqualTo(first.toString());
        JsonNode versions = get("/documents/" + first + "/versions");
        assertThat(versions.get(0).path("versionNumber").asInt()).isEqualTo(2);
        assertThat(versions.get(0).path("current").asBoolean()).isTrue();
        assertThat(versions.get(1).path("supersededAt").asText()).isNotBlank();
        assertThat(get("/documents/" + second).path("versionNumber").asInt()).isEqualTo(2);
        assertThat(get(collection).path("documentIds").toString())
                .contains(second.toString())
                .doesNotContain(first.toString());
        assertThat(
                        rest.postForEntity("/documents/" + first + "/reprocess", null, String.class)
                                .getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        rest.delete("/documents/" + second);

        assertThat(rest.getForEntity("/documents/" + first, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.getForEntity("/documents/" + second, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void collectionsCanBeRenamedAndRemoved() throws Exception {
        String name = "Rename test " + UUID.randomUUID();
        ResponseEntity<String> created =
                rest.postForEntity("/collections", Map.of("name", name), String.class);
        String path = created.getHeaders().getLocation().getPath();

        ResponseEntity<String> duplicate =
                rest.postForEntity(
                        "/collections", Map.of("name", name.toUpperCase()), String.class);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        rest.put(path, Map.of("name", name + " renamed", "description", "kept"));
        assertThat(get(path).path("description").asText()).isEqualTo("kept");

        rest.delete(path);
        assertThat(rest.getForEntity(path, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private List<String> listedIds() throws Exception {
        List<String> ids = new ArrayList<>();
        get("/documents?size=100").path("content").forEach(d -> ids.add(d.path("id").asText()));
        return ids;
    }

    @Test
    void myDataNeedsAPersonsOwnSignInAndItsQueriesRunOnPostgres() throws Exception {
        assertThat(rest.getForEntity("/me/data", String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rest.exchange("/me/data", HttpMethod.DELETE, null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        String name = "Shared " + UUID.randomUUID();
        ResponseEntity<String> created =
                rest.postForEntity("/collections", Map.of("name", name), String.class);
        String collection = created.getHeaders().getLocation().getPath();
        // Sharing through the API needs a signed-in owner, and this test runs with login off.
        var stored =
                collectionRepository
                        .findById(
                                UUID.fromString(
                                        collection.substring(collection.lastIndexOf('/') + 1)))
                        .orElseThrow();
        stored.getSharedWith().add("leaving@example.com");
        collectionRepository.save(stored);
        assertThat(get(collection).path("sharedWith").toString()).contains("leaving@example.com");

        Integer removed =
                transactions.execute(
                        status ->
                                collectionRepository.removeMemberEverywhere("leaving@example.com"));

        assertThat(removed).isEqualTo(1);
        assertThat(get(collection).path("sharedWith")).isEmpty();
        assertThat(documentRepository.findAllByOwnerIdOrderByCreatedAtAsc("nobody")).isEmpty();
    }

    @Test
    void anUnknownDocumentIsNotFound() {
        ResponseEntity<String> response =
                rest.getForEntity("/documents/" + UUID.randomUUID(), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void anIncompleteRequestIsRejected() {
        ResponseEntity<String> response =
                rest.postForEntity("/documents/process", Map.of("fileName", "x.pdf"), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    private ResponseEntity<String> processThroughTheApi(UUID documentId, String key) {
        return rest.postForEntity(
                "/documents/process",
                Map.of(
                        "documentId",
                        documentId,
                        "fileName",
                        "note.pdf",
                        "s3Bucket",
                        BUCKET,
                        "s3Key",
                        key,
                        "checksum",
                        checksum(key),
                        "language",
                        "en"),
                String.class);
    }

    private void awaitStatus(UUID documentId, String expected) {
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(500))
                .untilAsserted(
                        () ->
                                assertThat(
                                                get("/documents/" + documentId + "/status")
                                                        .path("status")
                                                        .asText())
                                        .isEqualTo(expected));
    }

    private JsonNode get(String path) throws Exception {
        ResponseEntity<String> response = rest.getForEntity(path, String.class);
        return response.getStatusCode().is2xxSuccessful()
                ? mapper.readTree(response.getBody())
                : mapper.createObjectNode();
    }

    private void send(String queue, Map<String, Object> event) throws Exception {
        String body = mapper.writeValueAsString(event);
        try (SqsClient sqs = sqs()) {
            sqs.sendMessage(request -> request.queueUrl(queueUrl(queue)).messageBody(body));
        }
    }

    private JsonNode receive(String queue, UUID documentId) {
        JsonNode[] found = new JsonNode[1];
        try (SqsClient sqs = sqs()) {
            await().atMost(Duration.ofSeconds(30))
                    .until(
                            () -> {
                                for (Message message :
                                        sqs.receiveMessage(
                                                        request ->
                                                                request.queueUrl(queueUrl(queue))
                                                                        .maxNumberOfMessages(10)
                                                                        .waitTimeSeconds(1))
                                                .messages()) {
                                    JsonNode event = mapper.readTree(message.body());
                                    if (documentId
                                            .toString()
                                            .equals(event.path("documentId").asText())) {
                                        found[0] = event;
                                    }
                                }
                                return found[0] != null;
                            });
        }
        return found[0];
    }

    private static List<List<String>> leavePolicy() {
        return List.of(
                List.of(
                        "Orbitly Leave Policy",
                        "Every employee gets eighteen days of paid leave each calendar year.",
                        "Leave is booked in the people portal at least two weeks ahead."),
                List.of(
                        "Unused leave",
                        "Up to five unused days carry over to the next year.",
                        "Anything above five days lapses on the first of January."));
    }

    private static String storePdf(UUID documentId, List<List<String>> pages) throws Exception {
        String key = "documents/" + documentId + "/file.pdf";
        byte[] bytes = pdf(pages);
        try (S3Client s3 = s3()) {
            s3.putObject(
                    request -> request.bucket(BUCKET).key(key).contentType("application/pdf"),
                    RequestBody.fromBytes(bytes));
        }
        CHECKSUMS.put(
                key, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        return key;
    }

    private static String checksum(String key) {
        return CHECKSUMS.getOrDefault(key, "0".repeat(64));
    }

    private static byte[] pdf(List<List<String>> pages) throws Exception {
        try (PDDocument document = new PDDocument();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (List<String> lines : pages) {
                PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                    stream.beginText();
                    stream.setFont(font, 12);
                    stream.newLineAtOffset(50, 700);
                    for (String line : lines) {
                        stream.showText(line);
                        stream.newLineAtOffset(0, -18);
                    }
                    stream.endText();
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    private static S3Client s3() {
        return S3Client.builder()
                .endpointOverride(LOCALSTACK.getEndpoint())
                .region(Region.of(LOCALSTACK.getRegion()))
                .forcePathStyle(true)
                .credentialsProvider(credentials())
                .build();
    }

    private static SqsClient sqs() {
        return SqsClient.builder()
                .endpointOverride(LOCALSTACK.getEndpoint())
                .region(Region.of(LOCALSTACK.getRegion()))
                .credentialsProvider(credentials())
                .build();
    }

    private static StaticCredentialsProvider credentials() {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey()));
    }

    private static String queueUrl(String name) {
        try (SqsClient sqs = sqs()) {
            return sqs.createQueue(request -> request.queueName(name)).queueUrl();
        }
    }
}
