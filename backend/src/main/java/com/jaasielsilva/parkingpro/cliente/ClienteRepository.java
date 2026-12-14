package com.jaasielsilva.parkingpro.cliente;

import com.jaasielsilva.parkingpro.tenant.TenantScopedRepository;

import java.util.List;
import java.util.Optional;

public interface ClienteRepository extends TenantScopedRepository<Cliente> {

    List<Cliente> findAllByOrderByNomeAsc();

    List<Cliente> findAllByAtivoTrue();

    Optional<Cliente> findByDocumento(String documento);

    boolean existsByDocumento(String documento);
}
