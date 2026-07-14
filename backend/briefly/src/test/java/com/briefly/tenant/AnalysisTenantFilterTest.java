package com.briefly.tenant;

import com.briefly.analysis.Analysis;
import com.briefly.analysis.AnalysisRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code Analysis} 는 {@code Document} 에 선언된 공유 {@code @FilterDef}(autoEnabled +
 * applyToLoadByKey)를 이름으로 참조만 한다. 그 옵션들이 <strong>신규 엔티티까지 실제로
 * 미치는지</strong>는 가정이 아니라 확인해야 한다 — Document 는 변이 테스트로 확인했지만
 * Analysis 는 무방비였다. 서비스가 명시적 {@code team_id} 쿼리만 쓴다 해도, JpaRepository 가
 * 상속해 노출하는 {@code findById(Long)} 가 필터를 건너뛰면 미래의 오용이 곧 유출이다.
 */
@SpringBootTest
@Transactional
class AnalysisTenantFilterTest {

    @Autowired
    private AnalysisRepository analysisRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private long teamA;
    private long teamB;
    private long analysisA;
    private long analysisB;

    @BeforeEach
    void seedTwoTeams() {
        teamA = insertTeam("Team A");
        teamB = insertTeam("Team B");
        analysisA = insertAnalysis(teamA);
        analysisB = insertAnalysis(teamB);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    /** 이게 통과해야 나머지가 의미를 갖는다 — 필터가 과하게 막지 않는다. */
    @Test
    void ownAnalysisIsVisible() {
        authenticateAsTeam(teamA);
        assertThat(analysisRepository.findById(analysisA)).isPresent();
    }

    /** 공유 {@code applyToLoadByKey} 가 Analysis 까지 미치지 않으면 이 조회가 그대로 통과한다. */
    @Test
    void findByIdCannotCrossTenantBoundary() {
        authenticateAsTeam(teamA);
        assertThat(analysisRepository.findById(analysisB)).isEmpty();
    }

    @Test
    void findAllReturnsOnlyOwnTeam() {
        authenticateAsTeam(teamA);

        List<Long> ids = analysisRepository.findAll().stream().map(Analysis::getId).toList();

        assertThat(ids).contains(analysisA).doesNotContain(analysisB);
    }

    /** 인증이 없으면 아무 행에도 매칭되지 않는다 (fail-closed). */
    @Test
    void unauthenticatedSeesNothing() {
        SecurityContextHolder.clearContext();

        assertThat(analysisRepository.findById(analysisA)).isEmpty();
        assertThat(analysisRepository.findAll()).isEmpty();
    }

    // --- helpers ---

    private static void authenticateAsTeam(long teamId) {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject("1")
                .claim("teamId", teamId)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private long insertTeam(String name) {
        return jdbc.queryForObject("INSERT INTO teams (name) VALUES (?) RETURNING id", Long.class, name);
    }

    private long insertAnalysis(long teamId) {
        long uploaderId = jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, team_id, role)
                VALUES (?, 'x', ?, 'OWNER') RETURNING id
                """, Long.class, "an-tenant-" + UUID.randomUUID() + "@briefly.test", teamId);
        long documentId = jdbc.queryForObject("""
                INSERT INTO documents (team_id, uploader_id, filename, storage_key,
                                       content_type, size_bytes, status)
                VALUES (?, ?, 'm.txt', ?, 'text/plain', 10, 'INDEXED') RETURNING id
                """, Long.class, teamId, uploaderId, "teams/%d/%s".formatted(teamId, UUID.randomUUID()));
        return jdbc.queryForObject("""
                INSERT INTO analyses (document_id, team_id, type, result)
                VALUES (?, ?, 'MEETING', '{"summary":"s","actionItems":[]}'::jsonb) RETURNING id
                """, Long.class, documentId, teamId);
    }
}
