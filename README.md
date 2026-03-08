# RAG-Powered Document Q&A API

A production-patterned REST API that lets you upload PDF documents and ask natural language questions about them. Built with Spring Boot 3.3, Spring AI, PostgreSQL + PgVector, and OpenAI GPT-4o. Documents are parsed, chunked, and embedded into a vector store; queries are answered by retrieving the most relevant chunks and grounding GPT-4o on that context only.

## Architecture

```
PDF Upload
    │
    ▼
IngestionService ──► PDFBox (text extraction per page)
    │
    ▼
TextChunker (token-aware sliding window, 500 tokens, 50 overlap)
    │
    ▼
OpenAI text-embedding-3-small (1536-dim vectors)
    │
    ▼
PostgreSQL + PgVector (document_chunks table, HNSW index)

Query
    │
    ▼
RAGService ──► Embed question ──► Cosine similarity search (top-5 chunks)
    │
    ▼
PromptBuilder (system prompt + context chunks + question)
    │
    ▼
OpenAI GPT-4o ──► Answer with [Chunk N] citations
```

## Prerequisites

- Java 21+
- Docker Desktop
- OpenAI API key

## Quick Start

```bash
# 1. Set your API key
echo "OPENAI_API_KEY=sk-your-key-here" > .env

# 2. Start PostgreSQL with PgVector
docker compose up -d

# 3. Build and run
./mvnw spring-boot:run
```

Swagger UI: http://localhost:8080/swagger-ui.html

## API Reference

**Upload a PDF**
```bash
curl -X POST http://localhost:8080/api/documents/upload \
  -F "file=@/path/to/document.pdf"
```

**Check ingestion status**
```bash
curl http://localhost:8080/api/documents/{documentId}
# Poll until "status": "READY"
```

**Query the document**
```bash
curl -X POST http://localhost:8080/api/documents/{documentId}/query \
  -H "Content-Type: application/json" \
  -d '{"question": "What are the payment terms?"}'
```

**List all documents**
```bash
curl http://localhost:8080/api/documents
```

**Delete a document**
```bash
curl -X DELETE http://localhost:8080/api/documents/{documentId}
```

## Configuration

| Property | Default | Description |
|---|---|---|
| `rag.chunking.chunk-size` | 500 | Max tokens per chunk |
| `rag.chunking.chunk-overlap` | 50 | Overlap tokens between chunks |
| `rag.retrieval.top-k` | 5 | Chunks retrieved per query |
| `rag.retrieval.min-similarity` | 0.70 | Minimum cosine similarity threshold |
| `rag.retrieval.max-context-tokens` | 3000 | Max tokens sent to LLM as context |

## How It Works

When a PDF is uploaded, the API extracts text page-by-page using Apache PDFBox, then splits it into overlapping token-aware chunks using JTokkit (the same tokenizer OpenAI uses). Each chunk is embedded via OpenAI's `text-embedding-3-small` model and stored as a 1536-dimensional vector in PostgreSQL using the PgVector extension. When a question is asked, the question is embedded the same way, and a cosine similarity search retrieves the top-K most relevant chunks. Those chunks are injected into a grounding prompt that strictly instructs GPT-4o to answer only from the provided context, preventing hallucination. The answer is returned with source citations and a confidence score.

## Known Limitations & Future Improvements

- **PDF only**: DOCX, TXT, and HTML are not yet supported
- **No streaming**: Responses are returned in full; SSE streaming not implemented
- **Single-document queries**: Cross-document search is not supported
- **No auth**: No API key or JWT authentication — add Spring Security before deploying publicly
- **Sync embedding**: Chunks are embedded one-by-one; batching would improve ingestion speed
- **No re-indexing**: Updating a document requires delete + re-upload
