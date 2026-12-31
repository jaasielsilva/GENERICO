package com.example.app.tenant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantRepository extends JpaRepository<Tenant, Long> {

    @Query(value = "SELECT NEXT VALUE FOR dbo.tenant_id_seq", nativeQuery = true)
    long nextId();

    /** true so se o tenant existe e esta ativo. */
    @Query("select count(t) > 0 from Tenant t where t.id = :id and t.ativo = true")
    boolean isAtivo(@Param("id") Long id);
}
