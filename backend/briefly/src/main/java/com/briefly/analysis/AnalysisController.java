package com.briefly.analysis;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 분석은 문서에 종속된 하위 리소스라 {@code /api/documents/{id}/analyses} 아래에 둔다.
 *
 * <p>권한이 메서드마다 다르다: 실행(POST)은 비용이 드는 AI 호출이라 {@code GUEST}를 뺀
 * {@code OWNER/ADMIN/MEMBER}만, 조회(GET)는 인증된 팀원 누구나. 테넌트 경계(남의 팀 문서는
 * 404)와 레이트리밋은 컨트롤러가 아니라 <strong>서비스</strong>가 강제한다 — 진입점이 여럿이어도
 * 한 곳에서 막기 위해서다. {@code teamId}·{@code userId}는 DB 조회 없이 JWT 클레임에서 읽는다.
 */
@RestController
@RequestMapping("/api/documents/{documentId}/analyses")
public class AnalysisController {

    private final AnalysisService analysisService;

    public AnalysisController(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    /** 회의록 분석 실행. GUEST는 실행할 수 없다(읽기만). 레이트리밋은 서비스에서 건다. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MEMBER')")
    public AnalysisService.AnalysisView create(@AuthenticationPrincipal Jwt jwt,
                                               @PathVariable Long documentId) {
        return analysisService.analyze(teamId(jwt), userId(jwt), documentId);
    }

    @GetMapping
    public List<AnalysisService.AnalysisView> list(@AuthenticationPrincipal Jwt jwt,
                                                   @PathVariable Long documentId) {
        return analysisService.list(teamId(jwt), documentId);
    }

    private static long teamId(Jwt jwt) {
        Number teamId = jwt.getClaim("teamId");
        return teamId.longValue();
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
