package com.example.app.shared;

import com.example.app.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A limpeza diaria apaga so o que ja expirou e nunca mexe na auditoria. */
@SpringBootTest
class HousekeepingJobIntegrationTest extends IntegrationTestBase {

    @Autowired HousekeepingJob job;
    @Autowired JdbcTemplate jdbc;

    @Test
    void apagaTentativasEExpiradosMasPreservaOQueValeEAAuditoria() {
        String velha = "teste:velha:" + UUID.randomUUID();
        String nova = "teste:nova:" + UUID.randomUUID();
        jdbc.update("INSERT INTO login_tentativa (chave, tentativas, janela_inicio) VALUES (?, 1, DATEADD(DAY, -2, SYSUTCDATETIME()))", velha);
        jdbc.update("INSERT INTO login_tentativa (chave, tentativas, janela_inicio) VALUES (?, 1, SYSUTCDATETIME())", nova);
        Integer auditoriaAntes = jdbc.queryForObject("SELECT COUNT(*) FROM evento_auditoria", Integer.class);

        job.limpar();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM login_tentativa WHERE chave = ?", Integer.class, velha)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM login_tentativa WHERE chave = ?", Integer.class, nova)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM evento_auditoria", Integer.class)).isEqualTo(auditoriaAntes);
    }
}
