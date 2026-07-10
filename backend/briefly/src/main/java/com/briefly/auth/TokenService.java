package com.briefly.auth;

import com.briefly.user.User;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;

@Service
public class TokenService {

    static final String TYPE_ACCESS = "access";
    static final String TYPE_REFRESH = "refresh";

    private static final String CLAIM_TYPE = "typ";
    private static final String CLAIM_DEVICE_ID = "did";
    private static final String ISSUER = "briefly";

    private final JwtEncoder encoder;
    private final JwtDecoder refreshTokenDecoder;
    private final AuthProperties properties;

    public TokenService(JwtEncoder encoder, SecretKey jwtSigningKey, AuthProperties properties) {
        this.encoder = encoder;
        this.properties = properties;

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSigningKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                tokenTypeValidator(TYPE_REFRESH)
        ));
        this.refreshTokenDecoder = decoder;
    }

    static OAuth2TokenValidator<Jwt> tokenTypeValidator(String expectedType) {
        return jwt -> expectedType.equals(jwt.getClaimAsString(CLAIM_TYPE))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Expected a " + expectedType + " token", null));
    }

    public IssuedToken issueAccessToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(properties.accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(CLAIM_TYPE, TYPE_ACCESS)
                .claim("email", user.getEmail())
                .claim("teamId", user.getTeam().getId())
                .claim("role", user.getRole().name())
                .build();
        return new IssuedToken(encode(claims), expiresAt);
    }

    public IssuedToken issueRefreshToken(long userId, String deviceId, String jti) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(properties.refreshTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .id(jti)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(CLAIM_TYPE, TYPE_REFRESH)
                .claim(CLAIM_DEVICE_ID, deviceId)
                .build();
        return new IssuedToken(encode(claims), expiresAt);
    }

    /**
     * @throws JwtException 서명·만료·타입 검증 실패
     */
    public RefreshTokenClaims decodeRefreshToken(String token) {
        Jwt jwt = refreshTokenDecoder.decode(token);
        return new RefreshTokenClaims(
                Long.parseLong(jwt.getSubject()),
                jwt.getClaimAsString(CLAIM_DEVICE_ID),
                jwt.getId()
        );
    }

    private String encode(JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public record IssuedToken(String value, Instant expiresAt) {
    }

    public record RefreshTokenClaims(long userId, String deviceId, String jti) {
    }
}
