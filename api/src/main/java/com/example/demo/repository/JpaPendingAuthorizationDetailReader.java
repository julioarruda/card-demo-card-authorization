// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.repository;

import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.service.PendingAuthorizationDetailReader;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link PendingAuthorizationDetailReader} (ENT-1, {@code pending_authorization_detail}).
 *
 * <p>Só leitura, em transação {@code readOnly}, sem bloqueio e sem gravação (BR-12). A página traz no máximo
 * {@code limit} linhas (o limite vai à consulta, nunca um corte depois da leitura) na ordem
 * {@code authorization_date DESC, authorization_time DESC}. Falhas de acesso sobem como exceção, sem ser engolidas
 * nem viradas em vazio, pois o serviço as converte em V005.
 */
@Component("jpaPendingAuthorizationDetailReader")
public class JpaPendingAuthorizationDetailReader implements PendingAuthorizationDetailReader {

    private final PendingAuthorizationDetailRepository repository;

    public JpaPendingAuthorizationDetailReader(PendingAuthorizationDetailRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PendingAuthorizationDetail> readPage(Long accountId, LocalDate fromDate, String fromTime, int limit) {
        Objects.requireNonNull(accountId, "accountId");
        if (limit < 1) {
            throw new IllegalArgumentException("limit deve ser pelo menos 1");
        }
        if ((fromDate == null) != (fromTime == null)) {
            throw new IllegalArgumentException("fromDate e fromTime devem vir juntos ou ficar nulos");
        }
        Pageable firstPage = PageRequest.of(0, limit);
        if (fromDate == null) {
            return repository.findPageFromStart(accountId, firstPage);
        }
        return repository.findPageFromKey(accountId, fromDate, fromTime, firstPage);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PendingAuthorizationDetail> findByKey(Long accountId, LocalDate date, String time) {
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(time, "time");
        return repository.findByAccountIdAndAuthorizationDateAndAuthorizationTime(accountId, date, time);
    }
}
