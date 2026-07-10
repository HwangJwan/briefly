package com.briefly.team;

import com.briefly.auth.AuthProperties;
import com.briefly.user.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/teams/invitations")
public class InvitationController {

    private final InvitationService invitationService;
    private final AuthProperties properties;

    public InvitationController(InvitationService invitationService, AuthProperties properties) {
        this.invitationService = invitationService;
        this.properties = properties;
    }

    /**
     * 초대할 팀은 초대자의 JWT `teamId` 클레임에서 온다. 요청 본문으로 받지 않는다 —
     * 그러면 남의 팀에 사람을 넣을 수 있다.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public InvitationResponse invite(@AuthenticationPrincipal Jwt jwt,
                                     @Valid @RequestBody InvitationRequest request) {
        Number teamId = jwt.getClaim("teamId");
        String token = invitationService.invite(teamId.longValue(), request.email(), request.role());
        return new InvitationResponse(token, properties.invitationTtl().toSeconds());
    }

    record InvitationRequest(@Email @NotBlank String email, @NotNull Role role) {
    }

    record InvitationResponse(String token, long expiresIn) {
    }
}
