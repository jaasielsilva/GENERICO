package com.example.app.database;

import com.example.app.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A aplicacao roda com o usuario de runtime: le e escreve dados, mas nao altera schema nem reescreve a auditoria. */
@SpringBootTest
class DatabasePermissionsIntegrationTest extends IntegrationTestBase {

    @Autowired JdbcTemplate jdbc;

    @Test
    void aplicacaoConectaComOUsuarioDeRuntime() {
        assertThat(jdbc.queryForObject("SELECT SUSER_SNAME()", String.class)).isEqualTo(APP_USER);
    }

    @Test
    void runtimeNaoAlteraNemApagaAAuditoria() throws Exception {
        try (Connection admin = adminConnection(); Statement st = admin.createStatement()) {
            st.execute("INSERT INTO evento_auditoria (tipo, resultado, detalhe) VALUES ('LOGIN_FALHA', 'FALHA', 'teste de permissao')");
        }
        assertThatThrownBy(() -> jdbc.update("UPDATE evento_auditoria SET detalhe = 'adulterado'"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("permission");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM evento_auditoria"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("permission");
        jdbc.update("INSERT INTO evento_auditoria (tipo, resultado, detalhe) VALUES ('LOGOUT', 'SUCESSO', 'runtime pode inserir')");
    }

    @Test
    void runtimeNaoMexeNoControleDeScripts() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO schema_version (script, checksum) VALUES ('999_falso.sql', REPLICATE('0', 64))"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("permission");
    }

    @Test
    void runtimeNaoTemDdl() {
        assertThatThrownBy(() -> jdbc.execute("CREATE TABLE tabela_intrusa (id INT)"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("permission");
        assertThatThrownBy(() -> jdbc.execute("DROP TABLE nota"))
                .isInstanceOf(DataAccessException.class);
    }
}
