package com.briefly.analysis;

import com.briefly.auth.TokenService;
import com.briefly.storage.StorageService;
import com.briefly.team.TeamRepository;
import com.briefly.user.Role;
import com.briefly.user.User;
import com.briefly.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 회의록 분석 엔드투엔드. {@code @Transactional}을 쓰지 않는다 — 분석 서비스가 스스로
 * 커밋하고, 실제 부수효과(action_items 저장·jsonb 왕복)를 커밋 후에 직접 확인해야 한다.
 * Postgres·Redis·MinIO 가 떠 있어야 한다. 임베딩·생성 모두 스텁이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AnalysisFlowTest {

    /** 스텁은 "- ", "* ", "TODO", "[액션]" 라인을 액션아이템으로, "@이름"을 담당자로 만든다. */
    private static final String MEETING = """
            2026년 3분기 킥오프 회의록.
            참석자: 팀 전원. 목표와 일정을 공유했다.
            - 요구사항 정리 @민수
            - API 설계 초안 작성 @지현
            TODO: 배포 파이프라인 검토
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StorageService storageService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private AnalysisProperties analysisProperties;

    @Autowired
    private StringRedisTemplate redis;

    private final List<Long> teamsToClean = new ArrayList<>();
    private final List<String> keysToClean = new ArrayList<>();
    private final List<Long> usersToClean = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        usersToClean.forEach(id -> redis.delete("ratelimit:analysis:" + id));
        for (Long teamId : teamsToClean) {
            jdbc.update("DELETE FROM action_items WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM analyses WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM document_chunks WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM documents WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM users WHERE team_id = ?", teamId);
            jdbc.update("DELETE FROM teams WHERE id = ?", teamId);
        }
        keysToClean.forEach(storageService::delete);
    }

    @Test
    void analyzingProducesSummaryAndActionItemsAndPersistsThem() throws Exception {
        long teamId = createTeam();
        Member member = member(teamId, Role.MEMBER);
        long documentId = seedDocument(teamId, member.userId(), MEETING, "INDEXED");

        mvc.perform(post(analyses(documentId)).header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("MEETING"))
                .andExpect(jsonPath("$.summary").isNotEmpty())
                .andExpect(jsonPath("$.actionItems.length()").value(3))
                .andExpect(jsonPath("$.actionItems[0].content").value("요구사항 정리"))
                .andExpect(jsonPath("$.actionItems[0].assignee").value("민수"))
                .andExpect(jsonPath("$.actionItems[0].status").value("OPEN"));

        // 부수효과는 직접 확인한다 — action_items 가 team_id 와 함께 실제로 저장됐는지.
        Integer items = jdbc.queryForObject(
                "SELECT count(*) FROM action_items WHERE team_id = ?", Integer.class, teamId);
        assertThat(items).isEqualTo(3);

        // jsonb 왕복: 커밋 후 다시 읽어도 요약·액션아이템이 복원된다.
        mvc.perform(get(analyses(documentId)).header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].summary").isNotEmpty())
                .andExpect(jsonPath("$[0].actionItems.length()").value(3));
    }

    @Test
    void analysisRequiresAnIndexedDocument() throws Exception {
        long teamId = createTeam();
        Member member = member(teamId, Role.MEMBER);
        long documentId = seedDocument(teamId, member.userId(), MEETING, "UPLOADED");

        mvc.perform(post(analyses(documentId)).header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isUnprocessableContent());
    }

    /** 남의 팀 문서는 403이 아니라 404다 — 존재 자체를 숨긴다. */
    @Test
    void analysesAreIsolatedPerTeam() throws Exception {
        long teamA = createTeam();
        Member ownerA = member(teamA, Role.OWNER);
        long documentA = seedDocument(teamA, ownerA.userId(), MEETING, "INDEXED");

        long teamB = createTeam();
        Member memberB = member(teamB, Role.MEMBER);

        mvc.perform(post(analyses(documentA)).header("Authorization", "Bearer " + memberB.token()))
                .andExpect(status().isNotFound());
        mvc.perform(get(analyses(documentA)).header("Authorization", "Bearer " + memberB.token()))
                .andExpect(status().isNotFound());
    }

    @Test
    void analysisRequiresAuthentication() throws Exception {
        long teamId = createTeam();
        Member member = member(teamId, Role.MEMBER);
        long documentId = seedDocument(teamId, member.userId(), MEETING, "INDEXED");

        mvc.perform(post(analyses(documentId)))
                .andExpect(status().isUnauthorized());
    }

    /** 거부(GUEST 403)가 경로 오타가 아님을 같은 팀 MEMBER 의 201 이 증명한다. */
    @Test
    void guestsCannotAnalyzeButMembersCan() throws Exception {
        long teamId = createTeam();
        Member owner = member(teamId, Role.OWNER);
        long documentId = seedDocument(teamId, owner.userId(), MEETING, "INDEXED");

        Member guest = member(teamId, Role.GUEST);
        mvc.perform(post(analyses(documentId)).header("Authorization", "Bearer " + guest.token()))
                .andExpect(status().isForbidden());

        Member member = member(teamId, Role.MEMBER);
        mvc.perform(post(analyses(documentId)).header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isCreated());
    }

    @Test
    void analysisIsRateLimitedPerUser() throws Exception {
        long teamId = createTeam();
        Member member = member(teamId, Role.MEMBER);
        long documentId = seedDocument(teamId, member.userId(), MEETING, "INDEXED");

        int limit = analysisProperties.rateLimitPerMinute();
        for (int i = 0; i < limit; i++) {
            mvc.perform(post(analyses(documentId)).header("Authorization", "Bearer " + member.token()))
                    .andExpect(status().isCreated());
        }
        mvc.perform(post(analyses(documentId)).header("Authorization", "Bearer " + member.token()))
                .andExpect(status().isTooManyRequests());
    }

    // --- helpers ---

    private static String analyses(long documentId) {
        return "/api/documents/" + documentId + "/analyses";
    }

    private long createTeam() {
        Long teamId = jdbc.queryForObject(
                "INSERT INTO teams (name) VALUES ('Analyze') RETURNING id", Long.class);
        teamsToClean.add(teamId);
        return teamId;
    }

    private Member member(long teamId, Role role) {
        User user = userRepository.save(new User(
                "an-" + UUID.randomUUID() + "@briefly.test", "x",
                teamRepository.getReferenceById(teamId), role));
        usersToClean.add(user.getId());
        return new Member(tokenService.issueAccessToken(user).value(), user.getId());
    }

    private long seedDocument(long teamId, long uploaderId, String content, String status) {
        String storageKey = "teams/%d/%s".formatted(teamId, UUID.randomUUID());
        keysToClean.add(storageKey);
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        putObject(storageKey, bytes);

        return jdbc.queryForObject("""
                INSERT INTO documents (team_id, uploader_id, filename, storage_key,
                                       content_type, size_bytes, status)
                VALUES (?, ?, 'meeting.txt', ?, 'text/plain', ?, ?) RETURNING id
                """, Long.class, teamId, uploaderId, storageKey, bytes.length, status);
    }

    private void putObject(String storageKey, byte[] bytes) {
        try {
            String url = storageService.presignUpload(storageKey, "text/plain");
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                    .header("Content-Type", "text/plain")
                    .PUT(java.net.http.HttpRequest.BodyPublishers.ofByteArray(bytes))
                    .build();
            int statusCode = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.discarding()).statusCode();
            assertThat(statusCode).isEqualTo(200);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to seed object", e);
        }
    }

    private record Member(String token, long userId) {
    }
}
