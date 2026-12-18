package com.pswied.zossen;

import com.pswied.zossen.mockidp.jwt.JwtTokenGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ZossenApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenGenerator tokenGenerator;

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
}
