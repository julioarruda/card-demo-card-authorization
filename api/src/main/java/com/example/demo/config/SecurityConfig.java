package com.example.demo.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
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
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfig {

    /** Path of the operation mark-authorization-fraud (feature 005). */
    static final String FRAUD_MARKING_PATH = "/api/fraud-markings";

    /** The caller's own permission for the operation: the scope "fraud-marking" of the corporate identity provider. */
    static final String FRAUD_MARKING_SCOPE = "fraud-marking";

    /** Path prefix of the operation interact-account-authorization-summary (feature 007). */
    static final String ACCOUNT_SUMMARY_PREFIX = "/api/account-authorization-summary";

    /** The caller's own permission for the account summary: the scope "account-authorization-summary" (D-8). */
    static final String ACCOUNT_SUMMARY_SCOPE = "account-authorization-summary";

    /** Path prefix of the operation interact-authorization-detail (feature 009); same permission as the summary (D-3). */
    static final String AUTHORIZATION_DETAIL_PREFIX = "/api/authorization-detail";

    private static final String ACCOUNT_SUMMARY_UNAUTHENTICATED = "Usuário não autenticado.";
    private static final String ACCOUNT_SUMMARY_FORBIDDEN =
            "Usuário sem permissão para a consulta de conta e resumo de autorizações.";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        AuthenticationEntryPoint unauthenticated = (request, response, exception) -> {
            if (isAuthorizationDetail(request)) {
                writeScreenFailure(response, HttpStatus.UNAUTHORIZED, "unauthenticated",
                        ACCOUNT_SUMMARY_UNAUTHENTICATED);
                return;
            }
            writeFailure(response, HttpStatus.UNAUTHORIZED, "unauthenticated",
                    isAccountSummary(request) ? ACCOUNT_SUMMARY_UNAUTHENTICATED : "UNAUTHENTICATED CALLER");
        };
        AccessDeniedHandler forbidden = (request, response, exception) -> {
            if (isAuthorizationDetail(request)) {
                writeScreenFailure(response, HttpStatus.FORBIDDEN, "forbidden", ACCOUNT_SUMMARY_FORBIDDEN);
                return;
            }
            writeFailure(response, HttpStatus.FORBIDDEN, "forbidden",
                    isAccountSummary(request) ? ACCOUNT_SUMMARY_FORBIDDEN
                            : "CALLER WITHOUT FRAUD MARKING PERMISSION");
        };

        http.csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(FRAUD_MARKING_PATH).hasAuthority("SCOPE_" + FRAUD_MARKING_SCOPE)
                .requestMatchers(ACCOUNT_SUMMARY_PREFIX + "/**").hasAuthority("SCOPE_" + ACCOUNT_SUMMARY_SCOPE)
                .requestMatchers(AUTHORIZATION_DETAIL_PREFIX + "/**").hasAuthority("SCOPE_" + ACCOUNT_SUMMARY_SCOPE)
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

    /** True for the account summary routes, which have their own failure texts (D-8). */
    private static boolean isAccountSummary(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null && (path.equals(ACCOUNT_SUMMARY_PREFIX) || path.startsWith(ACCOUNT_SUMMARY_PREFIX + "/"));
    }

    /** True for the authorization detail routes, whose failures have the screen shape (D-3). */
    private static boolean isAuthorizationDetail(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path != null
                && (path.equals(AUTHORIZATION_DETAIL_PREFIX) || path.startsWith(AUTHORIZATION_DETAIL_PREFIX + "/"));
    }

    /** Writes the screen-shaped failure body {"message":...,"error_code":...} as JSON. Fixed texts: nothing to escape. */
    private static void writeScreenFailure(HttpServletResponse response, HttpStatus status, String errorCode,
            String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"message\":\"" + message + "\",\"error_code\":\"" + errorCode + "\"}");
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
