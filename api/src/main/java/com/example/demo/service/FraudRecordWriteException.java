// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.service;

/**
 * Falha ao gravar o Registro de fraude (inserção ou atualização), com os dois códigos do banco e a indicação de
 * chave duplicada (D-10, D-11).
 *
 * <p>Na inserção, {@link #isDuplicateKey()} verdadeiro quer dizer que a chave (cartão, timestamp) já existe: é o caso
 * de BR-13, que segue para a atualização, não uma falha técnica. Qualquer outro caso é falha técnica (BR-15).
 */
public class FraudRecordWriteException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** SQLState de violação de unicidade (chave duplicada), o mesmo no H2 e no PostgreSQL. */
    public static final String DUPLICATE_KEY_SQL_STATE = "23505";

    /** Primeiro código quando a falha não traz SQLState (como em {@code JpaAuthorizationStoreAccess}). */
    public static final String NO_SQL_STATE = "JPA";

    private final String sqlState;
    private final String databaseCode;
    private final boolean duplicateKey;

    public FraudRecordWriteException(String message, String sqlState, String databaseCode, boolean duplicateKey) {
        super(message);
        this.sqlState = sqlState;
        this.databaseCode = databaseCode;
        this.duplicateKey = duplicateKey;
    }

    public FraudRecordWriteException(String message, String sqlState, String databaseCode, boolean duplicateKey,
            Throwable cause) {
        super(message, cause);
        this.sqlState = sqlState;
        this.databaseCode = databaseCode;
        this.duplicateKey = duplicateKey;
    }

    /** SQLState da falha, ou {@link #NO_SQL_STATE} sem SQLState; vai para {@code error_code_1} de D001. */
    public String getSqlState() {
        return sqlState;
    }

    /**
     * Código do banco (código do fornecedor da {@code SQLException}), ou, sem {@code SQLException}, o nome da classe
     * da exceção ou a descrição da falha; vai para {@code error_code_2} de D001.
     */
    public String getDatabaseCode() {
        return databaseCode;
    }

    /** Verdadeiro se a inserção falhou porque a chave (cartão, timestamp) já existe (SQLState 23505). */
    public boolean isDuplicateKey() {
        return duplicateKey;
    }
}
