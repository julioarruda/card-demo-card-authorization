// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Ponto de entrada em lote da totalização de pagamentos por chave (plano, D-2): com o perfil {@code payment-totals},
 * roda a totalização uma vez ao subir e expõe o código de retorno do serviço (0 ou 16) como código de saída do
 * processo.
 */
@Component
@Profile("payment-totals")
public class PaymentTotalsLauncher implements ApplicationRunner, ExitCodeGenerator {

    private final PaymentTotalsService totalsService;

    private volatile int exitCode = PaymentTotalsService.RETURN_CODE_NORMAL;

    public PaymentTotalsLauncher(PaymentTotalsService totalsService) {
        this.totalsService = totalsService;
    }

    @Override
    public void run(ApplicationArguments args) {
        exitCode = totalsService.run();
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }
}
