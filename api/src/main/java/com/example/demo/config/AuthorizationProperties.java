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

    /**
     * Nome da fila de requisição monitorada pelo gatilho (EXT-1, D-4): o lançador verifica, sem consumir, se há
     * solicitações nela e, havendo, inicia um ciclo com essa fila no gatilho. O ciclo só usa a fila do gatilho,
     * nunca esta propriedade (AC-8).
     */
    private String requestQueue = "AUTH.REQUEST";

    /** Máximo de ciclos simultâneos na fila monitorada (BR-9, D-5); padrão 1. */
    private int maxConcurrentCycles = 1;

    /** Intervalo, em ms, entre as verificações do gatilho (D-4); padrão 1 000. */
    private long triggerCheckIntervalMs = 1_000L;

    /** Dados de gatilho (ENT-1) levados ao ciclo, sem outro uso; padrão vazio. */
    private String triggerData = "";

    /**
     * Nome da fila de eventos de autorização com indicadores de fraude (EVT-1, feature 004, D-2), lida pelo
     * {@code JmsFraudEventListener}; padrão AUTH.FRAUD.EVENT.
     */
    private String fraudEventQueue = "AUTH.FRAUD.EVENT";

    /** Se o lançador de ciclos e os adaptadores JMS iniciam sozinhos; desligado por padrão. */
    private boolean receiverEnabled = false;

    /**
     * Endereço do menu principal da Security &amp; Navigation devolvido por PF3 e BACK_TO_MENU na consulta de conta e
     * resumo de autorizações (feature 007, D-9); padrão {@code /menu}, a página substituta do componente web.
     */
    private String mainMenuUrl = "/menu";

    /**
     * Endereço da lista de autorizações pendentes devolvido por PF3 e pela abertura sem seleção no detalhe da
     * autorização (feature 009, D-10); padrão {@code /pending-authorizations}.
     */
    private String pendingAuthorizationListUrl = "/pending-authorizations";

    /**
     * Dias de expiração do purge de autorizações (feature 010, D-4), como texto: um valor inválido não impede a subida,
     * o {@code PurgeParametersResolver} o troca pelo padrão; vazio por padrão.
     */
    private String purgeExpiryDays = "";

    /** Frequência de checkpoint do purge, como texto (feature 010, D-4); vazia por padrão. */
    private String purgeCheckpointFrequency = "";

    /** Frequência de exibição da mensagem de checkpoint do purge, como texto (feature 010, D-4); vazia por padrão. */
    private String purgeCheckpointDisplayFrequency = "";

    /** Indicador de debug do purge, como texto: ligado só com {@code Y} (feature 010, D-4); vazio por padrão. */
    private String purgeDebug = "";

    /** Se a aplicação inicia como lote do purge (feature 010, D-3); desligado por padrão. */
    private boolean purgeRun = false;
}
