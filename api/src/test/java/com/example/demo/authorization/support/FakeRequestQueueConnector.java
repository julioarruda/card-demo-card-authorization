// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.authorization.support;

import com.example.demo.authorization.support.CycleCallJournal.Call;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.service.RequestQueueConnection;
import com.example.demo.service.RequestQueueConnector;
import com.example.demo.service.RequestQueueException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Substituto em memória da porta {@link RequestQueueConnector} (EXT-1, Fila MQ de requisição de autorização) para
 * os testes de aceitação da feature 002-ciclo-de-processamento-de-requisicoes-de-autorizacao.
 *
 * <ul>
 *   <li>Uma fila em memória por nome de fila; cada solicitação é entregue a uma única leitura, mesmo com duas
 *       threads lendo a mesma fila (AC-7).
 *   <li>Uma {@link FakeConnection} nova por {@link #open(String)}, com contadores próprios (leituras, entregas,
 *       leituras vazias, falhas, esperas pedidas, fechamentos).
 *   <li>A espera não é real (plano, D-15): cada leitura registra a espera pedida e, sem solicitação, devolve vazio
 *       na hora, como se a espera tivesse terminado sem chegada.
 *   <li>Leituras roteirizadas pelo número da leitura na conexão: vazia, falha com dois códigos, ou chegada de uma
 *       solicitação depois de um atraso (entregue se a espera pedida cobre o atraso; senão a leitura volta vazia e
 *       a solicitação fica na fila).
 *   <li>Ganchos antes de cada leitura, na entrega de cada solicitação e antes de cada fechamento, executados na
 *       thread do ciclo.
 *   <li>{@link #hasPendingRequests(String)} verifica sem consumir.
 * </ul>
 */
public class FakeRequestQueueConnector implements RequestQueueConnector {

    /** Uma leitura roteirizada. */
    public static final class ScriptedRead {

        enum Kind { EMPTY, FAILURE, ARRIVAL }

        private final Kind kind;
        private final String errorCode1;
        private final String errorCode2;
        private final Duration delay;
        private final InboundAuthorizationMessageDto message;

        private ScriptedRead(Kind kind, String errorCode1, String errorCode2, Duration delay,
                InboundAuthorizationMessageDto message) {
            this.kind = kind;
            this.errorCode1 = errorCode1;
            this.errorCode2 = errorCode2;
            this.delay = delay;
            this.message = message;
        }

        /** A espera termina sem solicitação (não é erro). */
        public static ScriptedRead empty() {
            return new ScriptedRead(Kind.EMPTY, null, null, null, null);
        }

        /** A leitura falha por motivo diferente da falta de solicitação, com os dois códigos da fila (M003). */
        public static ScriptedRead failure(String errorCode1, String errorCode2) {
            return new ScriptedRead(Kind.FAILURE, errorCode1, errorCode2, null, null);
        }

        /** A solicitação chega à fila {@code delay} depois do início da espera. */
        public static ScriptedRead arrivalAfter(Duration delay, InboundAuthorizationMessageDto message) {
            return new ScriptedRead(Kind.ARRIVAL, null, null, delay, message);
        }
    }

    /** Contexto de uma leitura, passado ao gancho antes da leitura. */
    public record ReadEvent(FakeConnection connection, int readNumber) {
    }

    /** Contexto de uma entrega, passado ao gancho na entrega. */
    public record DeliveryEvent(FakeConnection connection, int deliveryNumber, InboundAuthorizationMessageDto message) {
    }

    private final CycleCallJournal journal;

    private final Map<String, LinkedBlockingDeque<InboundAuthorizationMessageDto>> queues = new ConcurrentHashMap<>();
    private final Map<Integer, ScriptedRead> scriptByReadNumber = new ConcurrentHashMap<>();
    private final List<FakeConnection> connections = new CopyOnWriteArrayList<>();
    private final List<String> openedQueueNames = new CopyOnWriteArrayList<>();
    private final List<String> checkedQueueNames = new CopyOnWriteArrayList<>();

    private final AtomicInteger connectionIds = new AtomicInteger();
    private final AtomicInteger openCalls = new AtomicInteger();
    private final AtomicInteger hasPendingCalls = new AtomicInteger();

    private volatile RequestQueueException openFailure;
    private volatile RequestQueueException closeFailure;
    private volatile Consumer<ReadEvent> beforeEachRead;
    private volatile Consumer<DeliveryEvent> onEachDelivery;
    private volatile Consumer<FakeConnection> beforeEachClose;

    public FakeRequestQueueConnector(CycleCallJournal journal) {
        this.journal = journal;
    }

    // ---------------------------------------------------------------- porta

    @Override
    public RequestQueueConnection open(String queueName) {
        openCalls.incrementAndGet();
        openedQueueNames.add(String.valueOf(queueName));
        RequestQueueException failure = openFailure;
        if (failure != null) {
            journal.record(Call.OPEN_FAILED, queueName);
            throw failure;
        }
        FakeConnection connection = new FakeConnection(connectionIds.incrementAndGet(), queueName);
        connections.add(connection);
        journal.record(Call.OPEN, queueName);
        return connection;
    }

    @Override
    public boolean hasPendingRequests(String queueName) {
        hasPendingCalls.incrementAndGet();
        checkedQueueNames.add(String.valueOf(queueName));
        journal.record(Call.HAS_PENDING, queueName);
        return !queue(queueName).isEmpty();
    }

    /** Conexão de um ciclo com a fila em memória. */
    public final class FakeConnection implements RequestQueueConnection {

        private final int id;
        private final String queueName;
        private final AtomicInteger reads = new AtomicInteger();
        private final AtomicInteger deliveries = new AtomicInteger();
        private final AtomicInteger emptyReads = new AtomicInteger();
        private final AtomicInteger failedReads = new AtomicInteger();
        private final AtomicInteger closeCalls = new AtomicInteger();
        private final List<Duration> requestedWaits = new CopyOnWriteArrayList<>();
        private final List<String> outcomes = new CopyOnWriteArrayList<>();
        private final List<InboundAuthorizationMessageDto> delivered = new CopyOnWriteArrayList<>();
        private volatile boolean closed;
        private volatile int pendingAtClose = -1;
        private volatile int readsWhenClosed = -1;

        private FakeConnection(int id, String queueName) {
            this.id = id;
            this.queueName = queueName;
        }

        @Override
        public Optional<InboundAuthorizationMessageDto> receive(Duration wait) {
            int readNumber = reads.incrementAndGet();
            requestedWaits.add(wait);
            journal.record(Call.RECEIVE, "c" + id + "#" + readNumber + " espera=" + wait);
            Consumer<ReadEvent> hook = beforeEachRead;
            if (hook != null) {
                hook.accept(new ReadEvent(this, readNumber));
            }
            if (closed) {
                outcomes.add("CLOSED");
                throw new IllegalStateException("leitura numa conexão já fechada (c" + id + ")");
            }
            ScriptedRead scripted = scriptByReadNumber.remove(readNumber);
            if (scripted != null) {
                switch (scripted.kind) {
                    case EMPTY:
                        return empty();
                    case FAILURE:
                        failedReads.incrementAndGet();
                        outcomes.add("FAILURE");
                        journal.record(Call.READ_FAILED,
                                "c" + id + " " + scripted.errorCode1 + "/" + scripted.errorCode2);
                        throw new RequestQueueException("falha simulada na leitura da fila " + queueName,
                                scripted.errorCode1, scripted.errorCode2);
                    case ARRIVAL:
                        if (wait != null && wait.compareTo(scripted.delay) >= 0) {
                            return deliver(scripted.message);
                        }
                        // A espera terminou antes da chegada: a solicitação chega depois e fica na fila.
                        queue(queueName).addLast(scripted.message);
                        return empty();
                    default:
                        throw new IllegalStateException("roteiro desconhecido");
                }
            }
            InboundAuthorizationMessageDto message = queue(queueName).pollFirst();
            if (message == null) {
                return empty();
            }
            return deliver(message);
        }

        @Override
        public void close() {
            closeCalls.incrementAndGet();
            Consumer<FakeConnection> hook = beforeEachClose;
            if (hook != null) {
                hook.accept(this);
            }
            journal.record(Call.CLOSE, "c" + id);
            pendingAtClose = queue(queueName).size();
            readsWhenClosed = reads.get();
            closed = true;
            RequestQueueException failure = closeFailure;
            if (failure != null) {
                throw failure;
            }
        }

        private Optional<InboundAuthorizationMessageDto> empty() {
            emptyReads.incrementAndGet();
            outcomes.add("EMPTY");
            journal.record(Call.EMPTY, "c" + id);
            return Optional.empty();
        }

        private Optional<InboundAuthorizationMessageDto> deliver(InboundAuthorizationMessageDto message) {
            int deliveryNumber = deliveries.incrementAndGet();
            delivered.add(message);
            outcomes.add("MESSAGE");
            journal.record(Call.DELIVER, "c" + id + " " + message.getCorrelationId());
            Consumer<DeliveryEvent> hook = onEachDelivery;
            if (hook != null) {
                hook.accept(new DeliveryEvent(this, deliveryNumber, message));
            }
            return Optional.of(message);
        }

        // ------------------------------------------------------ evidências

        public int id() {
            return id;
        }

        public String queueName() {
            return queueName;
        }

        /** Leituras pedidas nesta conexão (com ou sem solicitação, com ou sem falha). */
        public int reads() {
            return reads.get();
        }

        /** Leituras que trouxeram uma solicitação. */
        public int deliveries() {
            return deliveries.get();
        }

        /** Leituras em que a espera terminou sem solicitação. */
        public int emptyReads() {
            return emptyReads.get();
        }

        /** Leituras que falharam. */
        public int failedReads() {
            return failedReads.get();
        }

        /** Resultado de cada leitura, em ordem: {@code MESSAGE}, {@code EMPTY} ou {@code FAILURE}. */
        public List<String> outcomes() {
            return List.copyOf(outcomes);
        }

        /** A espera pedida em cada leitura, em ordem. */
        public List<Duration> requestedWaits() {
            return List.copyOf(requestedWaits);
        }

        /** Solicitações entregues por esta conexão, em ordem. */
        public List<InboundAuthorizationMessageDto> delivered() {
            return List.copyOf(delivered);
        }

        public int closeCalls() {
            return closeCalls.get();
        }

        public boolean isClosed() {
            return closed;
        }

        /** Solicitações que ainda estavam na fila quando esta conexão foi fechada; -1 se não foi fechada. */
        public int pendingAtClose() {
            return pendingAtClose;
        }

        /** Leituras feitas até o fechamento; -1 se não foi fechada. */
        public int readsWhenClosed() {
            return readsWhenClosed;
        }

        @Override
        public String toString() {
            return "c" + id + "[" + queueName + ", leituras=" + reads + ", entregas=" + deliveries + ", vazias="
                    + emptyReads + ", falhas=" + failedReads + ", fechada=" + closed + "]";
        }
    }

    // --------------------------------------------------------------- roteiro

    /** Põe uma solicitação no fim da fila de nome dado. */
    public void enqueue(String queueName, InboundAuthorizationMessageDto message) {
        queue(queueName).addLast(message);
    }

    /** Roteiriza a leitura de número {@code readNumber} (1 em diante) da conexão que chegar a ela primeiro. */
    public void scriptRead(int readNumber, ScriptedRead read) {
        scriptByReadNumber.put(readNumber, read);
    }

    /** A abertura de fila passa a falhar com a exceção dada (M001). */
    public void failOpenWith(RequestQueueException failure) {
        openFailure = failure;
    }

    /** O fechamento de conexão passa a falhar com a exceção dada (M005). */
    public void failCloseWith(RequestQueueException failure) {
        closeFailure = failure;
    }

    /** Gancho executado antes de cada leitura, na thread de quem lê; {@code null} remove. */
    public void beforeEachRead(Consumer<ReadEvent> hook) {
        beforeEachRead = hook;
    }

    /** Gancho executado na entrega de cada solicitação, antes de ela voltar a quem lê; {@code null} remove. */
    public void onEachDelivery(Consumer<DeliveryEvent> hook) {
        onEachDelivery = hook;
    }

    /** Gancho executado no início de cada fechamento, na thread de quem fecha; {@code null} remove. */
    public void beforeEachClose(Consumer<FakeConnection> hook) {
        beforeEachClose = hook;
    }

    // ------------------------------------------------------------ evidências

    /** Chamadas a {@link #open(String)}, com ou sem sucesso. */
    public int openCalls() {
        return openCalls.get();
    }

    /** Nomes de fila pedidos em {@link #open(String)}, em ordem. */
    public List<String> openedQueueNames() {
        return List.copyOf(openedQueueNames);
    }

    /** Chamadas a {@link #hasPendingRequests(String)}. */
    public int hasPendingCalls() {
        return hasPendingCalls.get();
    }

    /** Nomes de fila verificados em {@link #hasPendingRequests(String)}, em ordem. */
    public List<String> checkedQueueNames() {
        return List.copyOf(checkedQueueNames);
    }

    /** Conexões abertas, na ordem de abertura. */
    public List<FakeConnection> connections() {
        return List.copyOf(connections);
    }

    /** A única conexão aberta; falha se não houve exatamente uma. */
    public FakeConnection singleConnection() {
        List<FakeConnection> all = connections();
        if (all.size() != 1) {
            throw new AssertionError("esperada uma conexão aberta, havia " + all.size() + ": " + all);
        }
        return all.get(0);
    }

    /** Leituras pedidas em todas as conexões. */
    public int totalReads() {
        return connections.stream().mapToInt(FakeConnection::reads).sum();
    }

    /** Solicitações entregues por todas as conexões, na ordem das conexões. */
    public List<InboundAuthorizationMessageDto> allDelivered() {
        List<InboundAuthorizationMessageDto> all = new ArrayList<>();
        connections.forEach(c -> all.addAll(c.delivered()));
        return all;
    }

    /** Solicitações ainda na fila de nome dado. */
    public int pending(String queueName) {
        return queue(queueName).size();
    }

    /** Zera todo o estado (filas, roteiro, falhas, ganchos, conexões e contadores) entre testes. */
    public void reset() {
        queues.clear();
        scriptByReadNumber.clear();
        connections.clear();
        openedQueueNames.clear();
        checkedQueueNames.clear();
        connectionIds.set(0);
        openCalls.set(0);
        hasPendingCalls.set(0);
        openFailure = null;
        closeFailure = null;
        beforeEachRead = null;
        onEachDelivery = null;
        beforeEachClose = null;
    }

    private LinkedBlockingDeque<InboundAuthorizationMessageDto> queue(String queueName) {
        return queues.computeIfAbsent(String.valueOf(queueName), name -> new LinkedBlockingDeque<>());
    }
}
