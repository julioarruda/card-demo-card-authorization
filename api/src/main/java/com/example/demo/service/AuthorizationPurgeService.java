// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeRunResultDto;
import org.springframework.stereotype.Service;

/** Uma execução do purge de autorizações (UC-1; plano, D-5 a D-10), síncrona, com término 0 ou 16. */
@Service
public class AuthorizationPurgeService {

    /**
     * Executa o purge uma vez.
     *
     * @return o código de término, os parâmetros efetivos, a data de referência e os contadores
     */
    public PurgeRunResultDto runPurge() {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
