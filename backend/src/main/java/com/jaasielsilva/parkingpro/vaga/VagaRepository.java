package com.jaasielsilva.parkingpro.vaga;

import com.jaasielsilva.parkingpro.tenant.TenantScopedRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface VagaRepository extends TenantScopedRepository<Vaga> {

    List<Vaga> findByEmpresaIdOrderByCodigoAsc(Long empresaId);

    List<Vaga> findAllByOrderByEmpresaIdAscCodigoAsc();

    long countByEmpresaId(Long empresaId);

    @Query("select v.status, count(v) from Vaga v where (:empresaId is null or v.empresaId = :empresaId) group by v.status")
    List<Object[]> contarPorStatus(@Param("empresaId") Long empresaId);
}
