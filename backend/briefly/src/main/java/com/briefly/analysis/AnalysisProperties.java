package com.briefly.analysis;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param rateLimitPerMinute 유저당 분석 요청 상한(분당). 설계 기본값 3~5. AI 생성 호출이
 *                           실제 비용 중심이라 이 엔드포인트에만 레이트리밋을 건다.
 */
@ConfigurationProperties("briefly.analysis")
public record AnalysisProperties(int rateLimitPerMinute) {
}
