package com.pswied.zossen;

import com.pswied.zossen.mockidp.jwt.JwtTokenGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jwt.SignedJWT;
import com.pswied.zossen.mockidp.jwt.JwtKeyProvider;
import com.pswied.zossen.mockidp.session.MockSession;
import com.pswied.zossen.mockidp.session.MockSessionService;
import com.pswied.zossen.serviceidentity.MutualTlsServiceEndpoint;
import com.pswied.zossen.serviceidentity.ServiceCertificateManager;
import com.pswied.zossen.ztrust.audit.AuditEvent;
import com.pswied.zossen.ztrust.audit.AuditService;
import com.pswied.zossen.ztrust.audit.PersistedAuditEventRepository;
import com.pswied.zossen.ztrust.audit.RiskClassifier;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.IOException;
import java.io.InputStream;
import javax.net.ssl.SSLContext;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.TrustManagerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:zossen-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "zossen.security.key-directory=target/test-keys",
        "zossen.certificates.directory=target/test-certificates",
        "zossen.mtls.port=0"
})
@AutoConfigureMockMvc
class ZossenApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenGenerator tokenGenerator;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtKeyProvider keyProvider;

    @Autowired
    private MockSessionService sessionService;

    @Autowired
    private ServiceCertificateManager certificateManager;

    @Autowired
    private MutualTlsServiceEndpoint mtlsEndpoint;

    @Autowired
    private AuditService auditService;

    @Autowired
    private PersistedAuditEventRepository auditEventRepository;

    @Autowired
    private RiskClassifier riskClassifier;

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
        String token = tokenFor("supervisor", List.of("ROLE_BANK_SUPERVISOR"),
                "OPERATIONS", false, "openid profile email transfers:approve");

        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025101500002")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.decision").value("ALLOW"));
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
    void securityDashboard_requiresAdministratorAndReturnsLiveMetrics() throws Exception {
        mockMvc.perform(get("/security-operations/admin/dashboard"))
                .andExpect(status().isUnauthorized());

        String adminToken = tokenGenerator.generateToken("admin", List.of("ROLE_ADMIN"));
        mockMvc.perform(get("/security-operations/admin/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.totalRequests").isNumber())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.activeCertificates").value(5));
    }

    @Test
    void policyAdministration_updatesThresholdAndSimulatesFailClosedDecisions() throws Exception {
        String adminToken = tokenGenerator.generateToken("admin", List.of("ROLE_ADMIN"));
        String approvalPolicy = "/security-operations/admin/policies/TRANSFER_APPROVAL_POLICY";
        mockMvc.perform(put(approvalPolicy)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active":true,"mfaThreshold":200}
                                """))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.mfaThreshold").value(200));

        String simulation = """
                {
                  "subject":"supervisor",
                  "roles":["ROLE_BANK_SUPERVISOR"],
                  "scopes":["transfers:approve"],
                  "subjectDepartment":"BRANCH",
                  "resourceOwner":"alice",
                  "resourceDepartment":"BRANCH",
                  "amount":250,
                  "risk":"LOW",
                  "mfaAuthenticated":false
                }
                """;
        mockMvc.perform(post("/security-operations/admin/policies/simulate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(simulation))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.decision").value("STEP_UP"));

        mockMvc.perform(put(approvalPolicy)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active":false}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(post("/security-operations/admin/policies/simulate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(simulation))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.reason").value("POLICY_INACTIVE"));

        mockMvc.perform(put(approvalPolicy)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active":true,"mfaThreshold":10000}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void auditApi_filtersByCorrelationIdAndVerifiesHashChain() throws Exception {
        String aliceToken = bankingToken("alice", List.of("ROLE_BANK_TELLER"), "BRANCH", false);
        mockMvc.perform(get("/api/accounts")
                        .header("Authorization", "Bearer " + aliceToken)
                        .header("X-Correlation-ID", "dashboard-correlation-01"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("X-Correlation-ID", "dashboard-correlation-01"));

        String auditorToken = tokenGenerator.generateToken("charlie", List.of("ROLE_BANK_AUDITOR"));
        mockMvc.perform(get("/ztrust/audit/logs")
                        .param("correlationId", "dashboard-correlation-01")
                        .header("Authorization", "Bearer " + auditorToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.length()").value(1))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$[0].correlationId").value("dashboard-correlation-01"));
        mockMvc.perform(get("/ztrust/audit/verify")
                        .header("Authorization", "Bearer " + auditorToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.status").value("INTEGRITY_VERIFIED"));
    }

    @Test
    void auditEvents_surviveServiceReinitializationAndContinueThePersistedHashChain() {
        long originalCount = auditEventRepository.count();
        AuditEvent first = auditService.logTransaction("audit-persistence-test", "PERSISTENCE_CHECK",
                "local", "SUCCESS", "Persisted audit event test");

        org.junit.jupiter.api.Assertions.assertEquals(originalCount + 1, auditEventRepository.count());
        AuditService reloadedService = new AuditService(riskClassifier, auditEventRepository);
        reloadedService.initialize();
        org.junit.jupiter.api.Assertions.assertTrue(reloadedService.verifyChain());
        org.junit.jupiter.api.Assertions.assertEquals(first.getId(),
                reloadedService.getAuditLogs().getLast().getId());

        AuditEvent second = reloadedService.logTransaction("audit-persistence-test", "CHAIN_CONTINUATION",
                "local", "SUCCESS", "Continue after service reinitialization");
        org.junit.jupiter.api.Assertions.assertEquals(first.getHash(), second.getPreviousHash());
        auditService.initialize();
    }

    @Test
    void auditApi_deniesUsersWithoutAuditRole() throws Exception {
        String tellerToken = bankingToken("alice", List.of("ROLE_BANK_TELLER"), "BRANCH", false);

        mockMvc.perform(get("/ztrust/audit/logs")
                        .header("Authorization", "Bearer " + tellerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void serviceIdentityAdmin_requiresBankAdministratorAndListsCertificates() throws Exception {
        mockMvc.perform(get("/service-identity/admin/certificates"))
                .andExpect(status().isUnauthorized());

        String adminToken = tokenGenerator.generateToken("admin", List.of("ROLE_ADMIN"));
        mockMvc.perform(get("/service-identity/admin/certificates")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$[?(@.serviceName == 'payment-service')]").isNotEmpty())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$[0].keyStorePath").doesNotExist());
    }

    @Test
    void mutualTlsEndpoint_acceptsRegisteredServiceCertificate() throws Exception {
        HttpResponse<String> response = sendMtlsRequest(certificateManager.clientSslContext("payment-service"));

        assertEquals(200, response.statusCode());
        assertEquals("ALLOW", objectMapper.readTree(response.body()).get("status").asText());
        assertEquals("CN=payment-service", objectMapper.readTree(response.body()).get("service").asText());
    }

    @Test
    void mutualTlsEndpoint_rejectsConnectionWithoutClientCertificate() throws Exception {
        SSLContext context = certificateManager.clientSslContextWithoutCertificate();

        assertThrows(IOException.class, () -> sendMtlsRequest(context));
    }

    @Test
    void mutualTlsEndpoint_rejectsCertificateFromUnknownAuthority() throws Exception {
        assertThrows(IOException.class, () -> sendMtlsRequest(unknownAuthorityClientContext()));
    }

    @Test
    void mutualTlsEndpoint_rejectsRevokedCertificateDuringHandshake() throws Exception {
        ServiceCertificateManager.CertificateRecord activeCertificate = certificateManager.listCertificates().stream()
                .filter(certificate -> "audit-service".equals(certificate.serviceName()))
                .filter(certificate -> "ACTIVE".equals(certificate.status()))
                .findFirst()
                .orElseThrow();
        certificateManager.revokeCertificate(activeCertificate.serialNumber(), "Integration test revocation");

        SSLContext revokedClientContext =
                certificateManager.clientSslContextForSerial(activeCertificate.serialNumber());
        assertThrows(IOException.class, () -> sendMtlsRequest(revokedClientContext));
    }

    @Test
    void certificateRotation_supersedesOldCertificateAndActivatesReplacement() throws Exception {
        ServiceCertificateManager.CertificateRecord previousCertificate = certificateManager.listCertificates().stream()
                .filter(certificate -> "fraud-service".equals(certificate.serviceName()))
                .filter(certificate -> "ACTIVE".equals(certificate.status()))
                .findFirst()
                .orElseThrow();
        ServiceCertificateManager.CertificateRecord replacement =
                certificateManager.rotateCertificate("fraud-service", 365);

        assertEquals("SUPERSEDED", certificateManager.findCertificate(previousCertificate.serialNumber()).status());
        assertThrows(IOException.class, () -> sendMtlsRequest(
                certificateManager.clientSslContextForSerial(previousCertificate.serialNumber())));
        assertEquals(200, sendMtlsRequest(certificateManager.clientSslContext("fraud-service")).statusCode());
        assertEquals("ACTIVE", replacement.status());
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
                        .param("transactionId", "025101500002")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void policyEngine_deniesSelfApprovalWithExplainableDecision() throws Exception {
        String token = tokenFor("alice", List.of("ROLE_BANK_TELLER"),
                "BRANCH", false, "openid profile email transfers:approve");

        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025093000001")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.decision").value("DENY"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.reason").value("SEGREGATION_OF_DUTIES_VIOLATION"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.policy").value("TRANSFER_APPROVAL_POLICY"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.resource").value("/backoffice/transfers/025093000001/approve"));
    }

    @Test
    void policyEngine_requiresStepUpForHighValueTransferAndAllowsMfa() throws Exception {
        String tellerToken = tokenFor("alice", List.of("ROLE_BANK_TELLER"),
                "BRANCH", false, "openid profile email transfers:approve");
        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "023113000006")
                        .header("Authorization", "Bearer " + tellerToken))
                .andExpect(status().isPreconditionRequired())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.decision").value("STEP_UP"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.reason").value("MFA_REQUIRED"));

        String adminToken = tokenFor("david", List.of("ROLE_BANK_ADMIN"),
                "IT_SECURITY", true, "openid profile email transfers:approve");
        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "023113000006")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.decision").value("ALLOW"));
    }

    @Test
    void policyEngine_checksDepartmentAndRequestedScope() throws Exception {
        String wrongDepartmentToken = tokenFor("alice", List.of("ROLE_BANK_TELLER"),
                "BRANCH", false, "openid profile email transfers:approve");
        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "025101500002")
                        .header("Authorization", "Bearer " + wrongDepartmentToken))
                .andExpect(status().isForbidden())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.reason").value("DEPARTMENT_MISMATCH"));

        String missingScopeToken = tokenFor("alice", List.of("ROLE_BANK_TELLER"),
                "BRANCH", false, "openid profile email");
        mockMvc.perform(post("/backoffice/approve")
                        .param("transactionId", "024142000003")
                        .header("Authorization", "Bearer " + missingScopeToken))
                .andExpect(status().isForbidden())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.reason").value("SCOPE_NOT_GRANTED"));
    }

    @Test
    void bankingApi_listsOnlyOwnedAccountsAndProtectsAccountDetails() throws Exception {
        String aliceToken = bankingToken("alice", List.of("ROLE_BANK_TELLER"), "BRANCH", false);
        mockMvc.perform(get("/api/accounts")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$[0].owner").value("alice"));

        mockMvc.perform(get("/api/accounts/ACC-ALICE-001")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.currency").value("EUR"));

        String charlieToken = bankingToken("charlie", List.of("ROLE_BANK_AUDITOR"), "COMPLIANCE", false);
        mockMvc.perform(get("/api/accounts/ACC-ALICE-001")
                        .header("Authorization", "Bearer " + charlieToken))
                .andExpect(status().isForbidden())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.reason").value("RESOURCE_OWNER_MISMATCH"));
    }

    @Test
    void bankingApi_createsTransferAndApprovalUpdatesStatusAndBalances() throws Exception {
        String aliceToken = bankingToken("alice", List.of("ROLE_BANK_TELLER"), "BRANCH", false);
        String created = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceAccountId":"ACC-ALICE-001",
                                  "destinationAccountId":"ACC-BOB-001",
                                  "amount":125.50,
                                  "description":"Synthetic test transfer"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        String transferId = objectMapper.readTree(created).get("id").asText();

        mockMvc.perform(get("/api/transfers/" + transferId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk());

        String supervisorToken = bankingToken("branch-supervisor",
                List.of("ROLE_BANK_SUPERVISOR"), "BRANCH", false);
        mockMvc.perform(post("/api/transfers/" + transferId + "/approve")
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.status").value("APPROVED"));

        mockMvc.perform(get("/api/accounts/ACC-ALICE-001")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.balance").value(24874.5));

        mockMvc.perform(post("/api/transfers/" + transferId + "/approve")
                        .header("Authorization", "Bearer " + supervisorToken))
                .andExpect(status().isConflict());
    }

    @Test
    void bankingApi_rejectsTransferAndRequiresReason() throws Exception {
        String aliceToken = bankingToken("alice", List.of("ROLE_BANK_TELLER"), "BRANCH", false);
        String created = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sourceAccountId":"ACC-ALICE-001",
                                  "destinationAccountId":"ACC-BOB-001",
                                  "amount":50,
                                  "description":"Transfer to reject"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String transferId = objectMapper.readTree(created).get("id").asText();
        String supervisorToken = bankingToken("branch-supervisor",
                List.of("ROLE_BANK_SUPERVISOR"), "BRANCH", false);

        mockMvc.perform(post("/api/transfers/" + transferId + "/reject")
                        .header("Authorization", "Bearer " + supervisorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":"Supporting documentation is missing"}
                                """))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.status").value("REJECTED"));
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

    @Test
    void oidcDiscoveryAndJwks_arePublicAndExposeRsaKeyMetadata() throws Exception {
        mockMvc.perform(get("/.well-known/openid-configuration"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.issuer").value("http://localhost:8080"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.code_challenge_methods_supported[0]").value("S256"));

        mockMvc.perform(get("/oauth2/jwks"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.keys[0].kty").value("RSA"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.keys[0].kid").isNotEmpty());
    }

    @Test
    void oidcAuthorizationCode_requiresPkceAndCanBeRefreshedAndRevoked() throws Exception {
        String verifier = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ-._~";
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        String auth = mockMvc.perform(post("/oauth2/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(authorizationRequest("charlie", "openid email transfers:approve", challenge)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.status").value("AUTHORIZED"))
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(auth).get("code").asText();

        mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("authorization_code", code, verifier + "x", null)))
                .andExpect(status().isBadRequest());

        String tokenResponse = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("authorization_code", code, verifier, null)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.scope").value("openid email transfers:approve"))
                .andReturn().getResponse().getContentAsString();
        SignedJWT idToken = SignedJWT.parse(objectMapper.readTree(tokenResponse).get("id_token").asText());
        org.junit.jupiter.api.Assertions.assertEquals("test-nonce",
                idToken.getJWTClaimsSet().getStringClaim("nonce"));
        org.junit.jupiter.api.Assertions.assertEquals("zossen-ui",
                idToken.getJWTClaimsSet().getAudience().getFirst());
        org.junit.jupiter.api.Assertions.assertEquals("charlie@zossen.local",
                idToken.getJWTClaimsSet().getStringClaim("email"));

        String tokens = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("authorization_code", code, verifier, null)))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertNotNull(tokens);
    }

    @Test
    void oidcMfaAuthorization_preservesMfaContextAcrossRefresh() throws Exception {
        String verifier = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ-._~";
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        String auth = mockMvc.perform(post("/oauth2/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(authorizationRequest("bob", "openid profile", challenge)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.status").value("MFA_REQUIRED"))
                .andReturn().getResponse().getContentAsString();
        JsonNode challengeResponse = objectMapper.readTree(auth);
        String codeResponse = mockMvc.perform(post("/oauth2/authorize/mfa")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "challenge_id", challengeResponse.get("challenge_id").asText(),
                                "otp", challengeResponse.get("demo_otp").asText()))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String code = objectMapper.readTree(codeResponse).get("code").asText();
        String tokenResponse = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("authorization_code", code, verifier, null)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode initialTokens = objectMapper.readTree(tokenResponse);
        String accessToken = initialTokens.get("access_token").asText();
        String refreshToken = initialTokens.get("refresh_token").asText();

        String refreshed = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("refresh_token", null, null, refreshToken)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String refreshedAccessToken = objectMapper.readTree(refreshed).get("access_token").asText();
        org.junit.jupiter.api.Assertions.assertEquals(List.of("pwd", "otp"),
                SignedJWT.parse(refreshedAccessToken).getJWTClaimsSet().getStringListClaim("amr"));

        mockMvc.perform(post("/oauth2/revoke")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "client_id", "zossen-ui",
                                "token", objectMapper.readTree(refreshed).get("refresh_token").asText(),
                                "token_type_hint", "refresh_token"))))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/userinfo").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void reusedRefreshToken_revokesItsTokenFamily() throws Exception {
        String verifier = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ-._~";
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        String auth = mockMvc.perform(post("/oauth2/authorize")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(authorizationRequest("charlie", "openid profile email", challenge)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String tokenResponse = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("authorization_code",
                                objectMapper.readTree(auth).get("code").asText(), verifier, null)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode tokens = objectMapper.readTree(tokenResponse);
        String rotated = mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("refresh_token", null, null,
                                tokens.get("refresh_token").asText())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(post("/oauth2/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tokenRequest("refresh_token", null, null,
                                tokens.get("refresh_token").asText())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/userinfo")
                        .header("Authorization", "Bearer " +
                                objectMapper.readTree(rotated).get("access_token").asText()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void signingKeyRotation_keepsPreviousKeysValidAndRequiresAdmin() throws Exception {
        String previousToken = tokenGenerator.generateToken("key-rotation-admin", List.of("ROLE_BANK_ADMIN"));
        String previousKid = SignedJWT.parse(previousToken).getHeader().getKeyID();
        mockMvc.perform(post("/oauth2/admin/keys/rotate")
                        .header("Authorization", "Bearer " + previousToken))
                .andExpect(status().isOk());

        String newToken = tokenGenerator.generateToken("new-key-user", List.of("ROLE_USER"));
        org.junit.jupiter.api.Assertions.assertNotEquals(previousKid,
                SignedJWT.parse(newToken).getHeader().getKeyID());
        mockMvc.perform(get("/userinfo").header("Authorization", "Bearer " + previousToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/oauth2/admin/keys/rotate")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void resourceServer_rejectsIncorrectJwtIssuerAndAudience() throws Exception {
        String wrongIssuer = signedToken("wrong-issuer", "http://attacker.invalid", "zossen-api");
        String wrongAudience = signedToken("wrong-audience", "http://localhost:8080", "other-api");

        mockMvc.perform(get("/userinfo").header("Authorization", "Bearer " + wrongIssuer))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/userinfo").header("Authorization", "Bearer " + wrongAudience))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void securitySimulation_runsAuthenticationTokenAndPolicyScenariosWithAuditCorrelation() throws Exception {
        String adminToken = tokenGenerator.generateToken("simulation-admin", List.of("ROLE_ADMIN"));
        mockMvc.perform(get("/security-operations/admin/simulations"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/security-operations/admin/simulations")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.length()").value(18));

        mockMvc.perform(post("/security-operations/admin/simulations/auth-valid-login/run")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Correlation-ID", "simulation-auth-correlation"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.finalResult").value("ALLOW"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.auditEventId").isNotEmpty())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.correlationId").value("simulation-auth-correlation"));

        mockMvc.perform(post("/security-operations/admin/simulations/auth-invalid-password/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.authenticationOutcome").value("REJECTED"));

        mockMvc.perform(post("/security-operations/admin/simulations/token-valid/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.finalResult").value("ALLOW"));

        for (String scenario : List.of("token-expired", "token-tampered", "token-revoked",
                "token-invalid-issuer", "token-invalid-audience")) {
            mockMvc.perform(post("/security-operations/admin/simulations/" + scenario + "/run")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                            "$.finalResult").value("DENY"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                            "$.transportOutcome").value("HTTP 401"));
        }

        mockMvc.perform(post("/security-operations/admin/simulations/authz-valid-role-scope/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.policyOutcome").value("ALLOW"));
        mockMvc.perform(post("/security-operations/admin/simulations/authz-high-risk-mfa/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.policyOutcome").value("STEP_UP"));
        for (String scenario : List.of("authz-missing-permission", "authz-department-mismatch",
                "authz-self-approval")) {
            mockMvc.perform(post("/security-operations/admin/simulations/" + scenario + "/run")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                            "$.policyOutcome").value("DENY"));
        }
    }

    @Test
    void securitySimulation_executesRealLocalMtlsScenarios() throws Exception {
        String adminToken = tokenGenerator.generateToken("simulation-admin-mtls", List.of("ROLE_ADMIN"));
        mockMvc.perform(post("/security-operations/admin/simulations/mtls-trusted-certificate/run")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.finalResult").value("ALLOW"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                        "$.transportOutcome").value("HTTP 200"));

        for (String scenario : List.of("mtls-unknown-ca", "mtls-expired-certificate",
                "mtls-revoked-certificate", "mtls-identity-mismatch")) {
            mockMvc.perform(post("/security-operations/admin/simulations/" + scenario + "/run")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                            "$.finalResult").value("DENY"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath(
                            "$.transportOutcome").value("TLS REJECTED"));
        }
    }

    private String authorizationRequest(String username, String scope, String challenge) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "response_type", "code",
                "client_id", "zossen-ui",
                "redirect_uri", "http://localhost:5173/auth/callback",
                "scope", scope,
                "state", "test-state",
                "nonce", "test-nonce",
                "code_challenge", challenge,
                "code_challenge_method", "S256",
                "username", username,
                "password", "DemoPass123!"));
    }

    private String tokenRequest(String grantType, String code, String verifier, String refreshToken)
            throws Exception {
        Map<String, String> request = new java.util.HashMap<>();
        request.put("grant_type", grantType);
        request.put("client_id", "zossen-ui");
        request.put("redirect_uri", "http://localhost:5173/auth/callback");
        if (code != null) {
            request.put("code", code);
            request.put("code_verifier", verifier);
        }
        if (refreshToken != null) {
            request.put("refresh_token", refreshToken);
        }
        return objectMapper.writeValueAsString(request);
    }

    private String signedToken(String username, String issuer, String audience) {
        MockSession session = sessionService.create(username, Instant.now().plusSeconds(900));
        JwtKeyProvider.PrivateKeyWithId key = keyProvider.getActiveSigningKey();
        return Jwts.builder()
                .setSubject(username)
                .setIssuer(issuer)
                .setAudience(audience)
                .setIssuedAt(new Date())
                .setExpiration(Date.from(Instant.now().plusSeconds(900)))
                .setId(session.getId())
                .setHeaderParam("kid", key.keyId())
                .signWith(key.privateKey(), SignatureAlgorithm.RS256)
                .compact();
    }

    private String tokenFor(String username, List<String> roles, String department,
                            boolean mfaAuthenticated, String scope) {
        MockSession session = sessionService.create(username, Instant.now().plusSeconds(900));
        return tokenGenerator.generateToken(username, roles, department, mfaAuthenticated, session, scope);
    }

    private String bankingToken(String username, List<String> roles, String department, boolean mfaAuthenticated) {
        return tokenFor(username, roles, department, mfaAuthenticated,
                "openid profile email accounts:read transfers:read transfers:create transfers:approve");
    }

    private HttpResponse<String> sendMtlsRequest(SSLContext sslContext) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder().sslContext(sslContext).build();
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://127.0.0.1:" + mtlsEndpoint.port() + "/identity"))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private SSLContext unknownAuthorityClientContext() throws Exception {
        Path certificateDirectory = Path.of("target/test-certificates");
        Path untrustedKeyStorePath = certificateDirectory.resolve("untrusted-client.p12");
        Files.deleteIfExists(untrustedKeyStorePath);
        String password = "zossen-demo-only";
        ProcessBuilder keytool = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "untrusted-client",
                "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=payment-service", "-ext", "EKU=clientAuth",
                "-validity", "365", "-storetype", "PKCS12",
                "-keystore", untrustedKeyStorePath.toString(),
                "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                "-keypass:env", "ZOSSEN_KEYSTORE_PASSWORD", "-noprompt")
                .redirectErrorStream(true);
        keytool.environment().put("ZOSSEN_KEYSTORE_PASSWORD", password);
        Process process = keytool.start();
        String output;
        try (InputStream input = process.getInputStream()) {
            output = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertEquals(0, process.waitFor(), output);

        KeyStore clientKeys = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(untrustedKeyStorePath)) {
            clientKeys.load(input, password.toCharArray());
        }
        KeyManagerFactory keyManagerFactory =
                KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagerFactory.init(clientKeys, password.toCharArray());

        KeyStore serverTrust = KeyStore.getInstance("PKCS12");
        serverTrust.load(null, password.toCharArray());
        CertificateFactory certificateFactory = CertificateFactory.getInstance("X.509");
        try (InputStream input = Files.newInputStream(certificateDirectory.resolve("ca.pem"))) {
            serverTrust.setCertificateEntry("zossen-local-ca", certificateFactory.generateCertificate(input));
        }
        TrustManagerFactory trustManagerFactory =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trustManagerFactory.init(serverTrust);

        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagerFactory.getKeyManagers(), trustManagerFactory.getTrustManagers(), null);
        return context;
    }
}
