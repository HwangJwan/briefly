package com.briefly.auth;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

    @GetMapping("/api/me")
    public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        Number teamId = jwt.getClaim("teamId");
        return new MeResponse(
                Long.parseLong(jwt.getSubject()),
                jwt.getClaimAsString("email"),
                teamId.longValue(),
                jwt.getClaimAsString("role")
        );
    }

    record MeResponse(long userId, String email, long teamId, String role) {
    }
}
