// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.authorization.support;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Instant;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.util.ClassUtils;

/**
 * Decodificador de token substituto ({@code org.springframework.security.oauth2.jwt.JwtDecoder}) para os testes de
 * aceitação da feature 005-marcacao-e-remocao-de-fraude-em-autorizacao (plano, D-3 e D-15).
 *
 * <p>Conhece só tokens fictícios, sem assinatura nem segredo:
 * <ul>
 *   <li>{@link #AUTHORIZED_TOKEN}: chamador autenticado com o escopo {@link #FRAUD_MARKING_SCOPE} (a permissão própria
 *       da marcação e remoção de fraude, BR-13);
 *   <li>{@link #NO_PERMISSION_TOKEN}: chamador autenticado, mas só com outro escopo ({@link #OTHER_SCOPE});
 *   <li>{@link #ACCOUNT_SUMMARY_TOKEN} (feature 007-consulta-de-conta-e-resumo-de-autorizacoes, D-8): usuário
 *       autenticado com o escopo {@link #ACCOUNT_SUMMARY_SCOPE}, a permissão própria da consulta de conta e resumo de
 *       autorizações (BR-10);
 *   <li>{@link #ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN} (feature 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela,
 *       BR-10): usuário autenticado com os dois escopos, {@link #ACCOUNT_SUMMARY_SCOPE} e {@link #FRAUD_MARKING_SCOPE};
 *   <li>qualquer outro token é inválido ({@code BadJwtException}), o que a cadeia de segurança trata como não
 *       autenticado (AC-18).
 * </ul>
 *
 * <p><b>Por que reflexão.</b> As classes de JWT do Spring Security vêm de {@code spring-boot-starter-oauth2-resource-server},
 * dependência que a tarefa T-05 acrescenta ao {@code pom.xml}; até lá elas não estão no classpath. Para os testes
 * compilarem e rodarem antes e depois dessa tarefa, este substituto não cita esses tipos no código: o decodificador é
 * um {@link Proxy} da interface carregada pelo nome, e o {@code Jwt} é montado pelo seu construtor público
 * ({@code Jwt.withTokenValue(...)...build()}). O {@link Registrar}, importado pela configuração do teste, registra o
 * bean {@code @Primary} com o tipo {@code JwtDecoder} só quando a interface existe; sem ela, não registra nada.
 * Quando a dependência estiver no {@code pom.xml}, esta classe pode passar a implementar {@code JwtDecoder}
 * diretamente, sem mudar os testes.
 */
public final class StubJwtDecoder implements InvocationHandler {

    /** A permissão própria da operação {@code mark-authorization-fraud} (autoridade {@code SCOPE_fraud-marking}). */
    public static final String FRAUD_MARKING_SCOPE = "fraud-marking";

    /** Outro escopo qualquer, que não dá acesso à marcação de fraude. */
    public static final String OTHER_SCOPE = "authorization-read";

    /** Token fictício do sistema de Gestão de fraude, com o escopo {@link #FRAUD_MARKING_SCOPE}. */
    public static final String AUTHORIZED_TOKEN = "token-ficticio-gestao-de-fraude";

    /** Token fictício de um chamador autenticado sem o escopo {@link #FRAUD_MARKING_SCOPE}. */
    public static final String NO_PERMISSION_TOKEN = "token-ficticio-sem-permissao";

    /**
     * A permissão própria da consulta de conta e resumo de autorizações (feature 007, autoridade
     * {@code SCOPE_account-authorization-summary}).
     */
    public static final String ACCOUNT_SUMMARY_SCOPE = "account-authorization-summary";

    /** Token fictício de um usuário da consulta de autorizações, com o escopo {@link #ACCOUNT_SUMMARY_SCOPE}. */
    public static final String ACCOUNT_SUMMARY_TOKEN = "token-ficticio-consulta-de-conta-e-resumo";

    /**
     * Os dois escopos do usuário do detalhe da autorização que pode marcar fraude (feature
     * 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela, BR-10, DEC-0178): a permissão da consulta (007) e a da
     * marcação de fraude (005), separados por espaço, como o provedor os envia no claim {@code scope}.
     */
    public static final String ACCOUNT_SUMMARY_FRAUD_MARKING_SCOPES = ACCOUNT_SUMMARY_SCOPE + " " + FRAUD_MARKING_SCOPE;

    /**
     * Token fictício de um usuário da consulta de autorizações que também tem a permissão de marcação de fraude
     * (feature 009), com os escopos {@link #ACCOUNT_SUMMARY_FRAUD_MARKING_SCOPES}.
     */
    public static final String ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN = "token-ficticio-consulta-e-marcacao-de-fraude";

    /** Um token que este decodificador não reconhece (inválido). */
    public static final String INVALID_TOKEN = "token-ficticio-invalido";

    /** Nome do bean registrado por {@link Registrar}. */
    public static final String BEAN_NAME = "stubJwtDecoder";

    static final String JWT_DECODER_CLASS = "org.springframework.security.oauth2.jwt.JwtDecoder";
    static final String JWT_CLASS = "org.springframework.security.oauth2.jwt.Jwt";
    static final String BAD_JWT_EXCEPTION_CLASS = "org.springframework.security.oauth2.jwt.BadJwtException";

    private static final String SUBJECT = "gestao-de-fraude";
    private static final String ACCOUNT_SUMMARY_SUBJECT = "usuario-ficticio-consulta-de-autorizacoes";
    private static final String ACCOUNT_SUMMARY_FRAUD_MARKING_SUBJECT = "usuario-ficticio-consulta-e-marcacao-de-fraude";
    private static final Instant ISSUED_AT = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant EXPIRES_AT = Instant.parse("2099-12-31T23:59:59Z");

