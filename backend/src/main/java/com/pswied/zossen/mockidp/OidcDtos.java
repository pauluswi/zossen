package com.pswied.zossen.mockidp;

public final class OidcDtos {

    private OidcDtos() {
    }

    public record AuthorizationRequest(String response_type, String client_id, String redirect_uri,
                                       String scope, String state, String nonce, String code_challenge,
                                       String code_challenge_method, String username, String password) {
    }

    public record AuthorizationResponse(String status, String code, String state, String redirect_uri,
                                        String challenge_id, String demo_otp, String message) {
        public static AuthorizationResponse mfaRequired(String state, String redirectUri,
                                                         String challengeId, String demoOtp) {
            return new AuthorizationResponse("MFA_REQUIRED", null, state, redirectUri,
                    challengeId, demoOtp, "Complete the local simulated MFA challenge.");
        }

        public static AuthorizationResponse authorized(String code, String state, String redirectUri) {
            return new AuthorizationResponse("AUTHORIZED", code, state, redirectUri, null, null, null);
        }
    }

    public record AuthorizationMfaRequest(String challenge_id, String otp) {
    }

    public record TokenRequest(String grant_type, String client_id, String redirect_uri,
                               String code, String code_verifier, String refresh_token) {
    }

    public record TokenResponse(String access_token, String token_type, long expires_in,
                                String refresh_token, String id_token, String scope) {
        public static TokenResponse access(String accessToken, String refreshToken, String idToken, String scope) {
            return new TokenResponse(accessToken, "Bearer", 900, refreshToken, idToken,
                    scope);
        }
    }

    public record RevocationRequest(String client_id, String token, String token_type_hint) {
    }
}
