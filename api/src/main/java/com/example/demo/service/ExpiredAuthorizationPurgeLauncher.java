// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.service;

import com.example.demo.config.AuthorizationProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Ponto de entrada em lote do purge das autorizações expiradas (plano, D-2): com o perfil {@code purge}, roda o purge
 * uma vez ao subir e expõe o código de retorno do serviço (0 ou 16) como código de saída do processo.
 */
@Component
@Profile("purge")
public class ExpiredAuthorizationPurgeLauncher implements ApplicationRunner, ExitCodeGenerator {

    private final ExpiredAuthorizationPurgeService purgeService;
    private final AuthorizationProperties properties;

    private volatile int exitCode = ExpiredAuthorizationPurgeService.RETURN_CODE_NORMAL;

    public ExpiredAuthorizationPurgeLauncher(ExpiredAuthorizationPurgeService purgeService,
            AuthorizationProperties properties) {
        this.purgeService = purgeService;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        AuthorizationProperties.Purge purge = properties.getPurge();
        exitCode = purgeService.run(purge.getExpiryDays(), purge.getCommitFrequency(),
                purge.getProgressMessageFrequency(), purge.getDebugFlag());
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }
}
