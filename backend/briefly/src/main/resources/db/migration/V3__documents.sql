CREATE TABLE documents (
    id           BIGSERIAL PRIMARY KEY,
    team_id      BIGINT       NOT NULL REFERENCES teams(id),
    uploader_id  BIGINT       NOT NULL REFERENCES users(id),
    filename     VARCHAR(255) NOT NULL,
    storage_key  VARCHAR(512) NOT NULL UNIQUE,
    content_type VARCHAR(128) NOT NULL,
    size_bytes   BIGINT       NOT NULL,
    status       VARCHAR(20)  NOT NULL,
    created_at   TIMESTAMP DEFAULT now(),
    CONSTRAINT documents_status_check CHECK (status IN ('PENDING', 'UPLOADED', 'FAILED'))
);

-- 모든 조회가 team_id 로 선필터된다. 멀티테넌시의 기본 접근 경로.
CREATE INDEX idx_documents_team_id ON documents (team_id);
