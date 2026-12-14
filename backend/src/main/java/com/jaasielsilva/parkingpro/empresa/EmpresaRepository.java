package com.jaasielsilva.parkingpro.empresa;

import com.jaasielsilva.parkingpro.tenant.TenantScopedRepository;

import java.util.List;

public interface EmpresaRepository extends TenantScopedRepository<Empresa> {

    List<Empresa> findAllByOrderByNomeAsc();

    boolean existsByNomeIgnoreCase(String nome);

    boolean existsByNomeIgnoreCaseAndIdNot(String nome, Long id);
}
