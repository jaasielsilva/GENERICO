package com.example.app.auth.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Marca como usado de forma atomica: so uma requisicao concorrente consegue (retorna 1). */
    @Modifying
    @Query("update RefreshToken r set r.usadoEm = :agora where r.id = :id and r.usadoEm is null")
    int marcarUsado(@Param("id") Long id, @Param("agora") Instant agora);

    @Modifying
    @Query("delete from RefreshToken r where r.expiraEm < :limite")
    int apagarExpiradosAntesDe(@Param("limite") Instant limite);
}
