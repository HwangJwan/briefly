package com.briefly.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * 스텁이 의미(semantic)를 담지는 못하지만, <strong>겹치는 단어가 많을수록 가까워야</strong>
 * pgvector 검색 테스트가 진짜 검증이 된다.
 */
class StubEmbeddingModelTest {

    private final StubEmbeddingModel model = new StubEmbeddingModel();

    private static double cosine(float[] a, float[] b) {
        double dot = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
        }
        return dot;   // 둘 다 단위벡터라 내적이 곧 코사인 유사도
    }

    @Test
    void producesFixedDimensionUnitVectors() {
        float[] vector = model.embed("회의록 요약");

        assertThat(vector).hasSize(1536);
        assertThat(cosine(vector, vector)).isCloseTo(1.0, within(1e-5));
    }

    @Test
    void isDeterministic() {
        assertThat(model.embed("같은 문장")).isEqualTo(model.embed("같은 문장"));
    }

    @Test
    void sharedWordsMakeVectorsCloser() {
        float[] query = model.embed("온보딩 이탈률 개선 방안");
        float[] related = model.embed("온보딩 이탈률 을 개선 하기 위한 방안");
        float[] unrelated = model.embed("퇴직연금 적립 스케줄러 배치");

        assertThat(cosine(query, related)).isGreaterThan(cosine(query, unrelated));
    }

    /** 빈 문자열도 영벡터가 되면 안 된다 — 코사인 거리가 정의되지 않는다. */
    @Test
    void emptyTextStillProducesUnitVector() {
        assertThat(cosine(model.embed(""), model.embed(""))).isCloseTo(1.0, within(1e-5));
    }
}
