package com.briefly.analysis;

import com.briefly.document.Document;
import com.briefly.document.DocumentRepository;
import com.briefly.document.DocumentStatus;
import com.briefly.indexing.TextExtractor;
import com.briefly.storage.StorageService;
import com.briefly.team.TeamRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 회의록 분석은 유저가 문서를 골라 요청하는 <strong>동기</strong> 흐름이다. 인덱싱과 달리
 * 시스템이 촉발하는 무거운 배치가 아니라 Claude 호출 1회라, {@code @Async}·SecurityContext
 * 전파가 필요 없다. 문서 텍스트는 스토리지에서 다시 추출한다({@code document_chunks}는 오버랩이
 * 있어 재조립이 지저분하고, 재추출이 기존 {@link TextExtractor}를 그대로 재사용한다).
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
    private final JsonMapper json = JsonMapper.builder().build();

    public AnalysisService(DocumentRepository documentRepository, TeamRepository teamRepository,
                           AnalysisRepository analysisRepository, StorageService storageService,
                           TextExtractor textExtractor, MeetingAnalyzer meetingAnalyzer,
                           AnalysisRateLimiter rateLimiter) {
        this.documentRepository = documentRepository;
        this.teamRepository = teamRepository;
        this.analysisRepository = analysisRepository;
        this.storageService = storageService;
        this.textExtractor = textExtractor;
        this.meetingAnalyzer = meetingAnalyzer;
        this.rateLimiter = rateLimiter;
    }

    @Transactional
    public AnalysisView analyze(long teamId, long userId, long documentId) {
        rateLimiter.checkAndIncrement(userId);

        Document document = requireDocument(teamId, documentId);
        if (document.getStatus() != DocumentStatus.INDEXED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Document is not indexed yet");
        }

        String text = textExtractor.extract(storageService.read(document.getStorageKey()));
        AnalysisResult result = meetingAnalyzer.analyze(text);

        Analysis analysis = new Analysis(document, teamRepository.getReferenceById(teamId),
                AnalysisType.MEETING, json.writeValueAsString(result));
        if (result.actionItems() != null) {
            for (AnalysisResult.ActionItemDraft draft : result.actionItems()) {
                analysis.addActionItem(draft.content(), draft.assignee());
            }
        }

        return toView(analysisRepository.save(analysis));
    }

    @Transactional(readOnly = true)
    public List<AnalysisView> list(long teamId, long documentId) {
        requireDocument(teamId, documentId);
        return analysisRepository.findAllByDocumentIdAndTeamIdOrderByIdDesc(documentId, teamId)
                .stream().map(this::toView).toList();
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
