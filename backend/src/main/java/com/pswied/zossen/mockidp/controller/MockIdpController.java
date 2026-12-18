package com.pswied.zossen.mockidp.controller;

import com.pswied.zossen.mockidp.MockIdpService;
import com.pswied.zossen.mockidp.MockIdpDtos.AuthenticationResponse;
import com.pswied.zossen.mockidp.MockIdpDtos.LoginRequest;
import com.pswied.zossen.mockidp.MockIdpDtos.MfaVerificationRequest;
import com.pswied.zossen.mockidp.MockIdpDtos.PasswordUpdateRequest;
import com.pswied.zossen.mockidp.MockIdpDtos.SessionResponse;
import com.pswied.zossen.mockidp.MockIdpDtos.UserRequest;
import com.pswied.zossen.mockidp.MockIdpDtos.UserResponse;
import com.pswied.zossen.mockidp.MockIdpDtos.UserUpdateRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/mock-idp")
public class MockIdpController {

    private final MockIdpService mockIdpService;

    public MockIdpController(MockIdpService mockIdpService) {
        this.mockIdpService = mockIdpService;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthenticationResponse> login(@RequestBody LoginRequest request) {
        AuthenticationResponse response = mockIdpService.login(request.username(), request.password());
        return ResponseEntity.status(response.status().equals("MFA_REQUIRED")
                ? HttpStatus.ACCEPTED : HttpStatus.OK).body(response);
    }

    @PostMapping("/mfa/verify")
    public AuthenticationResponse verifyMfa(@RequestBody MfaVerificationRequest request) {
        return mockIdpService.verifyMfa(request.challengeId(), request.otp());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt) {
        mockIdpService.logout(jwt.getId(), jwt.getSubject());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/admin/users")
    public List<UserResponse> listUsers(@AuthenticationPrincipal Jwt jwt) {
        return mockIdpService.listUsers(jwt.getSubject());
    }

    @PostMapping("/admin/users")
    public ResponseEntity<UserResponse> createUser(@RequestBody UserRequest request,
                                                   @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mockIdpService.createUser(request, jwt.getSubject()));
    }

    @PutMapping("/admin/users/{username}")
    public UserResponse updateUser(@PathVariable String username, @RequestBody UserUpdateRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        return mockIdpService.updateUser(username, request, jwt.getSubject());
    }

    @PatchMapping("/admin/users/{username}/password")
    public UserResponse updatePassword(@PathVariable String username,
                                       @RequestBody PasswordUpdateRequest request,
                                       @AuthenticationPrincipal Jwt jwt) {
        return mockIdpService.updatePassword(username, request, jwt.getSubject());
    }

    @GetMapping("/admin/sessions")
    public List<SessionResponse> listSessions(@AuthenticationPrincipal Jwt jwt) {
        return mockIdpService.listSessions(jwt.getSubject());
    }

    @PatchMapping("/admin/sessions/{sessionId}/revoke")
    public ResponseEntity<Map<String, String>> revokeSession(@PathVariable String sessionId,
                                                             @AuthenticationPrincipal Jwt jwt) {
        mockIdpService.revokeSession(sessionId, jwt.getSubject());
        return ResponseEntity.ok(Map.of("status", "REVOKED", "sessionId", sessionId));
    }
}
