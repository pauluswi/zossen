package com.pswied.zossen.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.http.SessionCreationPolicy;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtClaimMapper jwtClaimMapper;

    public SecurityConfig(JwtClaimMapper jwtClaimMapper) {
        this.jwtClaimMapper = jwtClaimMapper;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(AbstractHttpConfigurer::disable) // Disable CSRF for stateless APIs
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/.well-known/openid-configuration", "/oauth2/jwks",
                        "/oauth2/authorize", "/oauth2/authorize/mfa", "/oauth2/token", "/oauth2/revoke")
                    .permitAll()
                .requestMatchers("/mock-idp/login", "/mock-idp/mfa/verify").permitAll()
                .requestMatchers("/mock-idp/admin/**")
                    .hasAnyAuthority("ROLE_ADMIN", "ROLE_BANK_ADMIN")
                .requestMatchers("/oauth2/admin/**")
                    .hasAnyAuthority("ROLE_ADMIN", "ROLE_BANK_ADMIN")
                .requestMatchers("/service-identity/admin/**")
                    .hasAnyAuthority("ROLE_ADMIN", "ROLE_BANK_ADMIN")
                .requestMatchers("/security-operations/admin/**")
                    .hasAnyAuthority("ROLE_ADMIN", "ROLE_BANK_ADMIN")
                .requestMatchers("/ztrust/audit/**")
                    .hasAnyAuthority("ROLE_AUDITOR", "ROLE_BANK_AUDITOR", "ROLE_ADMIN", "ROLE_BANK_ADMIN")
                .requestMatchers("/userinfo").authenticated()
                .requestMatchers("/mock-idp/logout").authenticated()
                .requestMatchers("/error").permitAll()
                .requestMatchers("/v3/api-docs/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                .anyRequest().authenticated() // Everything else requires a token
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt
                    .jwtAuthenticationConverter(jwtAuthenticationConverter())
                )
            )
            // Add standard security headers
            .headers(headers -> headers
                // Prevents clickjacking
                .frameOptions(frameOptions -> frameOptions.sameOrigin())
                // Enforces HTTPS
                .httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31536000)
                )
                // Sets a basic Content Security Policy
                .contentSecurityPolicy(csp -> csp
                    .policyDirectives("script-src 'self'; object-src 'none';")
                )
            );

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwtClaimMapper);
        return converter;
    }
}
