# Document Processing Service

Spring Boot service that turns uploaded documents into clean, retrieval-friendly text chunks. It
reads each file from S3, extracts its text, cleans it, splits it into chunks, stores the
document and its chunks in PostgreSQL, and tells `groundly-embedding-service` the document is ready.

It does not create embeddings, store vectors, call an LLM or answer questions.

## Supported file types

The reader is picked from the file's extension:

| Type | Extensions | How the text is read |
|---|---|---|
| PDF | `.pdf` | Apache PDFBox |
| Word | `.docx` | The body text of `word/document.xml`, read with DTDs and external entities off and size limits on the archive |
| Plain text | `.txt` | UTF-8, with a leading byte order mark removed |
| Markdown | `.md`, `.markdown` | UTF-8, kept as written |
| HTML | `.html`, `.htm` | The visible text (jsoup), with scripts and styles removed and a new line for each block |

Scanned PDFs work too. A PDF page with less than `OCR_MIN_PAGE_CHARACTERS` characters of text is
rendered as an image and read with Tesseract OCR. If OCR fails on a page, for example because
Tesseract is not installed, the rest of that document is read without OCR and a warning is logged.
The number of pages read with OCR is saved in the document's `ocrPages` metadata.

PDFs are read page by page, and each chunk records the page it starts on (`pageNumber`). The page
travels with the chunk to the search index, so the answer's sources can say "Page 4". Other formats
have no pages, so their chunks have no page number.

Any other file fails with "Only PDF, Word (.docx), plain text, Markdown and HTML documents are
supported". The older `.doc` format is not supported.

## Where it fits

```text
groundly-upload-service ──► SQS document-uploaded ──► groundly-document-processing-service
                                                    │  reads the PDF from S3
                                                    │  stores document + chunks in PostgreSQL
                                                    └─► SQS document-ready ──► groundly-embedding-service
                                                                                  │ (reads chunks over HTTP)
groundly-document-processing-service ◄── SQS embedding-created ◄──────────────────────┘
        (status READY → INDEXED)
```

The service listens on two queues and sends to one:

| Queue | Direction | What it means |
| --- | --- | --- |
| `document-uploaded` | consumes | A document is in S3 and needs processing |
| `document-ready` | publishes | Chunks are stored and can be embedded |
| `embedding-created` | consumes | The embedding service stored the vectors, so the document becomes `INDEXED`. A `FAILED` event (embedding gave up after its retries) marks the document `FAILED` with the reason; reprocess it to try again |

A message that fails is left on its queue and retried after the visibility timeout. After 5
failed receives SQS moves it to the queue's dead-letter queue (`<name>-dlq`). A message that
can't be parsed is deleted straight away so it does not block the queue. Receiving the same
`document-uploaded` message twice does not create a second document.

Document statuses, in order: `RECEIVED`, `READING`, `CLEANING`, `CHUNKING`,
`METADATA_GENERATION`, `STORING`, `READY`, `INDEXED`. Any step can end in `FAILED`, with the
reason stored on the document.

## Prerequisites

| Tool | Version | Needed for |
| --- | --- | --- |
| JDK | 21 | Building and running from source |
| Maven | none to install | The Maven wrapper (`./mvnw`, `mvnw.cmd`) downloads it |
| Docker with Docker Compose v2 | Docker 24+ | Running the platform or the local infrastructure |
| PostgreSQL | 16 (any 13+ should work) | Document and chunk storage. The compose file provides it |

At runtime it also needs the S3 bucket the upload service writes to and the three SQS queues
above (LocalStack locally).

## Required configuration

Everything this service needs from outside, where it comes from on your machine, and what to
create in a real AWS account.

| Resource | Default name | Locally | In AWS (dev, sit, uat, prod) |
| --- | --- | --- | --- |
| S3 bucket (read only) | `documents` | Created by LocalStack's init script | The bucket the upload service writes to. This service only reads from it |
| SQS queue, consumed | `document-uploaded` (+ `-dlq`) | Created by the init script | Created with the upload service. This service reads it |
| SQS queue, published | `document-ready` (+ `-dlq`) | Created by the init script | Create it with a dead-letter queue (below). The embedding service reads it |
| SQS queue, consumed | `embedding-created` (+ `-dlq`) | Created by the init script | Create it with a dead-letter queue (below). The embedding service writes it |
| PostgreSQL 16 database | `document_processing` | The `document-processing-db` container on port 5433 | An empty database and a user that owns it (Amazon RDS or Aurora PostgreSQL). Flyway creates the tables on startup |
| AWS credentials | none | `test` / `test` (LocalStack accepts anything) | An IAM role on the service (ECS task role, EKS IRSA or EC2 instance profile) |
| Auth service | `groundly-auth-service` | Off locally (`SECURITY_JWT_ENABLED=false`). The parent platform turns it on and runs the auth service on port 8084 | `groundly-auth-service` on an internal address. Login is on by default in dev, sit, uat and prod |

