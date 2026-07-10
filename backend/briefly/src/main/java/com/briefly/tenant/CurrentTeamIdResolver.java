package com.briefly.tenant;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.function.Supplier;

/**
 * Hibernate가 `@ParamDef(resolver = ...)`로 직접 인스턴스화한다 — Spring 빈이 아니므로 주입을 못 받는다.
 * 그래서 정적 ThreadLocal인 {@link SecurityContextHolder}에서 읽는다.
 *
 * <p>인증이 없는 요청(회원가입·로그인)에도 호출될 수 있다. 그때는 어떤 행에도 매칭되지 않는
 * {@link #NO_TEAM}을 돌려준다 — fail-closed.
 */
public class CurrentTeamIdResolver implements Supplier<Long> {

    public static final long NO_TEAM = -1L;

    @Override
    public Long get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            Number teamId = token.getToken().getClaim("teamId");
            if (teamId != null) {
                return teamId.longValue();
            }
        }
        return NO_TEAM;
    }
}
