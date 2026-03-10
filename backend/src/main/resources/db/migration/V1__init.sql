-- Enable required extensions
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- Documents table: tracks uploaded PDFs
CREATE TABLE IF NOT EXISTS documents (
    id             UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    filename       VARCHAR(255) NOT NULL,
    original_name  VARCHAR(255) NOT NULL,
    file_size      BIGINT,
    total_chunks   INT          DEFAULT 0,
    status         VARCHAR(20)  DEFAULT 'PROCESSING'
                   CHECK (status IN ('PROCESSING','READY','FAILED')),
    error_message  TEXT,
    created_at     TIMESTAMP    DEFAULT NOW(),
    updated_at     TIMESTAMP    DEFAULT NOW()
);

-- Chunks table: stores text + embedding vector per chunk
CREATE TABLE IF NOT EXISTS document_chunks (
    id           UUID      PRIMARY KEY DEFAULT uuid_generate_v4(),
    document_id  UUID      NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    chunk_index  INT       NOT NULL,
    page_number  INT,
    chunk_text   TEXT      NOT NULL,
    token_count  INT,
    embedding    vector(1536), -- text-embedding-3-small dimensions
    created_at   TIMESTAMP DEFAULT NOW()
);

-- IVFFlat index for fast approximate cosine similarity search
-- 'lists' should be ~ sqrt(total_rows). Start with 100.
CREATE INDEX IF NOT EXISTS idx_chunks_embedding
    ON document_chunks USING ivfflat (embedding vector_cosine_ops)
    WITH (lists = 100);

-- Composite index for document-scoped queries
CREATE INDEX IF NOT EXISTS idx_chunks_doc_id
    ON document_chunks (document_id, chunk_index);

-- Trigger: auto-update updated_at on documents
CREATE OR REPLACE FUNCTION update_updated_at()
RETURNS TRIGGER AS $$
BEGIN NEW.updated_at = NOW(); RETURN NEW; END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_documents_updated_at
    BEFORE UPDATE ON documents
    FOR EACH ROW EXECUTE FUNCTION update_updated_at();
