// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.authorization.support;

import java.time.Instant;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * Decodificador de token substituto para os testes de aceitação da feature
 * 006-estrutura-e-indice-dos-registros-de-fraude (plano, D-9 e "Test strategy").
 *
 * <p>Registrado como {@code @Primary} pela configuração do teste, substitui o decodificador da JWKS do provedor de
 * identidade corporativo, sem rede, assinatura nem segredo. Conhece só tokens fictícios:
 * <ul>
 *   <li>{@link #FRAUD_MANAGEMENT_TOKEN}: o sistema de Gestão de fraude (EXT-1), autenticado e com o escopo
 *       {@link #FRAUD_RECORD_QUERY_SCOPE}, a permissão própria da consulta dos Registros de fraude (BR-12);</li>
 *   <li>{@link #ANALYST_TOKEN}: um analista da área de Gestão de fraude, autenticado, mas só com outro escopo
 *       ({@link #ANALYST_SCOPE}), sem a permissão da consulta (AC-22);</li>
 *   <li>qualquer outro token é inválido ({@link BadJwtException}), o que a cadeia de segurança trata como não
 *       autenticado (AC-22).</li>
 * </ul>
 */
public class FraudRecordQueryJwtDecoder implements JwtDecoder {

    /** A permissão própria da operação {@code search-fraud-records} (autoridade {@code SCOPE_fraud-record-query}). */
    public static final String FRAUD_RECORD_QUERY_SCOPE = "fraud-record-query";

    /** Escopo do analista: autenticado pelo provedor corporativo, mas sem acesso à consulta. */
    public static final String ANALYST_SCOPE = "fraud-analysis";

    /** Token fictício do sistema de Gestão de fraude, com o escopo {@link #FRAUD_RECORD_QUERY_SCOPE}. */
    public static final String FRAUD_MANAGEMENT_TOKEN = "token-ficticio-gestao-de-fraude-consulta";

    /** Token fictício de um analista da Gestão de fraude, autenticado sem o escopo da consulta. */
    public static final String ANALYST_TOKEN = "token-ficticio-analista-gestao-de-fraude";

    /** Um token que este decodificador não reconhece (inválido). */
    public static final String INVALID_TOKEN = "token-ficticio-invalido";

    private static final Instant ISSUED_AT = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant EXPIRES_AT = Instant.parse("2099-12-31T23:59:59Z");

    @Override
    public Jwt decode(String token) throws JwtException {
        if (FRAUD_MANAGEMENT_TOKEN.equals(token)) {
            return jwt(token, "gestao-de-fraude", FRAUD_RECORD_QUERY_SCOPE);
        }
        if (ANALYST_TOKEN.equals(token)) {
            return jwt(token, "analista-gestao-de-fraude", ANALYST_SCOPE);
        }
        throw new BadJwtException("Token fictício inválido");
    }

    private static Jwt jwt(String token, String subject, String scope) {
        return Jwt.withTokenValue(token)
                .header("alg", "none")
                .subject(subject)
                .claim("scope", scope)
                .issuedAt(ISSUED_AT)
                .expiresAt(EXPIRES_AT)
                .build();
    }
}
