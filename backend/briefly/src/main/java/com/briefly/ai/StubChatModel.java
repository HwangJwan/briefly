package com.briefly.ai;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * API 키 없이 회의록 분석 파이프라인을 완성하기 위한 가짜 생성 모델. Spring AI의
 * {@link ChatModel}을 구현하므로, 나중에 {@code spring-ai-starter-model-anthropic}을
 * 추가하면 이 빈만 빠지고 {@code MeetingAnalyzer}·서비스·컨트롤러 코드는 안 바뀐다.
 *
 * <p>의미는 못 담지만 <strong>결정적</strong>이다. 사용자 메시지에서 액션 마커
 * 라인({@code - }, {@code * }, {@code TODO}, {@code [액션]})을 뽑아 액션아이템으로,
 * {@code @이름} 을 담당자로 만든다. 덕분에 프롬프트 조립·JSON 파싱·저장·테넌트 격리라는
 * 진짜 문제를 가짜 모델로도 그대로 검증할 수 있다(임베딩 스텁과 같은 철학).
 *
 * <p><strong>시스템 메시지는 읽지 않는다.</strong> 스캔 대상은 사용자 메시지뿐이다 —
 * 시스템 프롬프트에 있는 지시문의 불릿이 액션아이템으로 오인되면 안 되기 때문이다.
 */
public class StubChatModel implements ChatModel {

    private static final Pattern ASSIGNEE = Pattern.compile("@([\\p{L}\\p{N}_]+)");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override
    public ChatResponse call(Prompt prompt) {
        String userText = prompt.getUserMessage() != null
                ? prompt.getUserMessage().getText()
                : prompt.getContents();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("summary", summarize(userText));
        body.put("actionItems", extractActionItems(userText));

        String json = JSON.writeValueAsString(body);
        return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
    }

    private static List<Map<String, Object>> extractActionItems(String text) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String trimmed = line.strip();
            boolean isAction = trimmed.startsWith("- ") || trimmed.startsWith("* ")
                    || trimmed.contains("TODO") || trimmed.contains("[액션]");
            if (!isAction) {
                continue;
            }
            String content = trimmed.replaceFirst("^[-*]\\s*", "").replace("[액션]", "").strip();

            String assignee = null;
            Matcher matcher = ASSIGNEE.matcher(content);
            if (matcher.find()) {
                assignee = matcher.group(1);
                content = matcher.replaceFirst("").strip();
            }
            if (content.isBlank()) {
                continue;
            }

            Map<String, Object> item = new HashMap<>();
            item.put("content", content);
            item.put("assignee", assignee);
            items.add(item);
        }
        return items;
    }

    private static String summarize(String text) {
        String collapsed = text.replaceAll("\\s+", " ").strip();
        if (collapsed.isBlank()) {
            return "요약할 내용이 없습니다.";
        }
        return collapsed.length() > 200 ? collapsed.substring(0, 200) + "…" : collapsed;
    }
}
