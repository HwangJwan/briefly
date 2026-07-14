package com.briefly.analysis;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

/**
 * 유저당 분당 고정 윈도우 카운터. Redis {@code INCR} + 최초 1회 {@code EXPIRE 60s}.
 * 상한을 넘으면 429. 근사(윈도우 경계에서 최대 2배 허용)지만 AI 비용 급증을 막기엔 충분하다.
 */
@Component
public class AnalysisRateLimiter {

    private final StringRedisTemplate redis;
    private final AnalysisProperties properties;

    public AnalysisRateLimiter(StringRedisTemplate redis, AnalysisProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public void checkAndIncrement(long userId) {
        String key = "ratelimit:analysis:" + userId;
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redis.expire(key, Duration.ofMinutes(1));
        }
        if (count != null && count > properties.rateLimitPerMinute()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Analysis rate limit exceeded (%d/min)".formatted(properties.rateLimitPerMinute()));
        }
    }
}
