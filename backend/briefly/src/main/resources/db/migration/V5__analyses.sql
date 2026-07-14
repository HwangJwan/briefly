-- 회의록 분석 결과. 한 문서를 여러 번 분석할 수 있으므로 이력으로 쌓인다.
CREATE TABLE analyses (
    id          BIGSERIAL   PRIMARY KEY,
    document_id BIGINT      NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    -- documents 를 조인하면 알 수 있지만, 모든 테넌트 테이블은 team_id 를 직접 갖는다.
    -- 조회를 team_id 로 선필터하는 게 이 프로젝트의 기본 접근 경로다.
    team_id     BIGINT      NOT NULL REFERENCES teams(id),
    type        VARCHAR(20) NOT NULL,
    -- 모델 원본 결과(요약 + 액션아이템)를 그대로 보관한다. action_items 는 이 중
    -- 액션아이템을 협업용으로 정규화한 사본이다.
    result      JSONB       NOT NULL,
    created_at  TIMESTAMP   DEFAULT now(),
    CONSTRAINT analyses_type_check CHECK (type IN ('MEETING'))
);

CREATE INDEX idx_analyses_team_id ON analyses (team_id);
CREATE INDEX idx_analyses_document_id ON analyses (document_id);

-- 분석에서 추출한 할 일. 담당자 지정·상태 관리는 후순위지만, 추출·저장은 지금 한다.
CREATE TABLE action_items (
    id          BIGSERIAL    PRIMARY KEY,
    analysis_id BIGINT       NOT NULL REFERENCES analyses(id) ON DELETE CASCADE,
    team_id     BIGINT       NOT NULL REFERENCES teams(id),
    content     TEXT         NOT NULL,
    assignee    VARCHAR(255),
    status      VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    created_at  TIMESTAMP    DEFAULT now(),
    CONSTRAINT action_items_status_check CHECK (status IN ('OPEN', 'DONE'))
);

CREATE INDEX idx_action_items_team_id ON action_items (team_id);
CREATE INDEX idx_action_items_analysis_id ON action_items (analysis_id);
