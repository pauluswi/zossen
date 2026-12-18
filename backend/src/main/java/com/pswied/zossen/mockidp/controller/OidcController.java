package com.pswied.zossen.mockidp.controller;

import com.pswied.zossen.mockidp.OidcService;
import com.pswied.zossen.mockidp.OidcDtos.AuthorizationMfaRequest;
import com.pswied.zossen.mockidp.OidcDtos.AuthorizationRequest;
import com.pswied.zossen.mockidp.OidcDtos.AuthorizationResponse;
import com.pswied.zossen.mockidp.OidcDtos.RevocationRequest;
import com.pswied.zossen.mockidp.OidcDtos.TokenRequest;
import com.pswied.zossen.mockidp.OidcDtos.TokenResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class OidcController {

    private final OidcService oidcService;

    public OidcController(OidcService oidcService) {
        this.oidcService = oidcService;
    }

    @GetMapping("/.well-known/openid-configuration")
    public Map<String, Object> discovery() {
        return oidcService.discoveryDocument();
    }

    @GetMapping("/oauth2/jwks")
    public Map<String, Object> jwks() {
        return oidcService.jwksDocument();
    }

    @PostMapping("/oauth2/authorize")
    public AuthorizationResponse authorize(@RequestBody AuthorizationRequest request) {
        return oidcService.authorize(request);
    }

    @PostMapping("/oauth2/authorize/mfa")
    public AuthorizationResponse authorizeMfa(@RequestBody AuthorizationMfaRequest request) {
        return oidcService.completeAuthorizationMfa(request);
    }

    @PostMapping("/oauth2/token")
    public TokenResponse token(@RequestBody TokenRequest request) {
        return oidcService.exchange(request);
    }

    @PostMapping("/oauth2/revoke")
    public ResponseEntity<Void> revoke(@RequestBody RevocationRequest request) {
        oidcService.revoke(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/userinfo")
    public Map<String, Object> userInfo(@AuthenticationPrincipal Jwt jwt) {
        return oidcService.userInfo(jwt);
    }

    @PostMapping("/oauth2/admin/keys/rotate")
    public Map<String, String> rotateSigningKey(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("kid", oidcService.rotateSigningKey(jwt.getSubject()));
    }
}
