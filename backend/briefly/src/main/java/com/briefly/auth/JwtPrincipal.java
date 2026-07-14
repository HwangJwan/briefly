package com.briefly.auth;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 인증된 요청의 JWT 클레임에서 테넌트·유저 식별자를 읽는다. 컨트롤러들이 공유한다 —
 * DB 조회 없이 클레임만 본다. {@code teamId} 클레임 이름·{@code sub} 규칙이 바뀌면 여기 한 곳만 고친다.
 */
public final class JwtPrincipal {

    private JwtPrincipal() {
    }

    public static long teamId(Jwt jwt) {
        Number teamId = jwt.getClaim("teamId");
        return teamId.longValue();
    }

    public static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
