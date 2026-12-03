// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.service.AuthorizationProcessingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

/**
 * Garante que a aplicação sobe com as propriedades padrão de produção ({@code application.properties},
 * com {@code authorization.receiver-enabled=false}), sem nenhum substituto das portas (nada de
 * {@code FakePortsConfiguration} nem beans {@code @Primary}) e sem habilitar o receptor.
 *
 * <p>Cobre o achado R-1 da revisão: com o receptor desabilitado o contexto falhava na partida com
 * {@code UnsatisfiedDependencyException} por falta de {@code AuthorizationReplySender}, exigido por
 * {@link AuthorizationProcessingService}. Os demais testes não detectavam isso porque injetam as
 * portas falsas. O banco é o H2 em memória do próprio {@code application.properties}.
 */
@SpringBootTest
class ApplicationDefaultContextTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment environment;

    @Test
    @DisplayName("R-1 o contexto sobe com receiver-enabled=false e o AuthorizationProcessingService existe")
    void r1_contextLoadsWithDefaultPropertiesAndProcessingServiceExists() {
        assertThat(environment.getProperty("authorization.receiver-enabled")).isEqualTo("false");
        assertThat(context.getBeansOfType(AuthorizationProcessingService.class)).hasSize(1);
    }
}
