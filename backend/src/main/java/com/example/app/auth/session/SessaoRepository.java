package com.example.app.auth.session;

import com.example.app.user.Papel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface SessaoRepository extends JpaRepository<Sessao, UUID> {

    /**
     * Sessao valida = nao revogada, dentro da validade e do limite absoluto, de usuario ativo de tenant ativo.
     * Uma consulta so (por PK + PKs): desativar usuario, suspender a organizacao ou mudar o papel vale na proxima
     * requisicao. O papel tem que ser o mesmo do token: um ADMIN rebaixado perde o acesso na hora (o frontend renova o
     * token, que sai com o papel novo).
     */
    @Query("select count(s) > 0 from Sessao s, Usuario u, Tenant t "
            + "where s.id = :id and u.id = s.usuarioId and t.id = u.tenantId "
            + "and s.revogadaEm is null and s.expiraEm > :agora and s.expiraAbsolutoEm > :agora "
            + "and u.ativo = true and t.ativo = true and u.papel = :papel")
    boolean estaAtiva(@Param("id") UUID id, @Param("papel") Papel papel, @Param("agora") Instant agora);

    @Modifying
    @Query("update Sessao s set s.revogadaEm = :agora where s.usuarioId = :usuarioId and s.revogadaEm is null")
    int revogarTodasDoUsuario(@Param("usuarioId") Long usuarioId, @Param("agora") Instant agora);

    @Modifying
    @Query("update Sessao s set s.revogadaEm = :agora "
            + "where s.usuarioId = :usuarioId and s.id <> :mantida and s.revogadaEm is null")
    int revogarOutrasDoUsuario(@Param("usuarioId") Long usuarioId, @Param("mantida") UUID mantida,
                               @Param("agora") Instant agora);

    @Modifying
    @Query("delete from Sessao s where s.expiraEm < :limite")
    int apagarExpiradasAntesDe(@Param("limite") Instant limite);
}