Give each consumed queue a visibility timeout longer than the longest document's processing
time (the init script uses 300 seconds).

### Environment variables you must set

| Variable | Locally | In AWS | Meaning |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | optional (`local`) | **required**: `dev`, `sit`, `uat` or `prod` | Picks the settings profile |
| `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` | **required**: `test` / `test` | not set (the IAM role is used) | AWS credentials |
| `AWS_REGION` | optional (`us-east-1`) | **required** | Region of the bucket and queues |
| `AWS_S3_BUCKET` | optional (`documents`) | **required** | Same bucket as the upload service |
| `DATABASE_URL` | optional (port 5433) | **required** | JDBC URL, like `jdbc:postgresql://<host>:5432/document_processing?options=-c%20TimeZone=UTC` |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | optional | **required** (from a secret) | Database login |
| `DOCUMENT_UPLOADED_QUEUE_URL` | optional (LocalStack URL) | **required** | Queue it reads uploads from |
| `DOCUMENT_READY_QUEUE_URL` | optional (LocalStack URL) | **required** | Queue it sends ready documents to |
| `EMBEDDING_CREATED_QUEUE_URL` | optional (LocalStack URL) | **required** | Queue it reads indexing results from |
| `DOCUMENT_DELETED_QUEUE_URL` | optional (LocalStack URL) | **required** | Queue it tells the embedding service about deleted documents on |
| `AWS_S3_ENDPOINT` / `AWS_SQS_ENDPOINT` | LocalStack URL | **leave empty** | Endpoint overrides, for LocalStack only |
| `SECURITY_JWT_ISSUER_URI` | not needed | **required** while login is on | The auth service's `AUTH_ISSUER`, for example `https://auth.internal.example.com` |

Queue URLs look like `https://sqs.<region>.amazonaws.com/<account-id>/<queue-name>`. Everything
else in [Configuration](#configuration) has a working default.

### Create the AWS resources

The bucket and `document-uploaded` come from the upload service's setup. Create the other two
queues with their dead-letter queues (AWS CLI, signed in to the target account):

```bash
create_queue_with_dlq() {
  DLQ_URL=$(aws sqs create-queue --queue-name "$1-dlq" --query QueueUrl --output text)
  DLQ_ARN=$(aws sqs get-queue-attributes --queue-url "$DLQ_URL" --attribute-names QueueArn \
    --query Attributes.QueueArn --output text)
  aws sqs create-queue --queue-name "$1" --attributes "{\"VisibilityTimeout\":\"300\",
    \"RedrivePolicy\":\"{\\\"deadLetterTargetArn\\\":\\\"$DLQ_ARN\\\",\\\"maxReceiveCount\\\":\\\"5\\\"}\"}"
}
create_queue_with_dlq document-ready
create_queue_with_dlq embedding-created
```

Database, as the PostgreSQL admin user:

```sql
CREATE USER document_processing WITH PASSWORD '<strong password>';
CREATE DATABASE document_processing OWNER document_processing;
```

The parent repository's README has one script that creates the resources for all services.

IAM policy for this service's role (replace the region and account id):

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": "s3:GetObject",
      "Resource": "arn:aws:s3:::documents/*"
    },
    {
      "Effect": "Allow",
      "Action": ["sqs:ReceiveMessage", "sqs:DeleteMessage", "sqs:ChangeMessageVisibility"],
      "Resource": [
        "arn:aws:sqs:us-east-1:<account-id>:document-uploaded",
        "arn:aws:sqs:us-east-1:<account-id>:embedding-created"
      ]
    },
    {
      "Effect": "Allow",
      "Action": "sqs:GetQueueAttributes",
      "Resource": [
        "arn:aws:sqs:us-east-1:<account-id>:document-uploaded",
        "arn:aws:sqs:us-east-1:<account-id>:document-uploaded-dlq",
        "arn:aws:sqs:us-east-1:<account-id>:embedding-created",
        "arn:aws:sqs:us-east-1:<account-id>:embedding-created-dlq"
      ]
    },
    {
      "Effect": "Allow",
      "Action": "sqs:SendMessage",
      "Resource": "arn:aws:sqs:us-east-1:<account-id>:document-ready"
    }
  ]
}
```

## Quick start

### Option 1: run the whole platform (recommended)

From the parent `document-rag-platform` folder:

```bash
docker compose up -d --build
```

This service is then on http://localhost:8081.

### Option 2: run this service on its own

This folder has its own `docker-compose.yml` with only what this service needs: LocalStack
(bucket `documents` and the SQS queues, created by `localstack/init/ready.d/init-aws.sh`) and
PostgreSQL on port 5433. You don't need the parent folder or any other service.

1. Start the infrastructure:

   ```bash
   docker compose up -d
   docker compose ps      # wait until localstack and document-processing-db show "healthy"
   ```

2. Run the service from source. The `local` profile (the default) points at PostgreSQL on
   `localhost:5433`, LocalStack on `localhost:4566`, and starts on port 8081.

   Linux or macOS:

   ```bash
   export AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```

   Windows PowerShell:

   ```powershell
   $env:AWS_ACCESS_KEY_ID = "test"; $env:AWS_SECRET_ACCESS_KEY = "test"
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```

   To run the service in Docker too, instead of from source:
   `docker compose --profile app up -d --build`.

3. Check it is up: `curl http://localhost:8081/actuator/health`.

