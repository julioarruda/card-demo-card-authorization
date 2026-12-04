// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.authorization.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Banco H2 em arquivo temporário, cifrado por inteiro em repouso ({@code CIPHER=AES}), para os testes de aceitação da
 * feature 006-estrutura-e-indice-dos-registros-de-fraude (AC-12 e AC-14; plano, D-7).
 *
 * <p>Simula a proteção do número do cartão em repouso decidida na DEC-0155: a cifra do armazenamento como um todo,
 * transparente para o índice, de modo que a unicidade e a ordem seguem o número real do cartão. O esquema é criado
 * pelas mesmas migrações Flyway da aplicação ({@code classpath:db/migration}), sem nenhum DDL próprio.
 *
 * <p>Uso: {@link #create()}, gravar e ler por {@link #jdbc()}, {@link #shutdownAndReadFile()} para inspecionar os bytes
 * do arquivo e {@link #close()} (ou try-with-resources) para apagar o diretório temporário. A senha é fictícia: no H2,
 * com {@code CIPHER}, ela é "senha-do-arquivo senha-do-usuário".
 */
public final class EncryptedFraudRecordDatabase implements AutoCloseable {

    private static final String DATABASE_NAME = "fraud-records";
    private static final String USER = "sa";
    /** Senha do arquivo (chave da cifra) e senha do usuário, separadas por espaço, como o H2 exige com CIPHER. */
    private static final String PASSWORD = "chave-ficticia-do-arquivo senha-ficticia";

    private final Path directory;
    private final String url;
    private Connection connection;
    private JdbcTemplate jdbc;

    private EncryptedFraudRecordDatabase(Path directory) {
        this.directory = directory;
        this.url = "jdbc:h2:file:" + directory.resolve(DATABASE_NAME).toAbsolutePath() + ";CIPHER=AES";
    }

    /** Cria o banco cifrado num diretório temporário novo e aplica as migrações Flyway da aplicação. */
    public static EncryptedFraudRecordDatabase create() {
        Path directory;
        try {
            directory = Files.createTempDirectory("fraud-records-aes-");
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível criar o diretório temporário do banco cifrado", e);
        }
        EncryptedFraudRecordDatabase database = new EncryptedFraudRecordDatabase(directory);
        try {
            database.open();
            Flyway.configure()
                    .dataSource(database.url, USER, PASSWORD)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();
            return database;
        } catch (RuntimeException e) {
            database.close();
            throw e;
        }
    }

    private void open() {
        try {
            // Conexão mantida aberta durante a vida do objeto: o banco em arquivo continua aberto entre as operações.
            connection = DriverManager.getConnection(url, USER, PASSWORD);
        } catch (SQLException e) {
            throw new IllegalStateException("Não foi possível abrir o banco H2 cifrado", e);
        }
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
    }

    /** Acesso JDBC ao banco cifrado (a mesma conexão durante a vida do objeto, com confirmação automática). */
    public JdbcTemplate jdbc() {
        if (jdbc == null) {
            throw new IllegalStateException("O banco cifrado já foi fechado");
        }
        return jdbc;
    }

    /** O arquivo do banco ({@code .mv.db}). */
    public Path databaseFile() {
        return directory.resolve(DATABASE_NAME + ".mv.db");
    }

    /**
     * Fecha o banco ({@code SHUTDOWN}), o que grava tudo no arquivo, e devolve os bytes do arquivo como estão em
     * repouso. Depois disso, {@link #jdbc()} não pode mais ser usado.
     */
    public byte[] shutdownAndReadFile() {
        shutdown();
        try {
            return Files.readAllBytes(databaseFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível ler o arquivo do banco cifrado", e);
        }
    }

    private void shutdown() {
        if (connection == null) {
            return;
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("SHUTDOWN");
        } catch (SQLException e) {
            throw new IllegalStateException("Não foi possível fechar o banco H2 cifrado", e);
        } finally {
            try {
                connection.close();
            } catch (SQLException ignored) {
                // a conexão já foi encerrada pelo SHUTDOWN
            }
            connection = null;
            jdbc = null;
        }
    }

    /** Fecha o banco, se ainda aberto, e apaga o diretório temporário com o arquivo. */
    @Override
    public void close() {
        try {
            shutdown();
        } finally {
            deleteDirectory();
        }
    }

    private void deleteDirectory() {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Não foi possível apagar o diretório temporário do banco cifrado", e);
        }
    }
}
