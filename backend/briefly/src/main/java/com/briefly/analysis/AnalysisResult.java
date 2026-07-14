package com.briefly.analysis;

import java.util.List;

/**
 * 모델이 돌려주는 분석 결과의 구조. jsonb로 그대로 저장되고, 액션아이템은 별도로
 * {@code action_items} 테이블에도 정규화된다.
 */
public record AnalysisResult(String summary, List<ActionItemDraft> actionItems) {

    public record ActionItemDraft(String content, String assignee) {
    }
}
