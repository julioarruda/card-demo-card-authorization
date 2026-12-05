// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

/**
 * Lote do purge (NFR-5; plano, D-3): só existe com {@code authorization.purge-run=true}; roda o purge e encerra o
 * processo com o código da execução (0 ou 16).
 */
@Component
@ConditionalOnProperty(name = "authorization.purge-run", havingValue = "true")
public class PurgeRunner implements ApplicationRunner {

    private final AuthorizationPurgeService purgeService;
    private final ApplicationContext context;

    public PurgeRunner(AuthorizationPurgeService purgeService, ApplicationContext context) {
        this.purgeService = purgeService;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        exit(purgeService.runPurge().getExitCode());
    }

    /**
     * Encerra o processo com o código dado.
     *
     * @param code o código de término
     */
    protected void exit(int code) {
        System.exit(SpringApplication.exit(context, () -> code));
    }
}
