package com.briefly.indexing;

import com.briefly.document.Document;
import com.briefly.document.DocumentRepository;
import com.briefly.document.DocumentStatus;
import com.briefly.storage.StorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Postgres · Redis · MinIO 가 필요하다. {@code @Transactional} 을 쓰지 않는다 —
 * {@link DocumentIndexer} 가 트랜잭션을 스스로 쪼개 커밋하기 때문이다.
 */
@SpringBootTest
class IndexingFlowTest {

    @Autowired
    private DocumentIndexer indexer;

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private StorageService storageService;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<Long> teamsToClean = new java.util.ArrayList<>();
    private final List<String> keysToClean = new java.util.ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        for (Long teamId : teamsToClean) {
            jdbc.update("DELETE FROM document_chunks WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM documents WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM users WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM teams WHERE id = ?", teamId);
        }
        keysToClean.forEach(storageService::delete);
    }

    @Test
    void indexingParsesChunksAndEmbedsTheDocument() {
        Fixture fixture = uploadDocument("회의록입니다. ".repeat(400));
        authenticateAs(fixture.teamId());

        indexer.index(fixture.documentId());

        Document document = documentRepository.findById(fixture.documentId()).orElseThrow();
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.INDEXED);
        assertThat(chunkRepository.countByDocument(fixture.documentId(), fixture.teamId())).isGreaterThan(1);
    }

    @Test
    void reindexingIsIdempotent() {
        Fixture fixture = uploadDocument("반복 인덱싱 테스트. ".repeat(300));
        authenticateAs(fixture.teamId());

        indexer.index(fixture.documentId());
        int first = chunkRepository.countByDocument(fixture.documentId(), fixture.teamId());

        // 이미 INDEXED 이므로 두 번째 호출은 아무 일도 하지 않는다
        indexer.index(fixture.documentId());
        assertThat(chunkRepository.countByDocument(fixture.documentId(), fixture.teamId())).isEqualTo(first);
    }

    @Test
    void indexingFailsWhenTheObjectIsMissing() {
        Fixture fixture = uploadDocument("사라질 파일");
        storageService.delete(fixture.storageKey());
        authenticateAs(fixture.teamId());

        indexer.index(fixture.documentId());

        assertThat(documentRepository.findById(fixture.documentId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.FAILED);
    }

    /**
     * 워커 스레드에 SecurityContext 가 없으면 Hibernate {@code @Filter} 가 teamId 를
     * {@code -1} 로 보고 자기 문서조차 못 찾는다. 조용히 넘어가지 않고 예외가 나야 한다.
     */
    @Test
    void indexingWithoutSecurityContextCannotSeeTheDocument() {
        Fixture fixture = uploadDocument("컨텍스트 없음");
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> indexer.index(fixture.documentId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not visible to current tenant");
    }

    /** 최대 유출 지점. 벡터 검색은 네이티브 SQL이라 @Filter 가 닿지 않는다. */
    @Test
    void vectorSearchNeverCrossesTenantBoundary() {
        Fixture teamA = uploadDocument("A팀 기밀 계약서 조항 검토 내용");
        authenticateAs(teamA.teamId());
        indexer.index(teamA.documentId());

        Fixture teamB = uploadDocument("B팀 회의록 온보딩 이탈률");
        authenticateAs(teamB.teamId());
        indexer.index(teamB.documentId());

        float[] query = embeddingModel.embed("기밀 계약서 조항");

        List<DocumentChunkRepository.Match> asTeamB = chunkRepository.search(teamB.teamId(), query, 6);
        assertThat(asTeamB).isNotEmpty();
        assertThat(asTeamB).allSatisfy(m -> assertThat(m.documentId()).isEqualTo(teamB.documentId()));
        assertThat(asTeamB).noneSatisfy(m -> assertThat(m.content()).contains("기밀"));

        List<DocumentChunkRepository.Match> asTeamA = chunkRepository.search(teamA.teamId(), query, 6);
        assertThat(asTeamA).allSatisfy(m -> assertThat(m.documentId()).isEqualTo(teamA.documentId()));
    }

    /**
     * HNSW 는 후필터라, 내 팀 청크가 전체에서 희소하면 {@code LIMIT} 보다 적게 돌아올 수 있다.
     * {@code hnsw.iterative_scan} 을 켜 두었으니 요청한 만큼 채워져야 한다.
     */
    @Test
    void searchReturnsRequestedCountEvenWhenTenantChunksAreSparse() {
        // 잡음: 다른 팀들이 청크를 잔뜩 만들어 둔다
        for (int i = 0; i < 12; i++) {
            Fixture noise = uploadDocument(("잡음 문서 " + i + " 내용 ").repeat(1500));
            authenticateAs(noise.teamId());
            indexer.index(noise.documentId());
        }

        Fixture mine = uploadDocument("내 팀 문서 ".repeat(2500));
        authenticateAs(mine.teamId());
        indexer.index(mine.documentId());

        int myChunks = chunkRepository.countByDocument(mine.documentId(), mine.teamId());
        assertThat(myChunks).isGreaterThanOrEqualTo(6);

        List<DocumentChunkRepository.Match> matches =
                chunkRepository.search(mine.teamId(), embeddingModel.embed("전혀 관련 없는 질의어"), 6);

        assertThat(matches).hasSize(6);
        assertThat(matches).allSatisfy(m -> assertThat(m.documentId()).isEqualTo(mine.documentId()));
    }

    // --- helpers ---

    private static void authenticateAs(long teamId) {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "HS256").subject("1").claim("teamId", teamId).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    /** 팀·유저·문서를 만들고 실제 바이트를 MinIO 에 올린다. */
    private Fixture uploadDocument(String content) {
        long teamId = jdbc.queryForObject(
                "INSERT INTO teams (name) VALUES ('Indexing') RETURNING id", Long.class);
        teamsToClean.add(teamId);

        long userId = jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, team_id, role)
                VALUES (?, 'x', ?, 'OWNER') RETURNING id
                """, Long.class, "idx-" + UUID.randomUUID() + "@briefly.test", teamId);

        String storageKey = "teams/%d/%s".formatted(teamId, UUID.randomUUID());
        keysToClean.add(storageKey);
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        putObject(storageKey, bytes);

        long documentId = jdbc.queryForObject("""
                INSERT INTO documents (team_id, uploader_id, filename, storage_key,
                                       content_type, size_bytes, status)
                VALUES (?, ?, 'note.txt', ?, 'text/plain', ?, 'UPLOADED') RETURNING id
                """, Long.class, teamId, userId, storageKey, bytes.length);

        return new Fixture(teamId, documentId, storageKey);
    }

    private void putObject(String storageKey, byte[] bytes) {
        // StorageService 는 presigned PUT 만 제공한다. 테스트는 그 URL 로 직접 올린다.
        try {
            String url = storageService.presignUpload(storageKey, "text/plain");
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                    .header("Content-Type", "text/plain")
                    .PUT(java.net.http.HttpRequest.BodyPublishers.ofByteArray(bytes))
                    .build();
            int status = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
            assertThat(status).isEqualTo(200);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to seed object", e);
        }
    }

    private record Fixture(long teamId, long documentId, String storageKey) {
    }
}
