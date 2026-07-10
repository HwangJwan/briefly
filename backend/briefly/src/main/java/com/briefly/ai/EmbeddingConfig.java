package com.briefly.ai;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmbeddingConfig {

    /**
     * OpenAI 스타터를 추가하고 API 키를 넣으면 그쪽 {@code EmbeddingModel} 빈이 생기고
     * 이 스텁은 물러난다. 파이프라인 코드는 바뀌지 않는다.
     */
    @Bean
    @ConditionalOnMissingBean(EmbeddingModel.class)
    public EmbeddingModel stubEmbeddingModel() {
        return new StubEmbeddingModel();
    }
}
