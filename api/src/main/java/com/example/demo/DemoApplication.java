package com.example.demo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Profiles;

@SpringBootApplication
public class DemoApplication {

	public static void main(String[] args) {
		ConfigurableApplicationContext context = SpringApplication.run(DemoApplication.class, args);
		// Execução em lote do purge (011, D-2) e da totalização de pagamentos (012, D-2): o processo termina com o código de retorno do lançador.
		if (context.getEnvironment().acceptsProfiles(Profiles.of("purge | payment-totals | payroll-totals"))) {
			System.exit(SpringApplication.exit(context));
		}
	}

}
