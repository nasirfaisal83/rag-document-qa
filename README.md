# RAG Document Q&A

A full-stack application that lets you upload documents, ask natural language questions about them, and receive grounded, real-time answers powered by GPT-4o. Built with Spring Boot 3, Spring AI, PostgreSQL + pgvector, and a vanilla JS frontend.

---

## Table of Contents

1. [What Is RAG?](#what-is-rag)
2. [Tech Stack](#tech-stack)
3. [Project Structure](#project-structure)
4. [Database Design](#database-design)
5. [Architecture Overview](#architecture-overview)
6. [Flow 1 — Document Ingestion](#flow-1--document-ingestion)
7. [Flow 2 — Query & Streaming](#flow-2--query--streaming)
8. [API Reference](#api-reference)
9. [Configuration](#configuration)
10. [Running Locally](#running-locally)
11. [Key Design Decisions](#key-design-decisions)

---

## What Is RAG?

**Retrieval-Augmented Generation** is a pattern that solves two fundamental problems with LLMs:

- LLMs have a knowledge cutoff — they don't know your private documents.
- LLMs have a context window limit — you can't paste a 200-page PDF into a prompt.

RAG works by splitting documents into small chunks, converting each chunk into a vector embedding (a numerical representation of its meaning), and storing them in a vector database. At query time, the question is also embedded, and the most semantically similar chunks are retrieved and injected into the LLM's prompt as grounding context. The LLM answers from that context, not from its training data — which dramatically reduces hallucination and enables querying private, up-to-date content.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Backend framework | Spring Boot 3.3, Spring MVC |
| LLM integration | Spring AI 1.0 |
| LLM model | OpenAI GPT-4o |
| Embedding model | OpenAI text-embedding-3-small (1536 dimensions) |
| Vector database | PostgreSQL 16 + pgvector extension |
| ORM | Spring Data JPA (Hibernate) |
| DB migrations | Flyway |
| Reactive streaming | Project Reactor (`Flux`) + `spring-boot-starter-webflux` |
| PDF extraction | Apache PDFBox |
| OCR fallback | Tesseract via Tess4J |
| Vision fallback | GPT-4o Vision API |
| Office formats | Apache POI (DOCX, PPTX, XLSX) |
| Tokenizer | JTokkit (OpenAI's CL100K_BASE encoding) |
| Boilerplate reduction | Lombok |
| API docs | SpringDoc OpenAPI (Swagger UI) |
| Frontend | Vanilla HTML/CSS/JS (no build step) |
| Infrastructure | Docker Compose |

---

## Project Structure

```
rag-document-qa/
├── docker-compose.yml                        PostgreSQL + pgvector container
├── frontend/
│   └── index.html                            Single-file web UI
└── backend/
    ├── pom.xml
    └── src/main/java/com/faisal/ragapi/
        ├── RagApiApplication.java            Spring Boot entry point
        ├── config/
        │   ├── WebConfig.java                CORS configuration
        │   └── FloatArrayToVectorConverter.java  JPA converter: float[] ↔ pgvector
        ├── controller/
        │   ├── DocumentController.java       Upload, list, delete endpoints
        │   └── QueryController.java          Query + SSE streaming endpoints
        ├── service/
        │   ├── IngestionService.java         Orchestrates the full ingestion pipeline
        │   ├── TextChunker.java              Token-aware sliding window chunking
        │   ├── PromptBuilder.java            Assembles the grounding prompt
        │   ├── RAGService.java               Embed → retrieve → generate
        │   └── extraction/
        │       ├── DocumentHandler.java      Interface for all extractors
        │       ├── DocumentRouter.java       Picks the right handler by file type
        │       ├── PdfDocumentHandler.java   3-strategy PDF pipeline
        │       ├── PDFBoxExtractor.java      Digital text extraction
        │       ├── TesseractExtractor.java   OCR for scanned pages
        │       ├── VisionExtractor.java      GPT-4o Vision as last resort
        │       ├── DocxDocumentHandler.java  Apache POI for Word
        │       ├── PptxDocumentHandler.java  Apache POI for PowerPoint
        │       ├── XlsxDocumentHandler.java  Apache POI for Excel
        │       ├── PlainTextDocumentHandler  TXT, MD, CSV
        │       ├── ImageDocumentHandler.java JPG, PNG, etc. via Vision
        │       └── PageExtractionResult.java Record: pageNum + text
        ├── model/
        │   ├── Document.java                 JPA entity for documents table
        │   ├── Chunk.java                    JPA entity for document_chunks table
        │   ├── DocumentStatus.java           Enum: PROCESSING, READY, FAILED
        │   └── ScoredChunk.java              Record carrying chunk + similarity score
        ├── repository/
        │   ├── DocumentRepository.java       JPA repository for documents
        │   └── ChunkRepository.java          JPA + native pgvector queries
        ├── dto/
        │   ├── QueryRequest.java             Request body: { question }
        │   ├── QueryResponse.java            Response: answer + sources + confidence
        │   └── DocumentResponse.java         Response: document metadata
        └── exception/
            └── GlobalExceptionHandler.java   Maps exceptions to HTTP responses
```

---

## Database Design

Two tables managed by Flyway migration `V1__init.sql`.

### `documents` table

Tracks every uploaded file and its ingestion state.

```sql
CREATE TABLE documents (
    id             UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    filename       VARCHAR(255) NOT NULL,   -- sanitized storage name (UUID prefix)
    original_name  VARCHAR(255) NOT NULL,   -- original filename from the upload
    file_size      BIGINT,
    total_chunks   INT          DEFAULT 0,  -- set after ingestion completes
    status         VARCHAR(20)  DEFAULT 'PROCESSING'
                   CHECK (status IN ('PROCESSING', 'READY', 'FAILED')),
    error_message  TEXT,                    -- populated on FAILED
    created_at     TIMESTAMP    DEFAULT NOW(),
    updated_at     TIMESTAMP    DEFAULT NOW()
);
```

The `status` lifecycle is:
```
PROCESSING  →  READY    (ingestion succeeded)
           →  FAILED   (any exception during ingestion)
```

### `document_chunks` table

Stores every text chunk with its embedding vector.

```sql
CREATE TABLE document_chunks (
    id           UUID      PRIMARY KEY DEFAULT uuid_generate_v4(),
    document_id  UUID      NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    chunk_index  INT       NOT NULL,    -- global sequential index within the document
    page_number  INT,                   -- source page (1-based)
    chunk_text   TEXT      NOT NULL,    -- the actual text content
    token_count  INT,                   -- OpenAI token count
    embedding    vector(1536),          -- text-embedding-3-small output
    created_at   TIMESTAMP DEFAULT NOW()
);
```

The `ON DELETE CASCADE` means deleting a document automatically deletes all its chunks — no manual cleanup needed.

### Indexes

```sql
-- IVFFlat approximate nearest-neighbor index for vector similarity search.
-- Clusters vectors into 100 groups at build time.
-- At query time, only searches the nearest cluster(s) instead of all rows.
CREATE INDEX idx_chunks_embedding
    ON document_chunks USING ivfflat (embedding vector_cosine_ops)
    WITH (lists = 100);

-- Composite B-tree index for fast per-document chunk lookups.
CREATE INDEX idx_chunks_doc_id
    ON document_chunks (document_id, chunk_index);
```

**How IVFFlat works:** At index build time, k-means clustering groups all vectors into 100 clusters, each with a centroid. At query time, pgvector compares the query vector against all 100 centroids (cheap), identifies the nearest cluster(s), and searches only those — instead of scanning every row. This trades a small amount of recall for a large speed improvement at scale.

### Auto-update trigger

```sql
CREATE OR REPLACE FUNCTION update_updated_at()
RETURNS TRIGGER AS $$
BEGIN NEW.updated_at = NOW(); RETURN NEW; END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_documents_updated_at
    BEFORE UPDATE ON documents
    FOR EACH ROW EXECUTE FUNCTION update_updated_at();
```

Keeps `updated_at` accurate regardless of what code touches the row.

---

## Architecture Overview

```
┌──────────────────────────────────────────────────────────┐
│                        BROWSER                           │
│  Drop files → Upload button → Polling → Q&A input       │
│  fetch() + ReadableStream for SSE token rendering        │
└────────────────────┬─────────────────────────────────────┘
                     │ HTTP
┌────────────────────▼─────────────────────────────────────┐
│                   SPRING BOOT API                        │
│                                                          │
│  DocumentController    QueryController                   │
│       │                      │                           │
│  IngestionService        RAGService                      │
│       │                      │                           │
│  DocumentRouter          PromptBuilder                   │
│  TextChunker             chatModel.stream()              │
│  EmbeddingModel          EmbeddingModel                  │
└────────┬─────────────────────┬────────────────────────── ┘
         │ JPA                 │ pgvector native SQL
┌────────▼─────────────────────▼────────────────────────── ┐
│              PostgreSQL + pgvector                       │
│   documents table          document_chunks table         │
│   (metadata + status)      (text + vector(1536))         │
└──────────────────────────────────────────────────────────┘
         │
┌────────▼──────────────────────────────────────────────── ┐
│              OpenAI API                                  │
│   text-embedding-3-small    GPT-4o (chat + vision)       │
└──────────────────────────────────────────────────────────┘
```

---

## Flow 1 — Document Ingestion

This flow runs when a user uploads a file. The backend returns immediately with a `documentId` and processes everything asynchronously.

### Step 1 — HTTP Upload

`POST /api/documents/upload` with `multipart/form-data`.

`DocumentController` calls `IngestionService.uploadDocument()`:

```java
// 1. Validate file type and size (max 50MB)
validateFile(file);

// 2. Persist a PROCESSING record immediately
Document doc = Document.builder()
    .originalName(file.getOriginalFilename())
    .filename(UUID.randomUUID() + "_" + file.getOriginalFilename())
    .status(DocumentStatus.PROCESSING)
    .build();
documentRepository.save(doc);

// 3. Read bytes BEFORE returning — the multipart stream closes after the method returns
byte[] bytes = file.getBytes();

// 4. Fire async pipeline and return 202 Accepted immediately
ingestAsync(doc.getId(), bytes, filename, mimeType);
return doc;  // documentId returned to client
```

The `@Async` annotation runs `ingestAsync` on a Spring-managed thread pool. The HTTP response is `202 Accepted` — the document is saved but not yet processed.

### Step 2 — Frontend Polls for Status

The frontend starts polling `GET /api/documents/{id}` every 2 seconds and reads the `status` field:
- `PROCESSING` → keep polling, show spinner
- `READY` → stop polling, enable Q&A
- `FAILED` → stop polling, show error message

### Step 3 — Text Extraction

`DocumentRouter.route()` inspects the filename extension and delegates to the appropriate `DocumentHandler` implementation:

| Extension | Handler | Library |
|---|---|---|
| `.pdf` | `PdfDocumentHandler` | PDFBox + Tesseract + GPT-4o Vision |
| `.docx` | `DocxDocumentHandler` | Apache POI XWPFDocument |
| `.pptx` | `PptxDocumentHandler` | Apache POI XMLSlideShow |
| `.xlsx` | `XlsxDocumentHandler` | Apache POI XSSFWorkbook |
| `.txt` / `.md` / `.csv` | `PlainTextDocumentHandler` | Java `new String(bytes, UTF-8)` |
| `.jpg` / `.png` / etc. | `ImageDocumentHandler` | GPT-4o Vision |

Every handler returns `List<PageExtractionResult>`, a record containing `(int pageNum, String text)` for each page.

**PDF waterfall pipeline** (`PdfDocumentHandler`):

For each page, it tries three strategies in order:

```
1. PDFBoxExtractor
   Parses digital text layer using PDFBox.
   Fast and accurate for any PDF with selectable text.
   Skips if result has fewer than minTextLength characters.
        ↓ if page is a scanned image (no digital text)

2. TesseractExtractor
   Renders the page to a BufferedImage at configurable DPI (default 150).
   Runs Tesseract OCR on the image.
   Skips if result is still too short.
        ↓ if OCR also fails (complex diagram, handwriting, etc.)

3. VisionExtractor
   Encodes the page image as base64.
   Sends to GPT-4o Vision with the prompt:
   "Extract and transcribe all text visible in this document page."
   Always produces some output.
```

This ensures no page is ever silently skipped — even pages that are pure images or complex diagrams get some extracted content.

### Step 4 — Chunking

`TextChunker` splits each page's text into overlapping chunks using a sliding window.

**Why chunk?**
- Embedding a 10,000-word document as a single vector loses all granularity
- Embeddings have a token input limit
- Small chunks allow retrieval of precisely relevant passages rather than entire pages

**How it works:**

```java
// Uses JTokkit — OpenAI's exact tokenizer (CL100K_BASE encoding)
// Same tokenizer GPT-4o uses, so token counts are accurate

String[] sentences = text.split("(?<=[.!?])\\s+");  // split on sentence boundaries

for (String sentence : sentences) {
    if (currentTokens + sentenceTokens > chunkSize && currentTokens > 0) {
        chunks.add(current.toString());   // flush current chunk

        // Carry over the last `chunkOverlap` tokens into the next chunk
        String overlap = extractOverlap(current.toString());
        current = new StringBuilder(overlap);
    }
    current.append(sentence);
}
```

Default settings: `chunkSize=500` tokens, `chunkOverlap=50` tokens.

**Why overlap?** If a key sentence falls at the boundary between chunk 3 and chunk 4, with no overlap it would be split in half and neither chunk would represent it completely. The 50-token overlap ensures every sentence appears fully in at least one chunk.

Each chunk carries its `chunkIndex` (global sequential number) and `pageNumber` so you can always trace it back to an exact location in the source document.

### Step 5 — Embedding

Each chunk text is sent to OpenAI's `text-embedding-3-small` model:

```java
float[] vector = embeddingModel.embed(chunkText);
// Returns float[1536]
```

The embedding model converts text into a 1536-dimensional vector where semantically similar text produces geometrically close vectors. This is what enables meaning-based search rather than keyword matching — a question about "payment terms" will match a chunk saying "invoice due in 30 days" even with no shared words.

### Step 6 — Persist to PostgreSQL

Each chunk becomes a row in `document_chunks`. The `float[]` embedding is stored in the pgvector `vector(1536)` column via a JPA attribute converter (`FloatArrayToVectorConverter`) that serializes `[f1,f2,...,f1536]` into pgvector's wire format.

```java
chunkRepository.saveAll(chunks);  // batch insert

// Mark document READY
doc.setTotalChunks(chunks.size());
doc.setStatus(DocumentStatus.READY);
documentRepository.save(doc);
```

If any step throws an exception, the catch block sets `status = FAILED` and stores the error message, so the frontend can display it.

---

## Flow 2 — Query & Streaming

This flow runs when a user asks a question. It uses Server-Sent Events to stream tokens to the browser in real time.

### Step 1 — HTTP Request

`POST /api/documents/{documentId}/query/stream`
Body: `{ "question": "What are the payment terms?" }`

For cross-document search:
`POST /api/documents/query/stream`

### Step 2 — Validate Document

`RAGService` loads the `Document` entity and checks `status == READY`. If the document is still processing or failed, it throws `IllegalStateException` immediately.

### Step 3 — Embed the Question

```java
float[] questionVector = embeddingModel.embed(question);
String vectorString = toVectorString(questionVector);
// Converts to pgvector format: "[0.02312,-0.08471,...]"
```

This is critical: the question must be embedded with the **same model** used to embed the chunks. Both live in the same 1536-dimensional vector space, so distances between them are meaningful.

### Step 4 — Vector Similarity Search

`ChunkRepository` runs a native SQL query:

```sql
SELECT c.id, c.document_id, c.chunk_index, c.page_number,
       c.chunk_text, c.token_count, c.embedding, c.created_at,
       1 - (c.embedding <=> CAST(:queryEmbedding AS vector)) AS similarity
FROM   document_chunks c
WHERE  c.document_id = :documentId
  AND  1 - (c.embedding <=> CAST(:queryEmbedding AS vector)) >= :minSimilarity
ORDER  BY c.embedding <=> CAST(:queryEmbedding AS vector)
LIMIT  :topK
```

- `<=>` is pgvector's cosine distance operator (0 = identical, 2 = opposite)
- `1 - distance` converts it to cosine similarity (1 = identical, 0 = unrelated)
- `CAST(:queryEmbedding AS vector)` is required because Spring Data passes the parameter as a String
- The IVFFlat index is used automatically for the ORDER BY — no brute-force scan

**Cross-document variant** removes the `WHERE c.document_id` filter and adds a JOIN:

```sql
FROM   document_chunks c
JOIN   documents d ON c.document_id = d.id
WHERE  d.status = 'READY'
```

Results are mapped to `ScoredChunk` records carrying `chunkText`, `pageNumber`, `similarity`, `documentId`, and `documentName`.

### Step 5 — Build the Grounding Prompt

`PromptBuilder` assembles a two-part prompt:

**System message** (role and strict rules):
```
You are a precise and helpful document analyst.

RULES:
1. Answer using ONLY the provided context chunks below.
2. If the context contains no relevant information, respond with:
   "The document does not contain information about this topic."
3. Cite sources inline using [Chunk N] notation.
4. Be concise and factual. Do not speculate beyond what the context implies.
```

**User message** (context + question):
```
─── CONTEXT CHUNKS ───
[Chunk 12 | Page 4 | Document: contract.pdf | Similarity: 0.89]
Payment is due within 30 days of invoice date. Late payments
incur a 2% monthly interest charge...

[Chunk 7 | Page 2 | Document: contract.pdf | Similarity: 0.84]
The vendor may suspend services for invoices overdue by 60+ days...

─── USER QUESTION ───
What are the payment terms?
```

Separating the system and user messages matters — GPT-4o treats system messages as high-priority instructions and user messages as the content to reason about.

### Step 6 — Stream from GPT-4o

Instead of `chatModel.call()` which waits for the complete response, streaming uses:

```java
Flux<String> tokens = chatModel.stream(prompt)
    .mapNotNull(cr -> cr.getResult() != null
        ? cr.getResult().getOutput().getText() : null)
    .filter(text -> !text.isEmpty());
```

`chatModel.stream()` returns a `Flux<ChatResponse>` — a Project Reactor reactive stream that emits one object per token as GPT-4o generates them. Each `ChatResponse` is mapped to its text content. The result is a `Flux<String>` emitting individual tokens like `"Payment"`, `" terms"`, `" require"`, `"..."`.

### Step 7 — Server-Sent Events

`QueryController` wraps the token stream as SSE:

```java
// Token events — one per LLM output token
Flux<ServerSentEvent<String>> tokenEvents = result.tokens()
    .map(token -> ServerSentEvent.<String>builder()
        .event("token")
        .data(token)
        .build());

// Final sources event — emitted once after all tokens
String sourcesJson = objectMapper.writeValueAsString(
    new SourcesPayload(result.sources(), result.confidence()));
Flux<ServerSentEvent<String>> sourcesEvent = Flux.just(
    ServerSentEvent.<String>builder()
        .event("sources")
        .data(sourcesJson)
        .build());

return tokenEvents.concatWith(sourcesEvent);
```

The wire format over HTTP looks like:

```
event:token
data:Payment

event:token
data: terms

event:token
data: require

... (hundreds more tokens)

event:sources
data:{"sources":[{"chunkIndex":12,"pageNumber":4,"text":"...","similarity":0.89,"documentName":"contract.pdf"}],"confidence":0.865}
```

**Why `ServerSentEvent` instead of `Flux<String>`?**
Tomcat (the underlying HTTP server) buffers response writes into an 8KB buffer and only flushes when the buffer fills or the stream ends. With `Flux<String>`, all tokens accumulate in that buffer and arrive at the browser at once. `ServerSentEvent` routes through Spring's `ServerSentEventHttpMessageWriter` which calls `response.flushBuffer()` after every event — bypassing Tomcat's buffer entirely so tokens reach the browser immediately.

### Step 8 — Frontend Rendering

The browser uses `fetch()` with `ReadableStream` (not `EventSource` — that only supports GET):

```javascript
const res = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ question: q })
});

const reader = res.body.getReader();
const decoder = new TextDecoder();
let buffer = '';

while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });

    // SSE events are separated by \n\n
    const parts = buffer.split('\n\n');
    buffer = parts.pop();  // keep incomplete trailing chunk

    for (const part of parts) {
        const eventType = (lines.find(l => l.startsWith('event:')) || '').slice(6).trim();
        const data = lines.find(l => l.startsWith('data:')).slice(5);

        if (eventType === 'sources') {
            renderSources(wrapper, JSON.parse(data));  // citation chips
        } else {
            bubble.textContent += data;  // append token to answer bubble
        }
    }
}
```

The buffer handles partial network chunks — a single `read()` call may deliver half an SSE event, so unparsed remainder is kept in `buffer` and prepended to the next read.

**Confidence score:** Computed as the average cosine similarity of all retrieved chunks. A confidence of 0.85 means the retrieved context was highly relevant to the question.

---

## API Reference

### Document Management

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/documents/upload` | Upload a document (multipart/form-data, field: `file`) |
| `GET` | `/api/documents` | List all documents, ordered by upload time desc |
| `GET` | `/api/documents/{id}` | Get document details and status |
| `DELETE` | `/api/documents/{id}` | Delete a document and all its chunks |
| `DELETE` | `/api/documents` | Delete everything |

**Upload response:**
```json
{
  "documentId": "3f8a2c1d-...",
  "originalName": "contract.pdf",
  "status": "PROCESSING",
  "totalChunks": 0,
  "createdAt": "2025-03-15T10:00:00"
}
```

**Status polling response (when READY):**
```json
{
  "documentId": "3f8a2c1d-...",
  "originalName": "contract.pdf",
  "status": "READY",
  "totalChunks": 47,
  "createdAt": "2025-03-15T10:00:00"
}
```

### Querying

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/documents/{id}/query` | Blocking query for a single document |
| `POST` | `/api/documents/{id}/query/stream` | SSE streaming query for a single document |
| `POST` | `/api/documents/query` | Blocking query across all documents |
| `POST` | `/api/documents/query/stream` | SSE streaming query across all documents |

**Request body (all query endpoints):**
```json
{ "question": "What are the payment terms?" }
```

**Blocking response:**
```json
{
  "answer": "Payment is due within 30 days of the invoice date [Chunk 12].",
  "confidence": 0.87,
  "sources": [
    {
      "chunkIndex": 12,
      "pageNumber": 4,
      "text": "Payment is due within 30 days...",
      "similarity": 0.89,
      "documentId": "3f8a2c1d-...",
      "documentName": "contract.pdf"
    }
  ]
}
```

**Streaming response** (SSE, `Content-Type: text/event-stream`):
```
event:token
data:Payment

event:token
data: is due within

...

event:sources
data:{"sources":[...],"confidence":0.87}
```

Swagger UI available at: `http://localhost:8080/swagger-ui.html`

---

## Configuration

All tuning parameters in `backend/src/main/resources/application.properties`:

| Property | Default | Description |
|---|---|---|
| `rag.chunking.chunk-size` | `500` | Maximum tokens per chunk |
| `rag.chunking.chunk-overlap` | `50` | Overlap tokens between consecutive chunks |
| `rag.retrieval.top-k` | `5` | Number of chunks retrieved per query |
| `rag.retrieval.min-similarity` | `0.0` | Minimum cosine similarity threshold (0.0 = no filter) |
| `rag.retrieval.max-context-tokens` | `3000` | Max total tokens injected into the LLM prompt |
| `rag.extraction.min-text-length` | `50` | Min characters for a page extraction to be accepted |
| `rag.extraction.pdf.render-dpi` | `150` | DPI for rendering PDF pages for OCR/Vision |
| `spring.ai.openai.chat.options.model` | `gpt-4o` | LLM model |
| `spring.ai.openai.embedding.options.model` | `text-embedding-3-small` | Embedding model |

Environment variables (set in `backend/.env`):
```
OPENAI_API_KEY=sk-...
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/ragdb
SPRING_DATASOURCE_USERNAME=raguser
SPRING_DATASOURCE_PASSWORD=ragpass
```

---

## Running Locally

**Prerequisites:** Java 21+, Docker Desktop, OpenAI API key.
Tesseract is optional — only needed as fallback for scanned PDFs.
macOS: `brew install tesseract` | Linux: `apt install tesseract-ocr`

```bash
# 1. Start PostgreSQL with pgvector
docker compose up -d

# 2. Run the backend (loads .env automatically via spring-dotenv)
cd backend
mvn spring-boot:run

# 3. Open the frontend (no build step needed)
open frontend/index.html
# Or: serve it with any static file server
```

The backend starts on `http://localhost:8080`.
Flyway runs `V1__init.sql` on startup — no manual schema setup needed.

---

## Key Design Decisions

### Async ingestion with immediate 202 response
Document processing can take 10–60 seconds for large files (especially PDFs requiring OCR). Running it synchronously would time out HTTP clients. Instead the controller returns `202 Accepted` with the `documentId` instantly, and the frontend polls for completion. The multipart byte array is read before the async call because the `MultipartFile` input stream closes when the HTTP request thread returns.

### Strategy pattern for document extraction
Each file type has its own handler behind a `DocumentHandler` interface. `DocumentRouter` picks the right one at runtime based on extension. Adding support for a new file type (e.g. `.epub`) means adding one new class and registering it in the router — no changes to `IngestionService`.

### PDF 3-strategy waterfall
A single extraction strategy is insufficient for real-world PDFs:
- Digital PDFs → PDFBox (fast, accurate)
- Scanned PDFs → Tesseract OCR (handles image-only pages)
- Complex diagrams or handwriting → GPT-4o Vision (semantic description)

Each strategy is tried in order; the first that produces enough text wins.

### Token-aware chunking with JTokkit
Character-based or word-based splitting produces inconsistent chunk sizes relative to what the embedding model actually sees. JTokkit uses the exact same CL100K_BASE tokenizer as OpenAI's models, so `chunkSize=500` means exactly 500 tokens — the same 500 tokens the embedding model will process.

### Native SQL for vector search
Spring Data JPA cannot generate pgvector-specific SQL (`<=>` operator, `CAST AS vector`). Native queries are used in `ChunkRepository` — the trade-off is that the SQL is less portable, but pgvector support is the reason PostgreSQL was chosen in the first place.

### SSE over WebSocket
Server-Sent Events are unidirectional (server to client), which is exactly what token streaming requires. SSE is simpler than WebSocket (no handshake protocol, works over plain HTTP/1.1, auto-reconnects), and the browser's `fetch` API with `ReadableStream` handles it without any library.

### `Flux<ServerSentEvent>` vs `Flux<String>`
Returning `Flux<String>` from a Spring MVC controller would still buffer through Tomcat's 8KB response buffer — all tokens accumulate and flush at the end, defeating streaming. `Flux<ServerSentEvent<String>>` routes through Spring's `ServerSentEventHttpMessageWriter` which calls `flush()` after every event, bypassing the buffer.

### Cross-document search without schema changes
The `document_chunks` table already has a `document_id` foreign key. Cross-document search is implemented purely in SQL: removing the `WHERE document_id = :id` filter and adding a JOIN with the `documents` table to get `original_name` for attribution. No schema migration needed.