4. Follow [Test it](#test-it). With no embedding service running, documents stop at `READY`,
   and a `document-ready` message waits on its queue for the embedding service.

5. Stop everything and delete the data: `docker compose down -v`.

Flyway creates and updates the schema on startup from `src/main/resources/db/migration`.
Hibernate only validates it.

## Configuration

Settings live in `src/main/resources/application.yml`, with overrides in `application-local.yml`,
`application-local.yml`, `application-cloud.yml` (shared by dev, sit, uat and prod) and one small file per environment. Every setting can be overridden with an
environment variable.

Copy `.env.example` to `.env` to keep your own values. Spring Boot does not read `.env` by itself,
so load it into your shell first (`set -a; . ./.env; set +a` in bash) or use your IDE's env file
support. `.env` is git-ignored.

| Variable | Default (`local` profile) | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local` | `local`, `dev`, `sit`, `uat` or `prod` |
| `SERVER_PORT` | `8081` | HTTP port (the container uses 8080) |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5433/document_processing?options=-c%20TimeZone=UTC` | JDBC URL |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | `document_processing` / `document_processing` | Database login |
| `AWS_REGION` | `us-east-1` | Region for S3 and SQS |
| `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` | none | `test` / `test` for LocalStack. In AWS, use an IAM role |
| `AWS_S3_BUCKET` | `documents` | Bucket the documents are read from. Must match the upload service |
| `AWS_S3_ENDPOINT` | `http://localhost:4566` | S3 endpoint override. Leave empty in AWS |
| `AWS_S3_PATH_STYLE_ACCESS_ENABLED` | `true` | Needed for LocalStack |
| `AWS_SQS_ENDPOINT` | `http://localhost:4566` | SQS endpoint override. Leave empty in AWS |
| `SQS_LISTENER_ENABLED` | `true` | Turns the two queue pollers on |
| `DOCUMENT_UPLOADED_QUEUE_URL` | `http://localhost:4566/000000000000/document-uploaded` | Queue it reads uploads from |
| `DOCUMENT_READY_QUEUE_URL` | `http://localhost:4566/000000000000/document-ready` | Queue it sends ready documents to |
| `EMBEDDING_CREATED_QUEUE_URL` | `http://localhost:4566/000000000000/embedding-created` | Queue it reads indexing results from |
| `DOCUMENT_DELETED_QUEUE_URL` | `http://localhost:4566/000000000000/document-deleted` | Queue for deleted documents |
| `DOCUMENT_EVENT_PUBLISHER` | `sqs` | `sqs`, or `logging` to only log the document-ready event |
| `SQS_MAX_MESSAGES` | `5` | Messages read per poll |
| `SQS_WAIT_TIME_SECONDS` | `10` | Long-poll wait |
| `SQS_VISIBILITY_TIMEOUT_SECONDS` | `120` | How long a received message stays hidden while it is processed |
| `CHUNKING_STRATEGY` | `RECURSIVE` | `RECURSIVE`, `SENTENCE` or `FIXED` |
| `CHUNKING_MAX_SIZE` / `CHUNKING_OVERLAP_SIZE` / `CHUNKING_MIN_SIZE` | `1000` / `200` / `200` | Chunk size and overlap, in characters |
| `OCR_ENABLED` | `true` | Read PDF pages that have little or no text, such as scanned pages, with Tesseract |
| `OCR_COMMAND` | `tesseract` | The Tesseract program. The Docker image includes it; for a local run install it (`sudo apt install tesseract-ocr` or `brew install tesseract`) |
| `OCR_LANGUAGE` | `eng` | Tesseract languages, such as `eng+hin`. Each needs its language pack installed |
| `OCR_DPI` | `300` | Resolution pages are rendered at before OCR |
| `OCR_MIN_PAGE_CHARACTERS` | `20` | A page with less text than this is read with OCR |
| `LIVE_EVENTS_ENABLED` | `true` | Send live processing progress at `GET /documents/events` |
| `LIVE_EVENTS_TRANSPORT` | `auto` | How changes reach every instance: `postgres` (LISTEN/NOTIFY, so any instance can serve the stream), `local` (one instance only), or `auto` (Postgres when the database is Postgres) |
| `LIVE_EVENTS_CHANNEL` | `document_status` | The Postgres channel. Lower case letters, digits and `_` only |
| `LIVE_EVENTS_HEARTBEAT` | `PT25S` | How often an idle stream gets a keep-alive, so proxies keep it open |
| `LIVE_EVENTS_STREAM_TIMEOUT` | `PT30M` | How long a stream stays open before the browser opens a new one |
| `LIVE_EVENTS_MAX_STREAMS` | `1000` | Open streams allowed on one instance |
| `LIVE_EVENTS_MAX_STREAMS_PER_PERSON` | `5` | Open streams allowed for one person on one instance, such as several tabs |
| `OCR_MAX_PAGES` | `100` | Most pages of one document read with OCR |
| `OCR_PAGE_TIMEOUT` | `PT1M` | Time limit for one page |
| `PDF_MAX_FILE_SIZE_BYTES` | `52428800` (50 MB) | Largest PDF it will process |
| `PDF_PASSWORD_PROTECTED_SUPPORTED` | `false` | Password-protected PDFs fail when `false` |
| `PDF_EXTRACTION_TIMEOUT` | `PT2M` | Time limit for text extraction |
| `PROCESSING_CORE_POOL_SIZE` / `PROCESSING_MAX_POOL_SIZE` / `PROCESSING_QUEUE_CAPACITY` | `2` / `4` / `100` | Background worker pool |
| `SECURITY_JWT_ENABLED` | `false` (`true` in dev, sit, uat and prod) | Require a token from `groundly-auth-service` on every API call. Health and API docs stay open |
| `SECURITY_JWT_ISSUER_URI` | `http://localhost:8084` | Expected `iss` claim. Must equal `AUTH_ISSUER` on the auth service |
| `SECURITY_JWT_JWK_SET_URI` | `<issuer>/.well-known/jwks.json` | Where the public keys are, when the issuer address is not reachable from this service (in Docker, `http://auth-service:8080/.well-known/jwks.json`) |
| `SECURITY_JWT_AUDIENCE` | `groundly` | Expected `aud` claim |

## Login

With `SECURITY_JWT_ENABLED=true`, every API call needs `Authorization: Bearer <token>` with a
token signed by `groundly-auth-service`. Calls come from the UI and the embedding service (its own service token). Outgoing calls: None. It only checks tokens.

The service checks the signature against the auth service's public keys (fetched on the first
request and cached, so startup does not wait for the auth service), the expiry, the issuer and
the audience. Health checks, metrics and the API docs stay open.

