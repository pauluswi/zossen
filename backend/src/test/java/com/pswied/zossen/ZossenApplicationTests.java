package com.pswied.zossen;

import com.pswied.zossen.mockidp.jwt.JwtTokenGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:zossen-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class ZossenApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenGenerator tokenGenerator;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void approveTransaction_withAdminRole_shouldSucceed() throws Exception {
        String token = tokenGenerator.generateToken("admin", List.of("ROLE_ADMIN"));

        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000001")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void approveTransaction_withSupervisorRole_shouldSucceed() throws Exception {
        String token = tokenGenerator.generateToken("supervisor", List.of("ROLE_SUPERVISOR"));

        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000002")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void approveTransaction_withUserRole_shouldFailWith403() throws Exception {
        String token = tokenGenerator.generateToken("user", List.of("ROLE_USER"));

        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000003")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void approveTransaction_withoutToken_shouldFailWith401() throws Exception {
        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000004"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void apiDocumentation_shouldBeAvailableWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void healthEndpoint_shouldBeAvailableWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void login_withValidPassword_issuesTokenWithUserRole() throws Exception {
        mockMvc.perform(post("/mock-idp/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"charlie","password":"DemoPass123!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.status").value("AUTHENTICATED"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.access_token").isNotEmpty());
    }

    @Test
    void login_withMfaEnabledUser_requiresAndVerifiesOtp() throws Exception {
        String loginResponse = mockMvc.perform(post("/mock-idp/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"bob","password":"DemoPass123!"}
                                """))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        JsonNode challenge = objectMapper.readTree(loginResponse);

        String tokenResponse = mockMvc.perform(post("/mock-idp/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "challengeId", challenge.get("challenge_id").asText(),
                                "otp", challenge.get("demo_otp").asText()))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.access_token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(tokenResponse).get("access_token").asText();
        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000006")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void repeatedInvalidPasswords_lockAccount() throws Exception {
        for (int attempt = 0; attempt < 5; attempt++) {
            mockMvc.perform(post("/mock-idp/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username":"alice","password":"wrong"}
                                    """))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/mock-idp/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"alice","password":"DemoPass123!"}
                                """))
                .andExpect(status().isLocked());
    }

    @Test
    void logout_revokesTokenSession() throws Exception {
        String token = tokenGenerator.generateToken("test-user", List.of("ROLE_USER"));
        mockMvc.perform(post("/mock-idp/logout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000005")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminUserEndpoints_requireAdministrativeRole() throws Exception {
        mockMvc.perform(get("/mock-idp/admin/users"))
                .andExpect(status().isUnauthorized());

        String auditorToken = tokenGenerator.generateToken("auditor", List.of("ROLE_BANK_AUDITOR"));
        mockMvc.perform(get("/mock-idp/admin/users")
                        .header("Authorization", "Bearer " + auditorToken))
                .andExpect(status().isForbidden());

        String adminToken = tokenGenerator.generateToken("admin", List.of("ROLE_BANK_ADMIN"));
        mockMvc.perform(get("/mock-idp/admin/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void administrator_canCreateAndAuthenticateSyntheticUser() throws Exception {
        String adminToken = tokenGenerator.generateToken("admin", List.of("ROLE_BANK_ADMIN"));
        mockMvc.perform(post("/mock-idp/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username":"demo-created",
                                  "password":"AnotherPass123!",
                                  "role":"BANK_TELLER",
                                  "department":"BRANCH",
                                  "active":true,
                                  "mfaEnabled":false
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.passwordHash").doesNotExist());

        mockMvc.perform(post("/mock-idp/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"demo-created","password":"AnotherPass123!"}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void administrator_roleChange_revokesExistingUserSessions() throws Exception {
        String auditorLogin = mockMvc.perform(post("/mock-idp/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"charlie","password":"DemoPass123!"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String auditorToken = objectMapper.readTree(auditorLogin).get("access_token").asText();
        String adminToken = tokenGenerator.generateToken("admin", List.of("ROLE_BANK_ADMIN"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                "/mock-idp/admin/users/charlie")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "role":"BANK_SUPERVISOR",
                                  "department":"OPERATIONS",
                                  "active":true,
                                  "mfaEnabled":false
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000007")
                        .header("Authorization", "Bearer " + auditorToken))
                .andExpect(status().isUnauthorized());
    }
}
