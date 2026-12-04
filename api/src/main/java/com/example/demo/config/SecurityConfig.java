package com.example.demo.config;

import jakarta.servlet.http.HttpServletRequest;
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

    /** Path of the operation search-fraud-records (feature 006). */
    static final String FRAUD_RECORD_SEARCH_PATH = "/api/fraud-records/search";

    /** The caller's own permission for the search: the scope "fraud-record-query" of the corporate identity provider. */
    static final String FRAUD_RECORD_QUERY_SCOPE = "fraud-record-query";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        AuthenticationEntryPoint unauthenticated = (request, response, exception) ->
                writeFailure(response, HttpStatus.UNAUTHORIZED, "unauthenticated", "UNAUTHENTICATED CALLER");
        AccessDeniedHandler forbidden = (request, response, exception) ->
                writeFailure(response, HttpStatus.FORBIDDEN, "forbidden", forbiddenMessage(request));

        http.csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(FRAUD_MARKING_PATH).hasAuthority("SCOPE_" + FRAUD_MARKING_SCOPE)
                .requestMatchers(FRAUD_RECORD_SEARCH_PATH).hasAuthority("SCOPE_" + FRAUD_RECORD_QUERY_SCOPE)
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

    /** The 403 message of the protected operation the request addressed (path without the context path). */
    private static String forbiddenMessage(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (path != null && contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        if (path != null && path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (FRAUD_RECORD_SEARCH_PATH.equals(path)) {
            return "CALLER WITHOUT FRAUD RECORD QUERY PERMISSION";
        }
        return "CALLER WITHOUT FRAUD MARKING PERMISSION";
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
