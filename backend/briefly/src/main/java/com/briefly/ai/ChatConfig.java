package com.briefly.ai;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatConfig {

    /**
     * Anthropic(또는 OpenAI) 스타터를 추가하고 API 키를 넣으면 그쪽 {@code ChatModel} 빈이
     * 생기고 이 스텁은 물러난다. 분석 파이프라인 코드는 바뀌지 않는다.
     */
    @Bean
    @ConditionalOnMissingBean(ChatModel.class)
    public ChatModel stubChatModel() {
        return new StubChatModel();
    }
}
