package com.example.app;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mssqlserver.MSSQLServerContainer;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;

/**
 * Base dos testes de integracao: um unico SQL Server real (Testcontainers) compartilhado por todas as classes.
 * Reproduz a producao: o administrador (sa) cria o banco, aplica os scripts reais de /database/scripts e o
 * post/grants.sql; a APLICACAO conecta com o usuario de runtime (sem DDL). Assim uma permissao faltando em
 * grants.sql quebra o teste aqui, e nao em producao. Se uma entidade divergir do SQL, o ddl-auto=validate derruba
 * o contexto. Ignorado automaticamente quando nao ha Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
@ActiveProfiles("test")
public abstract class IntegrationTestBase {

    protected static final String DB_NAME = "appdb";
    protected static final String APP_USER = "app_runtime";
    /** Senha so de teste (atende a politica do SQL Server: 3 de 4 classes). */
    protected static final String APP_PASSWORD = "TesteRuntime2026x";

    static final MSSQLServerContainer DB =
            new MSSQLServerContainer("mcr.microsoft.com/mssql/server:2022-latest").acceptLicense();

    static {
        if (org.testcontainers.DockerClientFactory.instance().isDockerAvailable()) {
            DB.start();
            prepareDatabase();
        }
    }

    protected static String appDbUrl() {
        return DB.getJdbcUrl() + ";databaseName=" + DB_NAME;
    }

    /** Conexao de administrador (sa) no banco da aplicacao: so para preparar dados de teste e conferir permissoes. */
    protected static Connection adminConnection() throws SQLException {
        return DriverManager.getConnection(appDbUrl(), DB.getUsername(), DB.getPassword());
    }

    private static void prepareDatabase() {
        File[] scripts = new File("../database/scripts").listFiles((dir, name) -> name.matches("\\d{3}_.*\\.sql"));
        if (scripts == null || scripts.length == 0) {
            throw new IllegalStateException("Scripts SQL nao encontrados em ../database/scripts");
        }
        Arrays.sort(scripts);
        try (Connection master = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
             Statement st = master.createStatement()) {
            st.execute("CREATE DATABASE " + DB_NAME);
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao criar o banco de teste", e);
        }
        try (Connection c = adminConnection()) {
            for (File script : scripts) {
                if (script.getName().startsWith("000_")) {
                    // 000 usa IF/BEGIN...END: vai inteiro, como um lote so (o ScriptUtils separaria por ";").
                    try (Statement st = c.createStatement()) {
                        st.execute(Files.readString(script.toPath(), StandardCharsets.UTF_8));
                    }
                    continue;
                }
                ScriptUtils.executeSqlScript(c, new FileSystemResource(script));
            }
            String grants = Files.readString(new File("../database/post/grants.sql").toPath(), StandardCharsets.UTF_8)
                    .replace("$(APP_DB_USER)", APP_USER)
                    .replace("$(APP_DB_PASSWORD)", APP_PASSWORD);
            ScriptUtils.executeSqlScript(c, new ByteArrayResource(grants.getBytes(StandardCharsets.UTF_8)));
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("Falha ao aplicar scripts SQL no banco de teste", e);
        }
    }

    @DynamicPropertySource
    static void dbProps(DynamicPropertyRegistry r) {
        if (DB.isRunning()) {
            r.add("spring.datasource.url", IntegrationTestBase::appDbUrl);
            r.add("spring.datasource.username", () -> APP_USER);
            r.add("spring.datasource.password", () -> APP_PASSWORD);
        }
    }
}