```bash
TOKEN=$(curl -s -X POST http://localhost:8084/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@groundly.local","password":"admin12345"}' | jq -r .accessToken)
```

Then add `-H "Authorization: Bearer $TOKEN"` to the requests below. With login off (the local
default) the requests work as they are.

### Who sees a document

A document belongs to the person who submitted it: the `sub` of their token is saved as its
`ownerId`. When the upload service or another service submits it, the `ownerId` in the request
names the owner. A person only sees their own documents and chunks. Asking for someone else's
returns `404`, the same as a document that does not exist. Admins and services see every
document, and so does everyone while login is off.

Documents saved before owners were recorded (migration `V4__document_owner.sql`) have no owner,
so only admins and services see them. Upload such a document again to give it an owner.

### Listing, deleting and collections

| Method and path | What it does |
| --- | --- |
| `GET /documents?page=0&size=20` | Your documents, newest first (admins and services see all) |
| `DELETE /documents/{id}` | Deletes the document, its chunks and its stored file, and tells the embedding service to drop its search entries. Only the owner or an admin can; a document still being processed returns `409` |
| `GET /collections?page=0&size=20` | Your collections, by name |
| `POST /collections` | Creates one: `{"name": "...", "description": "...", "documentIds": ["..."]}`. Names are unique per person, ignoring case |
| `GET`, `PUT`, `DELETE /collections/{id}` | Reads, replaces or deletes a collection. Deleting a collection keeps its documents |
| `GET /collections/shared?page=0&size=20` | Collections teammates shared with you, by name, each with `readOnly: true` and the owner's email |
| `POST /collections/{id}/shares` | Shares your collection with a teammate to read: `{"email": "teammate@example.com"}` |
| `DELETE /collections/{id}/shares?email=...` | Stops sharing with that teammate. A teammate can use their own email to leave a collection shared with them |
| `GET /documents/usage` | How many documents you have and the bytes they take: `{"documentCount": 4, "storageBytes": 52428800}`. The upload service asks this to keep you within your storage limit |
| `POST /documents/readable` | Which of `{"documentIds": [...]}` you may read: your own and those shared with you. The embedding service asks this before a search |

