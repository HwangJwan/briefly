package com.briefly.analysis;

import com.briefly.document.Document;
import com.briefly.document.DocumentRepository;
import com.briefly.document.DocumentStatus;
import com.briefly.indexing.TextExtractor;
import com.briefly.storage.StorageService;
import com.briefly.team.TeamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 회의록 분석은 유저가 문서를 골라 요청하는 <strong>동기</strong> 흐름이다. 인덱싱과 달리
 * 시스템이 촉발하는 무거운 배치가 아니라 Claude 호출 1회라, {@code @Async}·SecurityContext
 * 전파가 필요 없다. 문서 텍스트는 스토리지에서 다시 추출한다({@code document_chunks}는 오버랩이
 * 있어 재조립이 지저분하고, 재추출이 기존 {@link TextExtractor}를 그대로 재사용한다).
 *
 * <p><strong>트랜잭션을 셋으로 쪼갠다</strong>(인덱서와 같은 이유). 검증·저장만 짧은 트랜잭션에
 * 담고, 스토리지 읽기와 LLM 호출은 트랜잭션 밖에서 한다 — 하나로 묶으면 수 초짜리 Claude 호출
 * 내내 DB 커넥션을 붙들어 풀이 고갈된다. 같은 빈 안의 {@code @Transactional} 자기호출은 프록시를
 * 타지 않으므로 {@link TransactionTemplate}을 쓴다.
 */
@Service
public class AnalysisService {

    private final DocumentRepository documentRepository;
    private final TeamRepository teamRepository;
    private final AnalysisRepository analysisRepository;
    private final StorageService storageService;
    private final TextExtractor textExtractor;
    private final MeetingAnalyzer meetingAnalyzer;
    private final AnalysisRateLimiter rateLimiter;
    private final TransactionTemplate transaction;
    private final JsonMapper json = JsonMapper.builder().build();

    public AnalysisService(DocumentRepository documentRepository, TeamRepository teamRepository,
                           AnalysisRepository analysisRepository, StorageService storageService,
                           TextExtractor textExtractor, MeetingAnalyzer meetingAnalyzer,
                           AnalysisRateLimiter rateLimiter, PlatformTransactionManager transactionManager) {
        this.documentRepository = documentRepository;
        this.teamRepository = teamRepository;
        this.analysisRepository = analysisRepository;
        this.storageService = storageService;
        this.textExtractor = textExtractor;
        this.meetingAnalyzer = meetingAnalyzer;
        this.rateLimiter = rateLimiter;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public AnalysisView analyze(long teamId, long userId, long documentId) {
        // 1) 검증만 짧은 트랜잭션에서. 무거운 작업에 필요한 storageKey만 들고 나온다.
        String storageKey = transaction.execute(status -> requireIndexed(teamId, documentId).getStorageKey());

        // 2) 레이트리밋은 검증을 통과한 요청에만 건다 — 404/422가 유저 쿼터를 태우지 않는다.
        rateLimiter.checkAndIncrement(userId);

        // 3) 스토리지 읽기·LLM 호출은 트랜잭션 밖에서. DB 커넥션을 붙들지 않는다.
        AnalysisResult result = meetingAnalyzer.analyze(textExtractor.extract(storageService.read(storageKey)));
        String resultJson = json.writeValueAsString(result);

        // 4) 저장은 다시 짧은 트랜잭션에서.
        return transaction.execute(status -> {
            Analysis analysis = new Analysis(documentRepository.getReferenceById(documentId),
                    teamRepository.getReferenceById(teamId), AnalysisType.MEETING, resultJson);
            if (result.actionItems() != null) {
                for (AnalysisResult.ActionItemDraft draft : result.actionItems()) {
                    analysis.addActionItem(draft.content(), draft.assignee());
                }
            }
            return toView(analysisRepository.save(analysis));
        });
    }

    @Transactional(readOnly = true)
    public List<AnalysisView> list(long teamId, long documentId) {
        requireDocument(teamId, documentId);
        return analysisRepository.findAllByDocumentIdAndTeamIdOrderByIdDesc(documentId, teamId)
                .stream().map(this::toView).toList();
    }

    private Document requireIndexed(long teamId, long documentId) {
        Document document = requireDocument(teamId, documentId);
        if (document.getStatus() != DocumentStatus.INDEXED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Document is not indexed yet");
        }
        return document;
    }

    /** 남의 팀 문서는 "권한 없음"이 아니라 "없음"이다. */
    private Document requireDocument(long teamId, long documentId) {
        return documentRepository.findByIdAndTeamId(documentId, teamId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
    }

    private AnalysisView toView(Analysis analysis) {
        String summary = json.readValue(analysis.getResult(), AnalysisResult.class).summary();
        List<ActionItemView> items = analysis.getActionItems().stream()
                .map(item -> new ActionItemView(
                        item.getId(), item.getContent(), item.getAssignee(), item.getStatus().name()))
                .toList();
        return new AnalysisView(analysis.getId(), analysis.getDocument().getId(),
                analysis.getType().name(), summary, items, analysis.getCreatedAt());
    }

    public record AnalysisView(long id, long documentId, String type, String summary,
                               List<ActionItemView> actionItems, LocalDateTime createdAt) {
    }

    public record ActionItemView(long id, String content, String assignee, String status) {
    }
}