    private StubJwtDecoder() {
    }

    /** Verdadeiro quando a interface {@code JwtDecoder} está no classpath. */
    public static boolean isAvailable() {
        return ClassUtils.isPresent(JWT_DECODER_CLASS, classLoader());
    }

    /** Um novo decodificador substituto, que implementa {@code JwtDecoder}; exige {@link #isAvailable()}. */
    public static Object create() {
        Class<?> decoderType = load(JWT_DECODER_CLASS);
        return Proxy.newProxyInstance(decoderType.getClassLoader(), new Class<?>[] {decoderType},
                new StubJwtDecoder());
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        String name = method.getName();
        int arity = args == null ? 0 : args.length;
        if ("decode".equals(name) && arity == 1) {
            return decode((String) args[0]);
        }
        if ("toString".equals(name) && arity == 0) {
            return "StubJwtDecoder";
        }
        if ("hashCode".equals(name) && arity == 0) {
            return System.identityHashCode(proxy);
        }
        if ("equals".equals(name) && arity == 1) {
            return proxy == args[0];
        }
        throw new UnsupportedOperationException("StubJwtDecoder não implementa " + method);
    }

    /** O {@code Jwt} do token fictício; um token desconhecido é inválido. */
    private static Object decode(String token) {
        if (AUTHORIZED_TOKEN.equals(token)) {
            return jwt(token, FRAUD_MARKING_SCOPE);
        }
        if (NO_PERMISSION_TOKEN.equals(token)) {
            return jwt(token, OTHER_SCOPE);
        }
        if (ACCOUNT_SUMMARY_TOKEN.equals(token)) {
            return jwt(token, ACCOUNT_SUMMARY_SCOPE, ACCOUNT_SUMMARY_SUBJECT);
        }
        if (ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN.equals(token)) {
            return jwt(token, ACCOUNT_SUMMARY_FRAUD_MARKING_SCOPES, ACCOUNT_SUMMARY_FRAUD_MARKING_SUBJECT);
        }
        throw invalidToken();
    }

    /** {@code Jwt.withTokenValue(token).header("alg", "none").subject(...).claim("scope", scope)...build()}. */
    private static Object jwt(String token, String scope) {
        return jwt(token, scope, SUBJECT);
    }

    /** Como {@link #jwt(String, String)}, com o sujeito dado. */
    private static Object jwt(String token, String scope, String subject) {
        Object builder = invokeStatic(load(JWT_CLASS), "withTokenValue", new Class<?>[] {String.class}, token);
        builder = call(builder, "header", new Class<?>[] {String.class, Object.class}, "alg", "none");
        builder = call(builder, "subject", new Class<?>[] {String.class}, subject);
        builder = call(builder, "claim", new Class<?>[] {String.class, Object.class}, "scope", scope);
        builder = call(builder, "issuedAt", new Class<?>[] {Instant.class}, ISSUED_AT);
        builder = call(builder, "expiresAt", new Class<?>[] {Instant.class}, EXPIRES_AT);
        return call(builder, "build", new Class<?>[0]);
    }

    /** {@code new BadJwtException(...)}: token não reconhecido. */
    private static RuntimeException invalidToken() {
        try {
            return (RuntimeException) load(BAD_JWT_EXCEPTION_CLASS).getConstructor(String.class)
                    .newInstance("Token fictício inválido");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Não foi possível criar BadJwtException", e);
        }
    }

    private static Object invokeStatic(Class<?> type, String name, Class<?>[] types, Object... args) {
        try {
            return type.getMethod(name, types).invoke(null, args);
        } catch (InvocationTargetException e) {
            throw rethrow(e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Não foi possível chamar " + type.getName() + "." + name, e);
        }
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) {
        try {
            return target.getClass().getMethod(name, types).invoke(target, args);
        } catch (InvocationTargetException e) {
            throw rethrow(e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Não foi possível chamar " + target.getClass().getName() + "." + name, e);
        }
    }

    private static RuntimeException rethrow(InvocationTargetException e) {
        Throwable cause = e.getCause();
        if (cause instanceof RuntimeException runtime) {
            return runtime;
        }
        if (cause instanceof Error error) {
            throw error;
        }
        return new IllegalStateException(cause);
    }

    private static Class<?> load(String className) {
        try {
            return ClassUtils.forName(className, classLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(className + " não está no classpath", e);
        }
    }

    private static ClassLoader classLoader() {
        return StubJwtDecoder.class.getClassLoader();
    }

    /**
     * Registra o decodificador substituto como bean {@code @Primary} do tipo {@code JwtDecoder}, antes das
     * autoconfigurações (que então não criam o decodificador da JWKS). Sem a interface no classpath, não registra
     * nada. Uso: {@code @Import(StubJwtDecoder.Registrar.class)} na configuração do teste.
     */
    public static final class Registrar implements ImportBeanDefinitionRegistrar {

        @Override
        public void registerBeanDefinitions(AnnotationMetadata importingClassMetadata,
                BeanDefinitionRegistry registry) {
            if (!isAvailable() || registry.containsBeanDefinition(BEAN_NAME)) {
                return;
            }
            RootBeanDefinition definition = new RootBeanDefinition(load(JWT_DECODER_CLASS));
            definition.setInstanceSupplier(StubJwtDecoder::create);
            definition.setPrimary(true);
            registry.registerBeanDefinition(BEAN_NAME, definition);
        }
    }
}