A deleted document leaves every collection it was in.

### Sharing a collection

The owner shares a collection with a teammate by the email the teammate signs in with. Emails
are compared in lower case, and a collection can be shared with up to 50 people. Sharing needs
login on, since without it nobody has an email to share with.

A teammate can open the shared collection, its documents, their chunks and their files, and can
search them, but cannot change, share or delete the collection or its documents. Trying returns
`403` with code `COLLECTION_READ_ONLY`. Removing a teammate, or the teammate leaving, takes the
access away at once. Shares are kept in `collection_shares` (migration `V6__collection_shares.sql`)
and go when the collection is deleted.

## Test it

The easiest test is the full platform: upload a PDF through the UI or the upload service and
watch the status here. To test this service on its own, start it as in Option 2, put a PDF in the
LocalStack bucket and call the API directly (bash; on Windows use Git Bash or WSL):

```bash
# Run from this folder (or the parent folder; both have a localstack container)
docker compose cp test.pdf localstack:/tmp/test.pdf
docker compose exec localstack awslocal s3 cp /tmp/test.pdf s3://documents/manual/test.pdf
CHECKSUM=$(sha256sum test.pdf | cut -d' ' -f1)

curl -s -X POST http://localhost:8081/documents/process -H 'Content-Type: application/json' \
  -d "{\"fileName\":\"test.pdf\",\"s3Bucket\":\"documents\",\"s3Key\":\"manual/test.pdf\",
       \"checksum\":\"$CHECKSUM\",\"language\":\"en\"}"

# Use the id from the response
curl -s http://localhost:8081/documents/<id>/status
curl -s "http://localhost:8081/documents/<id>/chunks?page=0&size=5"
```

The status reaches `READY` within a few seconds for a small PDF, and `INDEXED` once the embedding
service has run.

To test the SQS path the way the upload service triggers it, send the upload event yourself:

```bash
docker compose exec localstack awslocal sqs send-message \
  --queue-url http://localhost:4566/000000000000/document-uploaded \
  --message-body "{\"documentId\":\"$(uuidgen)\",\"fileName\":\"test.pdf\",\"contentType\":\"application/pdf\",
                  \"sizeBytes\":1000,\"s3Bucket\":\"documents\",\"s3Key\":\"manual/test.pdf\",
                  \"checksum\":\"$CHECKSUM\",\"language\":\"en\",\"uploadedAt\":\"2026-01-01T00:00:00Z\"}"
```

Then check `GET /documents/<documentId>/status` with the id you sent.

## Build, test and format

```bash
./mvnw verify                                  # format check, unit and integration tests, coverage gate
./mvnw spotless:apply                          # fix formatting (google-java-format, AOSP style)
./mvnw org.owasp:dependency-check-maven:check  # known-vulnerability scan (set NVD_API_KEY)
```

`verify` runs the integration tests with Testcontainers, so Docker must be running. It fails when
coverage drops below 80% of lines or 65% of branches. The report is in `target/site/jacoco/`.

GitHub Actions (`.github/workflows/ci.yml`) runs on every pull request and every push to `main`,
`dev`, `sit`, `uat` and `prod`:

- `verify`, an upload of the coverage report and a Docker image build
- on `main`, `dev`, `sit`, `uat` and `prod`, the image is published as
  `ghcr.io/surajpawar-dev/groundly-document-processing-service:<branch>-<run number>` (such as `dev-42`), plus
  `sha-<commit>` and `<branch>` for the newest. Deploy the numbered tag, so a rollback is picking
  the previous number
- the dependency scan, which fails on a known vulnerability scored 7 or higher and also runs
  every Monday. A checked finding that does not apply goes in `dependency-check-suppressions.xml`
  with a note and a review date
- a Sonar analysis, when the repository has a `SONAR_TOKEN` secret and a `SONAR_HOST_URL`
  variable

## REST API

Health, info and metrics are under `/actuator`.

### Submit a PDF for processing

```http
POST /documents/process
Content-Type: application/json
```

Request:

```json
{
  "fileName": "example.pdf",
  "s3Bucket": "my-document-bucket",
  "s3Key": "incoming/example.pdf",
  "checksum": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
  "language": "en"
}
```

Response:

- Status: `202 Accepted`
- Header: `Location: /documents/{id}`
- Body: document metadata with initial status.

### Get document metadata

```http
GET /documents/{id}
```

Returns the document record, source metadata, status, page count, chunk count, timestamps, and failure reason when applicable.

