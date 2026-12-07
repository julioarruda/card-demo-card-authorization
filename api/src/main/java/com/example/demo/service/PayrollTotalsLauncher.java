// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Ponto de entrada em lote da totalização de folha de pagamento (plano, D-2): com o perfil {@code payroll-totals},
 * roda a totalização uma vez ao subir e expõe o código de retorno do serviço (0 ou 16) como código de saída do
 * processo.
 */
@Component
@Profile("payroll-totals")
public class PayrollTotalsLauncher implements ApplicationRunner, ExitCodeGenerator {

    private final PayrollTotalsService totalsService;

    private volatile int exitCode = PayrollTotalsService.RETURN_CODE_NORMAL;

    public PayrollTotalsLauncher(PayrollTotalsService totalsService) {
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
