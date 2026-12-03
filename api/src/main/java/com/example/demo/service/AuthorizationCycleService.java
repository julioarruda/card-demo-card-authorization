// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

import com.example.demo.dto.AuthorizationCycleResultDto;
import com.example.demo.dto.CycleTriggerDto;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.enums.CycleEndReason;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.StoreAccessObtainResult;
import java.time.Duration;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Executa um ciclo de processamento de forma síncrona a partir de um gatilho (UC-1, D-3 e D-9): {@link #runCycle}
 * só retorna quando o ciclo termina.
 *
 * <ol>
 *   <li>Gatilho sem fila (nula, vazia ou só espaços): grava M001 com {@code error_code_2 = MISSING_QUEUE_NAME} e
 *       termina, sem abrir nada (AC-19, D-10).
 *   <li>Abre a fila do gatilho; se falha, grava M001 com os dois códigos da fila e termina, sem obter o acesso,
 *       sem ler e sem fechar (AC-8, AC-13).
 *   <li>Obtém o acesso ao banco de autorizações; se já constava como obtido, encerra-o e obtém de novo uma única
 *       vez (AC-10, D-7, D-11). Se a obtenção falha, grava I001 com o código de retorno, fecha a fila (M005 se o
 *       fechamento falha), não encerra o acesso e termina (AC-9, AC-14).
 *   <li>Lê uma solicitação por vez, com espera de {@link #READ_WAIT}, até {@link #REQUEST_LIMIT} lidas: leitura
 *       vazia termina sem registro (AC-4, AC-5, AC-6); falha grava M003, não conta para o limite e, na
 *       {@link #MAX_CONSECUTIVE_READ_FAILURES}ª seguida, termina (AC-18, AC-21); leitura com solicitação zera as
 *       falhas seguidas, conta para o limite e é entregue a {@link AuthorizationProcessingService#process} como uma
 *       unidade própria, e depois o acesso é limpo (AC-1, AC-2, AC-15, AC-17, AC-22). Exceção inesperada que escape
 *       do processamento só vai ao log da aplicação e o ciclo segue (D-12).
 *   <li>Fim: fecha a fila (M005 se falha) e, depois, encerra o acesso (I005 se falha) (AC-11, AC-12, AC-20).
 * </ol>
 *
 * <p>Cada ciclo tem a sua conexão com a fila e o seu acesso vinculado à thread, o que permite ciclos simultâneos
 * (AC-7). A porta da fila vem por {@link ObjectProvider}: o adaptador JMS só existe com o receptor ligado.
 */
@Slf4j
@Service
public class AuthorizationCycleService {

    /** Limite de solicitações lidas por ciclo (não configurável, D-3). */
    public static final int REQUEST_LIMIT = 500;

    /** Espera máxima por uma solicitação (não configurável, D-3). */
    public static final Duration READ_WAIT = Duration.ofSeconds(5);

    /** Falhas de leitura seguidas que terminam o ciclo (não configurável, D-3). */
    public static final int MAX_CONSECUTIVE_READ_FAILURES = 3;

    /** Segundo código de erro do M001 gravado para gatilho sem fila (D-10). */
    static final String MISSING_QUEUE_NAME_CODE = "MISSING_QUEUE_NAME";

    private final ObjectProvider<RequestQueueConnector> connectorProvider;
    private final AuthorizationStoreAccess storeAccess;
    private final AuthorizationProcessingService processingService;
    private final ErrorLogService errorLogService;

    public AuthorizationCycleService(ObjectProvider<RequestQueueConnector> connectorProvider,
            AuthorizationStoreAccess storeAccess, AuthorizationProcessingService processingService,
            ErrorLogService errorLogService) {
        this.connectorProvider = connectorProvider;
        this.storeAccess = storeAccess;
        this.processingService = processingService;
        this.errorLogService = errorLogService;
    }

    /** Executa um ciclo completo para o gatilho e só retorna quando ele termina. */
    public AuthorizationCycleResultDto runCycle(CycleTriggerDto trigger) {
        // Passo 1: o gatilho tem de identificar a fila; nenhuma fila fixa a substitui (AC-19, D-10).
        String queueName = trigger == null ? null : trigger.getQueueName();
        if (queueName == null || queueName.isBlank()) {
            log.error("Gatilho sem fila de requisição; o ciclo termina sem abrir a fila");
            record(ErrorLocation.M001, null, MISSING_QUEUE_NAME_CODE);
            return result(0, CycleEndReason.MISSING_QUEUE_NAME);
        }

        // Passo 2: abre a fila do gatilho (AC-8, AC-13).
        RequestQueueConnection connection;
        try {
            connection = connectorProvider.getObject().open(queueName);
        } catch (RuntimeException failure) {
            log.error("Falha ao abrir a fila de requisição {}; o ciclo termina", queueName, failure);
            recordQueueFailure(ErrorLocation.M001, failure);
            return result(0, CycleEndReason.QUEUE_OPEN_FAILED);
        }

        // Passo 3: obtém o acesso ao banco de autorizações (AC-9, AC-10, AC-14).
        if (!obtainStoreAccess()) {
            closeQueue(connection);
            return result(0, CycleEndReason.STORE_ACCESS_FAILED);
        }

        // Passos 4 e 5: lê até o fim do ciclo e, sempre, fecha a fila e depois encerra o acesso (AC-11, AC-12, AC-20).
        int requestsRead = 0;
        CycleEndReason endReason = null;
        try {
            int consecutiveReadFailures = 0;
            while (endReason == null) {
                if (requestsRead >= REQUEST_LIMIT) {
                    endReason = CycleEndReason.REQUEST_LIMIT;
                    break;
                }
                Optional<InboundAuthorizationMessageDto> received;
                try {
                    received = connection.receive(READ_WAIT);
                } catch (RuntimeException failure) {
                    // A falha não conta para o limite; só as seguidas terminam o ciclo (AC-18, AC-21).
                    log.error("Falha ao ler a fila de requisição {}", queueName, failure);
                    recordQueueFailure(ErrorLocation.M003, failure);
                    consecutiveReadFailures++;
                    if (consecutiveReadFailures >= MAX_CONSECUTIVE_READ_FAILURES) {
                        endReason = CycleEndReason.READ_FAILURES;
                    }
                    continue;
                }
                if (received == null || received.isEmpty()) {
                    // Nenhuma solicitação na espera: não é erro e não gera registro (AC-4, AC-6).
                    endReason = CycleEndReason.NO_REQUEST_AVAILABLE;
                    continue;
                }
                consecutiveReadFailures = 0;
                requestsRead++;
                handle(received.get());
            }
        } finally {
            closeQueue(connection);
            terminateStoreAccess();
        }
        log.info("Ciclo da fila {} terminado: {} solicitação(ões) lida(s), motivo {}", queueName, requestsRead,
                endReason);
        return result(requestsRead, endReason);
    }

    // ------------------------------------------------------------------ acesso ao banco de autorizações

    /**
     * Obtém o acesso; se já constava como obtido, encerra-o e obtém de novo uma única vez. Devolve {@code false}
     * depois de gravar I001 se o acesso não foi obtido.
     */
    private boolean obtainStoreAccess() {
        StoreAccessObtainResult first;
        try {
            first = storeAccess.obtain();
        } catch (RuntimeException failure) {
            recordObtainFailure(failure);
            return false;
        }
        if (first != StoreAccessObtainResult.ALREADY_OBTAINED) {
            return true;
        }

        log.warn("O acesso ao banco de autorizações já constava como obtido; encerrando e obtendo de novo");
        try {
            storeAccess.terminate();
        } catch (RuntimeException failure) {
            // Só para o log: I005 é do encerramento ao fim do ciclo (D-11).
            log.warn("Falha ao encerrar o acesso ao banco de autorizações que já constava como obtido", failure);
        }

        StoreAccessObtainResult second;
        try {
            second = storeAccess.obtain();
        } catch (RuntimeException failure) {
            recordObtainFailure(failure);
            return false;
        }
        if (second != StoreAccessObtainResult.OBTAINED) {
            log.error("O acesso ao banco de autorizações continua como já obtido depois da nova tentativa; "
                    + "o ciclo termina");
            record(ErrorLocation.I001, null, String.valueOf(second));
            return false;
        }
        return true;
    }

    private void recordObtainFailure(RuntimeException failure) {
        log.error("Falha ao obter o acesso ao banco de autorizações; o ciclo termina", failure);
        if (failure instanceof StoreAccessException storeFailure) {
            record(ErrorLocation.I001, storeFailure.getErrorCode1(), storeFailure.getErrorCode2());
        } else {
            record(ErrorLocation.I001, null, failure.getClass().getSimpleName());
        }
    }

    private void terminateStoreAccess() {
        try {
            storeAccess.terminate();
        } catch (RuntimeException failure) {
            log.warn("Falha ao encerrar o acesso ao banco de autorizações", failure);
            if (failure instanceof StoreAccessException storeFailure) {
                record(ErrorLocation.I005, storeFailure.getErrorCode1(), storeFailure.getErrorCode2());
            } else {
                record(ErrorLocation.I005, null, failure.getClass().getSimpleName());
            }
        }
    }

    // ------------------------------------------------------------------ fila e solicitações

    /** Uma solicitação, uma unidade: nenhuma falha dela termina o ciclo (D-12); depois limpa o acesso. */
    private void handle(InboundAuthorizationMessageDto message) {
        try {
            processingService.process(message);
        } catch (RuntimeException failure) {
            // Sem o corpo da solicitação no log: pode conter o número do cartão.
            log.error("Falha inesperada ao processar uma solicitação (correlação {})", message.getCorrelationId(),
                    failure);
        }
        try {
            storeAccess.resetBetweenUnits();
        } catch (RuntimeException failure) {
            log.error("Falha ao limpar o acesso ao banco de autorizações entre unidades", failure);
        }
    }

    private void closeQueue(RequestQueueConnection connection) {
        try {
            connection.close();
        } catch (RuntimeException failure) {
            log.warn("Falha ao fechar a fila de requisição", failure);
            recordQueueFailure(ErrorLocation.M005, failure);
        }
    }

    private void recordQueueFailure(ErrorLocation location, RuntimeException failure) {
        if (failure instanceof RequestQueueException queueFailure) {
            record(location, queueFailure.getErrorCode1(), queueFailure.getErrorCode2());
        } else {
            record(location, null, failure.getClass().getSimpleName());
        }
    }

    // ------------------------------------------------------------------ apoio

    /** Grava o registro de erro sem chave do evento; a falha da gravação só vai ao log e não muda o ciclo. */
    private void record(ErrorLocation location, String errorCode1, String errorCode2) {
        try {
            errorLogService.record(location, null, errorCode1, errorCode2);
        } catch (RuntimeException recordFailure) {
            log.error("Falha ao gravar o registro de erro {}", location.getCode(), recordFailure);
        }
    }

    private static AuthorizationCycleResultDto result(int requestsRead, CycleEndReason endReason) {
        return new AuthorizationCycleResultDto(requestsRead, endReason);
    }
}
