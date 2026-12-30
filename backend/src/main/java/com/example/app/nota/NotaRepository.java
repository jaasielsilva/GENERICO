package com.example.app.nota;

import com.example.app.tenant.TenantScopedRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Repare: nenhum metodo menciona tenant. O filtro e automatico (TenantScopedEntity + @TenantId). */
public interface NotaRepository extends TenantScopedRepository<Nota> {

    Page<Nota> findAllByCriadoPor(Long criadoPor, Pageable pageable);
}
