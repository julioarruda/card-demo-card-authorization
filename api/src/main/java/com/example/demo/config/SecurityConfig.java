package com.example.demo.config;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

@Configuration
public class SecurityConfig {

    /** Path of the operation mark-authorization-fraud (feature 005). */
    static final String FRAUD_MARKING_PATH = "/api/fraud-markings";

    /** The caller's own permission for the operation: the scope "fraud-marking" of the corporate identity provider. */
    static final String FRAUD_MARKING_SCOPE = "fraud-marking";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        AuthenticationEntryPoint unauthenticated = (request, response, exception) ->
                writeFailure(response, HttpStatus.UNAUTHORIZED, "unauthenticated", "UNAUTHENTICATED CALLER");
        AccessDeniedHandler forbidden = (request, response, exception) ->
                writeFailure(response, HttpStatus.FORBIDDEN, "forbidden", "CALLER WITHOUT FRAUD MARKING PERMISSION");

        http.csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(FRAUD_MARKING_PATH).hasAuthority("SCOPE_" + FRAUD_MARKING_SCOPE)
                .anyRequest().permitAll()
            )
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(Customizer.withDefaults())
                .authenticationEntryPoint(unauthenticated)
                .accessDeniedHandler(forbidden)
            )
            .exceptionHandling(handling -> handling
                .authenticationEntryPoint(unauthenticated)
                .accessDeniedHandler(forbidden)
            );

        return http.build();
    }

    /** Writes the failure body {"status":"F","code":...,"message":...} as JSON. Fixed texts: nothing to escape. */
    private static void writeFailure(HttpServletResponse response, HttpStatus status, String code, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"status\":\"F\",\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}
