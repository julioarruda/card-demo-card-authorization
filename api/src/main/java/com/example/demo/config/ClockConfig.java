package com.example.demo.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Relogio do sistema (fuso padrao da JVM) usado para a data de relato do Registro de fraude (D-12).
 * Os testes o substituem por um relogio fixavel declarado como {@code @Primary}.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
