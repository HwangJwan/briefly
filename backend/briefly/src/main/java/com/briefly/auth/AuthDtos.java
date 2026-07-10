package com.briefly.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

class AuthDtos {

    record SignupRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 100) String teamName
    ) {
    }

    record InviteSignupRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 72) String password
    ) {
    }

    record SignupResponse(long userId, String email, long teamId, String role) {
    }

    record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }

    record AccessTokenResponse(String accessToken, long expiresIn) {
    }

    record CsrfTokenResponse(String headerName, String token) {
    }
}
