package com.briefly.team;

import com.briefly.user.Role;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * 초대 토큰은 Redis에만 있다. 단기 만료(TTL) + 1회용.
 * 토큰 자체가 고엔트로피 난수이므로 그대로 키에 쓴다.
 */
@Component
public class InvitationStore {

    private static final String TEAM_ID = "teamId";
    private static final String EMAIL = "email";
    private static final String ROLE = "role";

    private final StringRedisTemplate redis;
    private final SecureRandom random = new SecureRandom();

    public InvitationStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public String create(long teamId, String email, Role role, Duration ttl) {
        String token = generateToken();
        redis.opsForHash().putAll(key(token), Map.of(
                TEAM_ID, String.valueOf(teamId),
                EMAIL, email,
                ROLE, role.name()
        ));
        redis.expire(key(token), ttl);
        return token;
    }

    public Optional<Invitation> find(String token) {
        Map<Object, Object> entries = redis.opsForHash().entries(key(token));
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Invitation(
                Long.parseLong((String) entries.get(TEAM_ID)),
                (String) entries.get(EMAIL),
                Role.valueOf((String) entries.get(ROLE))
        ));
    }

    public void consume(String token) {
        redis.delete(key(token));
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String key(String token) {
        return "invite:" + token;
    }

    public record Invitation(long teamId, String email, Role role) {
    }
}
