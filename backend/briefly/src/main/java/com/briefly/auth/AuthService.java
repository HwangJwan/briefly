package com.briefly.auth;

import com.briefly.team.InvitationStore;
import com.briefly.team.Team;
import com.briefly.team.TeamRepository;
import com.briefly.user.Role;
import com.briefly.user.User;
import com.briefly.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final RefreshTokenStore refreshTokenStore;
    private final InvitationStore invitationStore;
    private final AuthProperties properties;

    public AuthService(UserRepository userRepository, TeamRepository teamRepository,
                       PasswordEncoder passwordEncoder, TokenService tokenService,
                       RefreshTokenStore refreshTokenStore, InvitationStore invitationStore,
                       AuthProperties properties) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.refreshTokenStore = refreshTokenStore;
        this.invitationStore = invitationStore;
        this.properties = properties;
    }

    @Transactional
    public User signup(String email, String rawPassword, String teamName) {
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        Team team = teamRepository.save(new Team(teamName));
        return userRepository.save(new User(email, passwordEncoder.encode(rawPassword), team, Role.OWNER));
    }

    /**
     * 이메일·팀·role은 전부 초대 토큰에서 온다. 가입자가 고를 수 있는 것은 비밀번호뿐이다.
     */
    @Transactional
    public User signupByInvite(String token, String rawPassword) {
        InvitationStore.Invitation invitation = invitationStore.find(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired invitation"));

        if (userRepository.existsByEmail(invitation.email())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        Team team = teamRepository.findById(invitation.teamId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.GONE, "Team no longer exists"));

        User user = userRepository.save(
                new User(invitation.email(), passwordEncoder.encode(rawPassword), team, invitation.role()));
        invitationStore.consume(token);
        return user;
    }

    @Transactional(readOnly = true)
    public Tokens login(String email, String rawPassword) {
        User user = userRepository.findByEmail(email)
                .filter(candidate -> passwordEncoder.matches(rawPassword, candidate.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        return issueSession(user, UUID.randomUUID().toString());
    }

    @Transactional(readOnly = true)
    public Tokens refresh(String refreshToken) {
        TokenService.RefreshTokenClaims claims;
        try {
            claims = tokenService.decodeRefreshToken(refreshToken);
        } catch (JwtException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh token");
        }

        String storedJti = refreshTokenStore.findJti(claims.userId(), claims.deviceId());
        if (storedJti == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session expired");
        }
        if (!storedJti.equals(claims.jti())) {
            // 이미 회전된 토큰이 다시 들어왔다 = 탈취 의심. 이 디바이스 세션을 통째로 끊는다.
            refreshTokenStore.delete(claims.userId(), claims.deviceId());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token reuse detected");
        }

        User user = userRepository.findById(claims.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));

        return issueSession(user, claims.deviceId());
    }

    public void logout(String refreshToken) {
        try {
            TokenService.RefreshTokenClaims claims = tokenService.decodeRefreshToken(refreshToken);
            refreshTokenStore.delete(claims.userId(), claims.deviceId());
        } catch (JwtException ignored) {
            // 이미 못 쓰는 토큰이면 지울 세션도 없다.
        }
    }

    private Tokens issueSession(User user, String deviceId) {
        String jti = UUID.randomUUID().toString();
        refreshTokenStore.save(user.getId(), deviceId, jti, properties.refreshTokenTtl());
        return new Tokens(
                tokenService.issueAccessToken(user),
                tokenService.issueRefreshToken(user.getId(), deviceId, jti)
        );
    }

    public record Tokens(TokenService.IssuedToken accessToken, TokenService.IssuedToken refreshToken) {
    }
}
