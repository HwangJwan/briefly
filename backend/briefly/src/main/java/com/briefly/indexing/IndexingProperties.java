package com.briefly.indexing;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param chunkSizeChars 설계 기준은 500~800 토큰이다. 정확한 토큰 계산에는 BPE 토크나이저가
 *                       필요하므로 지금은 문자 수로 근사한다(한/영 혼재 기준 대략 2000자 ≈ 600토큰).
 * @param overlapChars   청크 경계에서 문맥이 잘리는 걸 완화한다. 설계 기준 10~15%.
 * @param topK           RAG 검색 시 가져올 청크 수.
 */
@ConfigurationProperties("briefly.indexing")
public record IndexingProperties(int chunkSizeChars, int overlapChars, int topK) {
}
