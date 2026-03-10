# RAG Document Q&A

A full-stack application that lets you upload documents, ask natural language questions about them, and get grounded answers powered by OpenAI GPT-4o. Built with Spring Boot 3.3, Spring AI, PostgreSQL + PgVector, and a vanilla JS frontend.

---

## Project Structure

```
rag-document-qa/
├── backend/          Spring Boot REST API
│   ├── src/
│   └── pom.xml
├── frontend/
│   └── index.html    Standalone web UI (no build step)
└── docker-compose.yml
```

---

## Supported File Types

| Format | Extraction Strategy |
|--------|-------------------|
| PDF | PDFBox → Tesseract OCR → GPT-4o-mini Vision (waterfall per page) |
| DOCX | Apache POI (paragraphs + tables) |
| PPTX | Apache POI (per-slide text + tables) |
| XLSX | Apache POI (per-sheet, pipe-separated rows) |
| TXT / MD / CSV | Raw UTF-8 read |
| JPG, PNG, GIF, BMP, TIFF, WEBP | GPT-4o-mini Vision (full image description) |

---

## Architecture

```
File Upload
    │
    ▼
DocumentRouter → picks the right DocumentHandler by extension / MIME type
    │
    ▼
Text Extraction  (PDFBox / POI / Vision — depending on file type)
    │
    ▼
TextChunker  (token-aware sliding window, 500 tokens, 50 overlap)
    │
    ▼
OpenAI text-embedding-3-small  (1536-dim vectors)
    │
    ▼
PostgreSQL + PgVector  (HNSW index, cosine similarity)

Query
    │
    ▼
Embed question → cosine similarity search → top-K chunks
    │
    ▼
PromptBuilder → GPT-4o → grounded answer
```

---

## Prerequisites

- Java 21+
- Docker Desktop
- OpenAI API key
- Tesseract OCR (optional — used as fallback for scanned PDFs)
  - macOS: `brew install tesseract`
  - Linux: `apt install tesseract-ocr`

---

## Quick Start

```bash
# 1. Start PostgreSQL with PgVector
docker compose up -d

# 2. Set environment variables
export OPENAI_API_KEY=sk-your-key-here

# 3. Run the backend
cd backend
mvn spring-boot:run

# 4. Open the frontend
open frontend/index.html
```

The web UI will be available at `frontend/index.html`.
Swagger UI: `http://localhost:8080/swagger-ui.html`

---

## API Reference

**Upload a document**
```bash
curl -X POST http://localhost:8080/api/documents/upload \
  -F "file=@/path/to/document.pdf"
# Returns: { "documentId": "...", "status": "PROCESSING" }
```

**Poll ingestion status**
```bash
curl http://localhost:8080/api/documents/{documentId}
# Poll until "status": "READY"
```

**Ask a question**
```bash
curl -X POST http://localhost:8080/api/documents/{documentId}/query \
  -H "Content-Type: application/json" \
  -d '{"question": "What are the key points?"}'
```

**List all documents**
```bash
curl http://localhost:8080/api/documents
```

**Delete a document**
```bash
curl -X DELETE http://localhost:8080/api/documents/{documentId}
```

**Delete all documents**
```bash
curl -X DELETE http://localhost:8080/api/documents
```

---

## Configuration

All tuning parameters are in `backend/src/main/resources/application.properties`:

| Property | Default | Description |
|----------|---------|-------------|
| `rag.chunking.chunk-size` | 500 | Max tokens per chunk |
| `rag.chunking.chunk-overlap` | 50 | Overlap tokens between chunks |
| `rag.retrieval.top-k` | 15 | Chunks retrieved per query |
| `rag.retrieval.min-similarity` | 0.0 | Minimum cosine similarity threshold |
| `rag.retrieval.max-context-tokens` | 3000 | Max tokens sent to LLM as context |
| `rag.extraction.min-text-length` | 50 | Min chars to accept a page extraction |
| `rag.extraction.pdf.render-dpi` | 150 | DPI for PDF page rendering (OCR/Vision) |
| `rag.extraction.tesseract.datapath` | system default | Path to Tesseract tessdata directory |
| `spring.ai.openai.chat.options.model` | gpt-4o | LLM model for Q&A |
| `spring.ai.openai.embedding.options.model` | text-embedding-3-small | Embedding model |

---

## How It Works

1. **Upload** — The file is saved as a `PROCESSING` record and ingestion runs asynchronously.
2. **Extraction** — `DocumentRouter` picks the right handler. PDFs run a per-page waterfall: PDFBox first (instant for digital PDFs), then Tesseract OCR (for scanned pages), then GPT-4o-mini Vision (last resort for complex diagrams). Other formats use their dedicated handlers.
3. **Chunking** — Text is split into overlapping token-aware chunks using JTokkit (OpenAI's tokenizer).
4. **Embedding** — Each chunk is embedded via `text-embedding-3-small` and stored as a 1536-dim vector.
5. **Query** — The question is embedded the same way, then a cosine similarity search retrieves the top-K most relevant chunks. Those chunks are injected into a grounding prompt that instructs GPT-4o to answer only from the provided context.