### Get document status

```http
GET /documents/{id}/status
```

Use this endpoint to poll after submitting a document.

Statuses:

- `RECEIVED`
- `READING`
- `CLEANING`
- `CHUNKING`
- `METADATA_GENERATION`
- `STORING`
- `READY`
- `INDEXED` (the embedding service has stored the vectors)
- `FAILED`

### Get chunks

```http
GET /documents/{id}/chunks?page=0&size=50
```

Returns chunks in `chunkOrder` ascending order.

Pagination:

- Default size: `50`
- Maximum size: `200`

Add `pageNumber` to get only the chunks found on one page, which is how the chat shows a cited
page:

```http
GET /documents/{id}/chunks?pageNumber=2
```

### Get the original file

```http
GET /documents/{id}/file
```

Streams the uploaded file from S3, so a cited page can be opened. Only someone who may see the
document gets it. PDF and plain text are sent `inline` so the browser shows them; every other type,
HTML included, is sent as a download so an uploaded page can never run scripts on this site. The
response also carries `Content-Security-Policy: sandbox`, `X-Content-Type-Options: nosniff` and
`Cache-Control: private, no-store`.

### Reprocess a document

```http
POST /documents/{id}/reprocess
```

Resets the existing document, deletes old chunks, and starts background processing again using the same source bucket/key/checksum.

### Follow processing live

```http
GET /documents/events
Accept: text/event-stream
```

A server-sent event stream of status changes for the caller's own documents (every document for
the service account). It opens with a `ready` event, then sends a `status` event at each step:

```text
event: status
id: 6f1c...:CHUNKING
data: {"documentId":"6f1c...","fileName":"handbook.pdf","status":"CHUNKING","progress":50,"chunkCount":null,"failureReason":null,"changedAt":"2026-12-31T10:15:02Z"}
```

`progress` runs from 0 to 100 and is 100 for both `INDEXED` and `FAILED`. An idle stream gets a
keep-alive comment every `LIVE_EVENTS_HEARTBEAT`. Each change is sent once, so a client that
reconnects should load the list again to catch anything it missed; the UI does this.

With several instances, each change goes out through Postgres `NOTIFY`, so a browser gets it
whichever instance holds its stream. Proxies in front of the service must not buffer the
response; the service sends `X-Accel-Buffering: no` for nginx.

Errors: `404 LIVE_EVENTS_OFF` when turned off, `429 TOO_MANY_LIVE_STREAMS` when the limits are
reached.

### Find conflicts between documents

```http
POST /documents/conflicts
Content-Type: application/json

{"documentIds": []}
```

Finds sentences in two different documents that are about the same point but disagree, such as an
old policy that allows three remote days and a new one that allows five. With no ids (or no body)
it compares the caller's newest ready documents, up to 50, one version of each; named ids are
compared only when the caller may read them. Versions of one document are never compared with each
other, because a new version is expected to change things.

Two sentences are on the same point when they share at least three content words and most of the
shorter one's words. They disagree when each gives a number the other does not (years are left
out, and "three" counts as 3) or when one says "not" and the other does not. A page heading joined
to the first sentence is dropped before comparing.

```json
{
  "conflicts": [{
    "kind": "NUMBERS",
    "reason": "One says 3, the other says 5.",
    "older": {"fileName": "remote-work.html", "title": "Remote work guide", "uploadedAt": "2026-03-02T09:00:00Z",
              "sentence": "Employees may work remotely up to three days a week.", "marks": ["three"], "...": "..."},
    "newer": {"fileName": "remote-work-2026.html", "sentence": "Employees may work remotely up to five days a week.", "marks": ["five"], "...": "..."},
    "closeness": 1.0
  }],
  "documentsChecked": 5,
  "sentencesChecked": 15,
  "limited": false
}
```

`marks` are the words of each sentence that differ from the other side, for highlighting. Each side
also carries `documentId`, `chunkId`, `chunkOrder`, `pageNumber` (when known) and the whole
`passage`. At most 400 passages are read from each document and 50 conflicts are returned, closest
first; `limited` says whether any documents or passages were left out. The match is word based, so
the same rule written in quite different words is not caught.

Errors: `400 VALIDATION_FAILED` for more than 50 ids, `401` without a sign-in.

### What changed between versions

```http
GET /documents/{id}/changes
```

Compares a version of a document with the version before it, sentence by sentence.

