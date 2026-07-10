package com.briefly.tenant;

import com.briefly.document.Document;
import com.briefly.document.DocumentRepository;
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
 * Hibernate {@code @Filter} 가 테넌트 경계를 실제로 강제하는지 확인한다.
 * 리포지토리의 명시적 {@code team_id} 조건을 거치지 않는 경로(=JPA 기본 메서드)를 노린다.
 */
@SpringBootTest
@Transactional
class TenantFilterTest {

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private long teamA;
    private long teamB;
    private long documentA;
    private long documentB;

    @BeforeEach
    void seedTwoTeams() {
        teamA = insertTeam("Team A");
        teamB = insertTeam("Team B");
        documentA = insertDocument(teamA, insertUser(teamA), "a.pdf");
        documentB = insertDocument(teamB, insertUser(teamB), "b.pdf");
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    /** 이게 통과해야 나머지 테스트가 의미를 갖는다 — 필터가 꺼져 있으면 남의 문서가 보인다. */
    @Test
    void ownDocumentIsVisible() {
        authenticateAsTeam(teamA);
        assertThat(documentRepository.findById(documentA)).isPresent();
    }

    /** {@code applyToLoadByKey = true} 가 없으면 이 조회가 그대로 통과한다. */
    @Test
    void findByIdCannotCrossTenantBoundary() {
        authenticateAsTeam(teamA);
        assertThat(documentRepository.findById(documentB)).isEmpty();
    }

    @Test
    void findAllReturnsOnlyOwnTeam() {
        authenticateAsTeam(teamA);

        List<Long> ids = documentRepository.findAll().stream().map(Document::getId).toList();

        assertThat(ids).contains(documentA).doesNotContain(documentB);
    }

    /** {@code autoEnabled = true} 덕분에 아무도 enableFilter 를 부르지 않아도 필터가 걸린다. */
    @Test
    void filterAppliesWithoutAnyoneCallingEnableFilter() {
        authenticateAsTeam(teamB);

        assertThat(documentRepository.findById(documentB)).isPresent();
        assertThat(documentRepository.findById(documentA)).isEmpty();
    }

    /** 인증이 없으면 아무 행에도 매칭되지 않는다 (fail-closed). */
    @Test
    void unauthenticatedSeesNothing() {
        SecurityContextHolder.clearContext();

        assertThat(documentRepository.findById(documentA)).isEmpty();
        assertThat(documentRepository.findAll()).isEmpty();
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

    private long insertUser(long teamId) {
        return jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, team_id, role)
                VALUES (?, 'x', ?, 'OWNER') RETURNING id
                """, Long.class, "tenant-" + UUID.randomUUID() + "@briefly.test", teamId);
    }

    private long insertDocument(long teamId, long uploaderId, String filename) {
        return jdbc.queryForObject("""
                INSERT INTO documents (team_id, uploader_id, filename, storage_key,
                                       content_type, size_bytes, status)
                VALUES (?, ?, ?, ?, 'application/pdf', 10, 'UPLOADED') RETURNING id
                """, Long.class, teamId, uploaderId, filename, "teams/%d/%s".formatted(teamId, UUID.randomUUID()));
    }
}
