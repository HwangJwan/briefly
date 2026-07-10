package com.briefly.team;

import com.jayway.jsonpath.JsonPath;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvitationFlowTest {

    @Autowired
    private MockMvc mvc;

    private static String uniqueEmail() {
        return "invite-" + UUID.randomUUID() + "@briefly.test";
    }

    @Test
    void invitedUserJoinsTheInvitersTeamWithTheGivenRole() throws Exception {
        Owner owner = signupOwner();
        String inviteeEmail = uniqueEmail();

        String token = invite(owner.accessToken(), inviteeEmail, "MEMBER");

        mvc.perform(acceptInvite(token, "password123"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(inviteeEmail))
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.teamId").value(owner.teamId()));
    }

    /** 이메일·팀·role은 토큰에서만 온다. 가입자가 고를 수 있는 건 비밀번호뿐. */
    @Test
    void inviteeCannotChooseTheirOwnEmailOrRole() throws Exception {
        Owner owner = signupOwner();
        String inviteeEmail = uniqueEmail();
        String token = invite(owner.accessToken(), inviteeEmail, "GUEST");

        MvcResult result = mvc.perform(post("/api/auth/signup/invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"%s","password":"password123",
                                 "email":"attacker@evil.test","role":"OWNER"}""".formatted(token)))
                .andExpect(status().isCreated())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.email")).isEqualTo(inviteeEmail);
        assertThat((String) JsonPath.read(body, "$.role")).isEqualTo("GUEST");
    }

    @Test
    void invitationTokenIsSingleUse() throws Exception {
        Owner owner = signupOwner();
        String token = invite(owner.accessToken(), uniqueEmail(), "MEMBER");

        mvc.perform(acceptInvite(token, "password123")).andExpect(status().isCreated());
        mvc.perform(acceptInvite(token, "password123")).andExpect(status().isBadRequest());
    }

    @Test
    void unknownInvitationTokenIsRejected() throws Exception {
        mvc.perform(acceptInvite("not-a-real-token", "password123"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownerCannotBeInvited() throws Exception {
        Owner owner = signupOwner();
        mvc.perform(inviteRequest(owner.accessToken(), uniqueEmail(), "OWNER"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invitingAnAlreadyRegisteredEmailIsRejected() throws Exception {
        Owner owner = signupOwner();
        mvc.perform(inviteRequest(owner.accessToken(), owner.email(), "MEMBER"))
                .andExpect(status().isConflict());
    }

    @Test
    void invitationRequiresAuthentication() throws Exception {
        mvc.perform(post("/api/teams/invitations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"x@briefly.test","role":"MEMBER"}"""))
                .andExpect(status().isUnauthorized());
    }

    /** MEMBER는 남을 초대할 수 없다. */
    @Test
    void membersCannotInvite() throws Exception {
        Owner owner = signupOwner();
        String memberEmail = uniqueEmail();
        String token = invite(owner.accessToken(), memberEmail, "MEMBER");
        mvc.perform(acceptInvite(token, "password123")).andExpect(status().isCreated());

        String memberAccessToken = login(memberEmail);

        mvc.perform(inviteRequest(memberAccessToken, uniqueEmail(), "MEMBER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminsCanInvite() throws Exception {
        Owner owner = signupOwner();
        String adminEmail = uniqueEmail();
        String token = invite(owner.accessToken(), adminEmail, "ADMIN");
        mvc.perform(acceptInvite(token, "password123")).andExpect(status().isCreated());

        String adminAccessToken = login(adminEmail);

        mvc.perform(inviteRequest(adminAccessToken, uniqueEmail(), "MEMBER"))
                .andExpect(status().isCreated());
    }

    // --- helpers ---

    private static org.springframework.test.web.servlet.RequestBuilder inviteRequest(
            String accessToken, String email, String role) {
        return post("/api/teams/invitations")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","role":"%s"}""".formatted(email, role));
    }

    private static org.springframework.test.web.servlet.RequestBuilder acceptInvite(String token, String password) {
        return post("/api/auth/signup/invite")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"token":"%s","password":"%s"}""".formatted(token, password));
    }

    private String invite(String accessToken, String email, String role) throws Exception {
        MvcResult result = mvc.perform(inviteRequest(accessToken, email, role))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private Owner signupOwner() throws Exception {
        String email = uniqueEmail();
        MvcResult signup = mvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123","teamName":"Acme"}""".formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        int teamId = JsonPath.read(signup.getResponse().getContentAsString(), "$.teamId");
        return new Owner(email, login(email), teamId);
    }

    private String login(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123"}""".formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private record Owner(String email, String accessToken, int teamId) {
    }
}
