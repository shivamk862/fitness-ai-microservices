-- src/main/resources/schema.sql

-- Enable the necessary PostgreSQL extensions
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- Create the table to store vector embeddings and metadata
CREATE TABLE IF NOT EXISTS vector_store (
    id uuid DEFAULT uuid_generate_v4() PRIMARY KEY,
    content TEXT,
    metadata JSONB,
    embedding vector(1536)   -- ✅ match downscaled dimension
);

-- Create a performance index for fast vector similarity searches
CREATE INDEX IF NOT EXISTS vector_store_hnsw_idx
ON vector_store
USING HNSW (embedding vector_cosine_ops);