```json
{
  "documentId": "...", "fileName": "remote-work.html", "versionNumber": 2, "uploadedAt": "2027-01-01T10:27:00Z",
  "previousDocumentId": "...", "previousVersionNumber": 1, "previousUploadedAt": "2026-03-02T09:00:00Z",
  "ready": true,
  "summary": "1 sentence changed, 1 added and 1 removed.",
  "changed": 1, "added": 1, "removed": 1, "unchanged": 1,
  "changes": [{
    "kind": "CHANGED",
    "reason": "Was 3, now 5.",
    "before": {"sentence": "Employees may work remotely up to three days a week.", "marks": ["three"], "...": "..."},
    "after":  {"sentence": "Employees may work remotely up to five days a week.", "marks": ["five"], "...": "..."}
  }],
  "limited": false
}
```

Sentences that read the same (ignoring case, spacing and end marks) count as unchanged. The rest
are paired when they share at least two content words and most of the shorter one's words; a pair
is `CHANGED`, a new sentence with no partner is `ADDED` and an old one is `REMOVED`. The reason
names changed numbers ("Was 3, now 5."), a "not" that appeared or went away, or says "Reworded.".
`marks` are the words of each side the other lacks, for highlighting. Each side also carries
`chunkId`, `chunkOrder`, `pageNumber` (when known) and the whole `passage`.

The first version answers `"summary": "This is the first version."` with no previous version. While
a new version is still being read, `ready` is `false` and no changes are listed. At most 400
passages of each version and 300 changes are compared; `limited` says when some were left out.
Errors: `404` when the caller can't read the document, `401` without a sign-in. The previous
version's id is what the query service needs to find the answers a change affects.

### Download or delete your own data

Used when someone downloads or deletes their account. Both need the person's own sign-in; a
service token, an admin acting for someone else, or a call with login off gets
`403 SIGN_IN_REQUIRED`.

```http
GET /me/data
DELETE /me/data
```

`GET` returns the details of every document they own (name, type, size, status, pages, passages,
version, date) and their collections with who each is shared with. The files themselves come from
`GET /documents/{id}/file`.

`DELETE` removes their collections (and the shares on them), takes them off collections others
shared with them, and deletes their documents with every version, passage, vector and stored
file, exactly as deleting each document would. Documents still being processed are left, so the
answer says how many:

```json
{ "stillProcessing": 0, "done": true }
```

When `done` is false, call it again once they finish. Calling it again is always safe.

## Chunking Strategies

The service currently supports three deterministic chunking strategies.

### Recursive

Configured with:

```text
CHUNKING_STRATEGY=RECURSIVE
```

Best default for RAG. It tries larger semantic boundaries first, then falls back to smaller boundaries and fixed windows:

- paragraph breaks
- line breaks
- sentence-like punctuation
- commas
- spaces
- fixed windows

Use this for most business documents, policies, manuals, contracts, and knowledge-base PDFs.

### Sentence

Configured with:

```text
CHUNKING_STRATEGY=SENTENCE
```

Splits by sentence boundaries and merges sentences into configured chunk sizes. Useful when preserving sentence boundaries is more important than preserving larger document sections.

### Fixed

Configured with:

```text
CHUNKING_STRATEGY=FIXED
```

Creates deterministic fixed-size windows with overlap. Useful as a fallback or for benchmarking, but usually weaker for retrieval quality than recursive chunking.

## Do We Need a Model for Chunking?

Not for the current strategies. Recursive, sentence, and fixed chunking are rule-based and production-usable.

A model or embedding service is only needed if you add semantic chunking, where boundaries are chosen based on meaning rather than only text structure. That can improve retrieval quality for complex documents, but it adds latency, cost, operational dependency, and model/version management.

Recommended production path:

1. Keep `RECURSIVE` as the default.
2. Add token-aware chunk sizing for the embedding model used downstream.
3. Add structure-aware PDF extraction for headings, tables, page numbers, and sections.
4. Add semantic chunking only if retrieval evaluation shows rule-based chunking is not enough.

## Error Handling

The API returns RFC 9457-style Problem Details responses.

Examples:

- `400 Bad Request`: invalid request body, unsupported file type, invalid checksum, invalid S3 bucket/key.
- `404 Not Found`: document ID does not exist.
- `422 Unprocessable Entity`: processing-specific failure.
- `500 Internal Server Error`: unexpected server error with a generic external message and detailed internal logs.

## Tracing and metrics

- **Traces:** spans go over OTLP when `TRACING_EXPORT_ENABLED=true`, to
  `OTLP_TRACING_ENDPOINT` (default `http://localhost:4318/v1/traces`).
  `TRACING_SAMPLING_PROBABILITY` (default `1.0`) sets the share of requests traced.
- **What is traced:** calls to other services carry the trace on. Health checks, metric scrapes
  and login checks are left out. Each queue message gets its own span and timer, `groundly.sqs.message`, tagged with the queue.
- **Logs:** each log line shows `[traceId-spanId]`.
- **Metrics:** Prometheus metrics are at `/actuator/prometheus`, with a latency histogram for
  every endpoint. `documents.live.streams` is the number of open live progress streams.

