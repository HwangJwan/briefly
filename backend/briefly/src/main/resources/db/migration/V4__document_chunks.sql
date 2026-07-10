-- 업로드 확정 후 인덱싱 상태가 추가된다.
ALTER TABLE documents DROP CONSTRAINT documents_status_check;
ALTER TABLE documents ADD CONSTRAINT documents_status_check
    CHECK (status IN ('PENDING', 'UPLOADED', 'INDEXING', 'INDEXED', 'FAILED'));

CREATE TABLE document_chunks (
    id          BIGSERIAL PRIMARY KEY,
    document_id BIGINT       NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    -- documents 를 조인하면 알 수 있지만, 벡터 검색에서 '선필터'로 쓰려면
    -- 이 테이블이 team_id 를 직접 갖고 있어야 한다. 이 프로젝트 최대 유출 지점.
    team_id     BIGINT       NOT NULL REFERENCES teams(id),
    chunk_index INT          NOT NULL,
    content     TEXT         NOT NULL,
    embedding   vector(1536) NOT NULL,
    created_at  TIMESTAMP DEFAULT now(),
    CONSTRAINT document_chunks_document_chunk_index_key UNIQUE (document_id, chunk_index)
);

CREATE INDEX idx_document_chunks_team_id ON document_chunks (team_id);

-- HNSW 는 후필터(post-filtering)다. team_id 조건은 인덱스 스캔 '이후'에 적용되므로
-- LIMIT 보다 적게 돌아올 수 있다. 검색 시 hnsw.iterative_scan 을 켠다.
CREATE INDEX idx_document_chunks_embedding ON document_chunks
    USING hnsw (embedding vector_cosine_ops);
