package com.briefly.auth;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 디바이스별로 "지금 유효한 refresh 토큰의 jti" 하나만 들고 있다.
 * 회전하면 덮어쓰므로, 예전 jti가 다시 들어오면 탈취 재사용이다.
 */
@Component
public class RefreshTokenStore {

    private final StringRedisTemplate redis;

    public RefreshTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(long userId, String deviceId, String jti, Duration ttl) {
        redis.opsForValue().set(key(userId, deviceId), jti, ttl);
    }

    public String findJti(long userId, String deviceId) {
        return redis.opsForValue().get(key(userId, deviceId));
    }

    public void delete(long userId, String deviceId) {
        redis.delete(key(userId, deviceId));
    }

    private String key(long userId, String deviceId) {
        return "rt:" + userId + ":" + deviceId;
    }
}
