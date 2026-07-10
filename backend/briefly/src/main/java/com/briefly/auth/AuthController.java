package com.briefly.auth;

import com.briefly.auth.AuthDtos.*;
import com.briefly.user.User;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    static final String REFRESH_COOKIE = "refreshToken";
    /** refresh·logout 만 이 쿠키를 필요로 한다. 다른 엔드포인트에는 아예 실려가지 않는다. */
    static final String REFRESH_COOKIE_PATH = "/api/auth";

    private final AuthService authService;
    private final AuthProperties properties;

    public AuthController(AuthService authService, AuthProperties properties) {
        this.authService = authService;
        this.properties = properties;
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public SignupResponse signup(@Valid @RequestBody SignupRequest request) {
        User user = authService.signup(request.email(), request.password(), request.teamName());
        return new SignupResponse(user.getId(), user.getEmail(), user.getTeam().getId(), user.getRole().name());
    }

    @PostMapping("/signup/invite")
    @ResponseStatus(HttpStatus.CREATED)
    public SignupResponse signupByInvite(@Valid @RequestBody InviteSignupRequest request) {
        User user = authService.signupByInvite(request.token(), request.password());
        return new SignupResponse(user.getId(), user.getEmail(), user.getTeam().getId(), user.getRole().name());
    }

    @PostMapping("/login")
    public ResponseEntity<AccessTokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return respondWithTokens(authService.login(request.email(), request.password()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AccessTokenResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        if (refreshToken == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing refresh token");
        }
        return respondWithTokens(authService.refresh(refreshToken));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        if (refreshToken != null) {
            authService.logout(refreshToken);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString())
                .build();
    }

    /**
     * refresh·logout 은 CSRF 토큰을 요구한다. 브라우저를 새로 열면 XSRF-TOKEN 쿠키가 없으므로
     * 재발급 전에 여기서 한 번 받아간다.
     */
    @GetMapping("/csrf")
    public CsrfTokenResponse csrf(CsrfToken token) {
        return new CsrfTokenResponse(token.getHeaderName(), token.getToken());
    }

    private ResponseEntity<AccessTokenResponse> respondWithTokens(AuthService.Tokens tokens) {
        ResponseCookie cookie = refreshCookie(tokens.refreshToken().value(), properties.refreshTokenTtl());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new AccessTokenResponse(
                        tokens.accessToken().value(),
                        properties.accessTokenTtl().toSeconds()));
    }

    private ResponseCookie refreshCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Lax")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }
}
