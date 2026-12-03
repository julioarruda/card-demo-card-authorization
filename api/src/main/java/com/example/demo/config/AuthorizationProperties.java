// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Propriedades {@code authorization.*} da autorização de cartão em tempo real.
 *
 * <p>Os valores padrão ficam em {@code application.properties}; os padrões abaixo só valem se a propriedade
 * faltar por completo.
 */
@Data
@Component
@ConfigurationProperties(prefix = "authorization")
public class AuthorizationProperties {

    /** Espera, em ms, pelo resumo pendente bloqueado por outro processamento (D-7); padrão 10 000. */
    private long lockWaitMs = 10_000L;

    /** Validade, em ms, da mensagem de resposta na fila do reply-to (AC-6); padrão 50 000. */
    private long replyValidityMs = 50_000L;

    /** Tamanho aceito da solicitação, em caracteres (AC-35); padrão 500. */
    private int acceptedSize = 500;

    /** Nome da fila de requisição lida pelo receptor (EXT-1). */
    private String requestQueue = "AUTH.REQUEST";

    /** Número de consumidores simultâneos do receptor. */
    private int consumers = 1;

    /** Se o receptor da fila de requisição inicia sozinho; desligado por padrão. */
    private boolean receiverEnabled = false;
}
