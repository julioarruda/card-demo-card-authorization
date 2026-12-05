// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.authorization.support;

import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.service.PendingAuthorizationDetailReader;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Substituto roteirizável da porta {@link PendingAuthorizationDetailReader} (leitura dos Detalhes de autorização
 * pendente, ENT-1) para os testes de aceitação da feature 008-lista-paginada-de-autorizacoes-pendentes (plano, D-14).
 *
 * <p>É um decorador do adaptador real (o bean {@code jpaPendingAuthorizationDetailReader}, injetado por
 * {@code @Qualifier}): sem roteiro, cada leitura chega ao banco semeado pelo teste. Com roteiro:
 * <ul>
 *   <li>{@link #failReads()}: as leituras falham por motivo técnico ({@link DataAccessResourceFailureException}), sem
 *       chegar ao banco, até {@link #clearFailure()} ou {@link #reset()} (AC-6, AC-15).
 * </ul>
 * Guarda cada leitura pedida, inclusive as que falham: a conta, a chave de início, o limite pedido e quantas linhas a
 * leitura trouxe, para os testes verificarem quantas leituras foram feitas e que nenhuma página lê mais de seis
 * Detalhes (NFR-4).
 */
public class ScriptedPendingAuthorizationDetailReader implements PendingAuthorizationDetailReader {

    /** Texto da exceção roteirizada; não pode chegar à tela nem ao Registro de erro. */
    public static final String SCRIPTED_FAILURE_MESSAGE = "falha técnica roteirizada na leitura dos Detalhes";

    /** Uma leitura de página pedida à porta; {@code rowCount} é -1 quando a leitura falhou. */
    public record PageRead(Long accountId, LocalDate fromDate, String fromTime, int limit, int rowCount) {

        public boolean failed() {
            return rowCount < 0;
        }
    }

    /** Uma leitura por chave pedida à porta; {@code found} é nulo quando a leitura falhou. */
    public record KeyRead(Long accountId, LocalDate date, String time, Boolean found) {
    }

    private final PendingAuthorizationDetailReader delegate;

    private final List<PageRead> pageReads = new CopyOnWriteArrayList<>();
    private final List<KeyRead> keyReads = new CopyOnWriteArrayList<>();
    private volatile boolean failReads;

    public ScriptedPendingAuthorizationDetailReader(PendingAuthorizationDetailReader delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public List<PendingAuthorizationDetail> readPage(Long accountId, LocalDate fromDate, String fromTime, int limit) {
        if (failReads) {
            pageReads.add(new PageRead(accountId, fromDate, fromTime, limit, -1));
            throw new DataAccessResourceFailureException(SCRIPTED_FAILURE_MESSAGE);
        }
        List<PendingAuthorizationDetail> rows = delegate.readPage(accountId, fromDate, fromTime, limit);
        pageReads.add(new PageRead(accountId, fromDate, fromTime, limit, rows == null ? 0 : rows.size()));
        return rows;
    }

    @Override
    public Optional<PendingAuthorizationDetail> findByKey(Long accountId, LocalDate date, String time) {
        if (failReads) {
            keyReads.add(new KeyRead(accountId, date, time, null));
            throw new DataAccessResourceFailureException(SCRIPTED_FAILURE_MESSAGE);
        }
        Optional<PendingAuthorizationDetail> found = delegate.findByKey(accountId, date, time);
        keyReads.add(new KeyRead(accountId, date, time, found != null && found.isPresent()));
        return found;
    }

    // --------------------------------------------------------------- roteiro

    /** A partir de agora, as leituras (de página e por chave) falham por motivo técnico (V005). */
    public void failReads() {
        failReads = true;
    }

    /** Desliga a falha roteirizada, mantendo as contagens. */
    public void clearFailure() {
        failReads = false;
    }

    // ------------------------------------------------------------ evidências

    /** As leituras de página pedidas desde o último {@link #clearCalls()}, na ordem, inclusive as que falharam. */
    public List<PageRead> pageReads() {
        return Collections.unmodifiableList(new ArrayList<>(pageReads));
    }

    /** As leituras por chave pedidas desde o último {@link #clearCalls()}, na ordem, inclusive as que falharam. */
    public List<KeyRead> keyReads() {
        return Collections.unmodifiableList(new ArrayList<>(keyReads));
    }

    /** Quantas leituras de página foram pedidas. */
    public int pageReadCalls() {
        return pageReads.size();
    }

    /** Quantas leituras (de página e por chave) foram pedidas. */
    public int readCalls() {
        return pageReads.size() + keyReads.size();
    }

    /** Zera só as contagens. */
    public void clearCalls() {
        pageReads.clear();
        keyReads.clear();
    }

    /** Limpa o roteiro e as contagens; chamado antes de cada teste. */
    public void reset() {
        failReads = false;
        clearCalls();
    }
}
