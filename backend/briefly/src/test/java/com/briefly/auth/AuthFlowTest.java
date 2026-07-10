package com.briefly.auth;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthFlowTest {

    @Autowired
    private MockMvc mvc;

    private static String uniqueEmail() {
        return "auth-" + UUID.randomUUID() + "@briefly.test";
    }

    @Test
    void signupCreatesTeamAndOwner() throws Exception {
        mvc.perform(signup(uniqueEmail(), "password123"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.teamId").isNumber());
    }

    @Test
    void signupRejectsDuplicateEmail() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        mvc.perform(signup(email, "password123")).andExpect(status().isConflict());
    }

    @Test
    void signupRejectsShortPassword() throws Exception {
        mvc.perform(signup(uniqueEmail(), "short")).andExpect(status().isBadRequest());
    }

    @Test
    void loginRejectsWrongPassword() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        mvc.perform(login(email, "wrongpassword")).andExpect(status().isUnauthorized());
    }

    @Test
    void meRequiresAccessToken() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsClaimsFromAccessToken() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        Session session = loginAndCapture(email);

        mvc.perform(get("/api/me").header("Authorization", "Bearer " + session.accessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("OWNER"));
    }

    /** RT가 AT 자리에 쓰이면 안 된다 — 같은 키로 서명되므로 typ 클레임으로만 갈린다. */
    @Test
    void refreshTokenIsRejectedAsAccessToken() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        Session session = loginAndCapture(email);

        mvc.perform(get("/api/me").header("Authorization", "Bearer " + session.refreshToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginStoresRefreshTokenInHttpOnlyCookie() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());

        MvcResult result = mvc.perform(login(email, "password123")).andExpect(status().isOk()).andReturn();
        Cookie cookie = result.getResponse().getCookie("refreshToken");

        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api/auth");
    }

    @Test
    void refreshWithoutCsrfTokenIsForbidden() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        Session session = loginAndCapture(email);

        mvc.perform(post("/api/auth/refresh").cookie(refreshCookie(session.refreshToken())))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshWithoutCookieIsUnauthorized() throws Exception {
        mvc.perform(post("/api/auth/refresh").with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRotatesTheRefreshToken() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        Session session = loginAndCapture(email);

        MvcResult result = mvc.perform(refresh(session.refreshToken()))
                .andExpect(status().isOk())
                .andReturn();

        String rotated = result.getResponse().getCookie("refreshToken").getValue();
        assertThat(rotated).isNotEqualTo(session.refreshToken());

        // 새 AT는 정상 동작한다
        String newAccessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + newAccessToken))
                .andExpect(status().isOk());
    }

    /** 회전된 뒤 옛 RT가 다시 오면 탈취로 보고, 그 디바이스 세션을 통째로 끊는다. */
    @Test
    void reusingRotatedRefreshTokenKillsTheWholeSession() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        Session session = loginAndCapture(email);

        MvcResult rotation = mvc.perform(refresh(session.refreshToken())).andExpect(status().isOk()).andReturn();
        String rotated = rotation.getResponse().getCookie("refreshToken").getValue();

        // 옛 RT 재사용 → 거부
        mvc.perform(refresh(session.refreshToken())).andExpect(status().isUnauthorized());

        // 그리고 방금까지 멀쩡했던 최신 RT도 함께 무효화된다
        mvc.perform(refresh(rotated)).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRejectsForgedSignature() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        Session session = loginAndCapture(email);

        String forged = session.refreshToken().substring(0, session.refreshToken().lastIndexOf('.')) + ".bogus";
        mvc.perform(refresh(forged)).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutInvalidatesTheSession() throws Exception {
        String email = uniqueEmail();
        mvc.perform(signup(email, "password123")).andExpect(status().isCreated());
        Session session = loginAndCapture(email);

        mvc.perform(post("/api/auth/logout").with(csrf()).cookie(refreshCookie(session.refreshToken())))
                .andExpect(status().isNoContent());

        mvc.perform(refresh(session.refreshToken())).andExpect(status().isUnauthorized());
    }

    // --- helpers ---

    private static org.springframework.test.web.servlet.RequestBuilder signup(String email, String password) {
        return post("/api/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"%s","teamName":"Acme"}""".formatted(email, password));
    }

    private static org.springframework.test.web.servlet.RequestBuilder login(String email, String password) {
        return post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"%s"}""".formatted(email, password));
    }

    private static org.springframework.test.web.servlet.RequestBuilder refresh(String refreshToken) {
        return post("/api/auth/refresh").with(csrf()).cookie(refreshCookie(refreshToken));
    }

    private static Cookie refreshCookie(String value) {
        return new Cookie("refreshToken", value);
    }

    private Session loginAndCapture(String email) throws Exception {
        MvcResult result = mvc.perform(login(email, "password123")).andExpect(status().isOk()).andReturn();
        String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
        String refreshToken = result.getResponse().getCookie("refreshToken").getValue();
        return new Session(accessToken, refreshToken);
    }

    private record Session(String accessToken, String refreshToken) {
    }
}