The platform repo runs Jaeger, Prometheus and a Grafana dashboard with
`docker compose --profile observability up -d`.

## Troubleshooting

| What you see | What to check |
| --- | --- |
| `Connection to localhost:5433 refused` | The database is not running: `docker compose up -d document-processing-db` |
| `Unable to load credentials from any of the providers` | Set `AWS_ACCESS_KEY_ID=test` and `AWS_SECRET_ACCESS_KEY=test` for LocalStack |
| `QueueDoesNotExist` | LocalStack's init script did not run. Check `docker compose logs localstack` for the `created queue` lines. On Windows, make sure the script has LF line endings |
| Upload succeeds but nothing appears here | Check `SQS_LISTENER_ENABLED=true` and `DOCUMENT_UPLOADED_QUEUE_URL`, then look for the message in `document-uploaded-dlq` |
| Status stays `READY` and never becomes `INDEXED` | The embedding service has not finished. Check its logs, Ollama, and `document-ready-dlq` |
| `FAILED` with `NoSuchKey` | The bucket or key in the message does not exist. Check `AWS_S3_BUCKET` matches the upload service |
| `Flyway ... validate failed` | The database has an older or edited schema. Locally, reset it with `docker compose down -v` (this deletes local data) |
| `404` on `/api/v1/documents/...` | The API has no `/api/v1` prefix. Use `/documents/{id}` |
| `port is already allocated` from `docker compose up` | Another stack (the parent's, or another service's) already uses 4566 or 5433. Stop it with `docker compose down` in that folder |
| `401` on every call | Login is on and the token is missing, expired (15 minutes by default) or from another issuer. Sign in again, and check that `SECURITY_JWT_ISSUER_URI` and `SECURITY_JWT_AUDIENCE` match `AUTH_ISSUER` and `AUTH_AUDIENCE` on the auth service |

See how many messages are stuck in a dead-letter queue (run from this folder or the parent folder):

```bash
docker compose exec localstack awslocal sqs get-queue-attributes \
  --queue-url http://localhost:4566/000000000000/document-uploaded-dlq \
  --attribute-names ApproximateNumberOfMessages
```

## Higher environments

Run with `SPRING_PROFILES_ACTIVE` set to `dev`, `sit`, `uat` or `prod`. Each starts from the `cloud` profile, which has no local defaults, and then reads its settings file from S3 (see `config/s3` in the platform repo). The `cloud` profile has no local defaults.

```text
SPRING_PROFILES_ACTIVE=prod   # or dev, sit, uat
DATABASE_URL=jdbc:postgresql://document-processing-db.prod.internal:5432/document_processing?options=-c%20TimeZone=UTC
DATABASE_USERNAME=<from a secret>
DATABASE_PASSWORD=<from a secret>
AWS_REGION=us-east-1
AWS_S3_BUCKET=documents-prod
DOCUMENT_UPLOADED_QUEUE_URL=https://sqs.us-east-1.amazonaws.com/<account-id>/document-uploaded
DOCUMENT_READY_QUEUE_URL=https://sqs.us-east-1.amazonaws.com/<account-id>/document-ready
EMBEDDING_CREATED_QUEUE_URL=https://sqs.us-east-1.amazonaws.com/<account-id>/embedding-created
PROCESSING_CORE_POOL_SIZE=4
PROCESSING_MAX_POOL_SIZE=8
PROCESSING_QUEUE_CAPACITY=500
```

- Leave `AWS_S3_ENDPOINT` and `AWS_SQS_ENDPOINT` unset and set
  `AWS_S3_PATH_STYLE_ACCESS_ENABLED=false`.
- Use an IAM role, with the permissions under [Required configuration](#required-configuration).
- Give each queue a dead-letter queue with a redrive policy, and keep queue names per
  environment (for example `document-ready-staging`).
- Use a managed PostgreSQL with backups and TLS. Flyway applies migrations on startup.
- `groundly-embedding-service` calls `GET /documents/{id}` and `GET /documents/{id}/chunks`, so keep
  this service reachable from it on an internal address.
- **Login:** on by default in dev, sit, uat and prod. Set `SECURITY_JWT_ISSUER_URI` (and
  `SECURITY_JWT_JWK_SET_URI` if the issuer address is not reachable from here) to
  `groundly-auth-service`. Turn it off with `SECURITY_JWT_ENABLED=false` only inside a private
  network.

## Still to do

- Reconcile documents left in a middle status (for example `CHUNKING`) after a crash.
- Integration tests against PostgreSQL and LocalStack with Testcontainers.
- Authentication on the REST API.
- Dashboards and alerts for failures, queue depth and processing time.
