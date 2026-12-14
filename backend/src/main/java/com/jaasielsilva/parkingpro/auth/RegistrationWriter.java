package com.jaasielsilva.parkingpro.auth;

import com.jaasielsilva.parkingpro.auth.AuthDtos.RegisterRequest;
import com.jaasielsilva.parkingpro.tenant.Tenant;
import com.jaasielsilva.parkingpro.tenant.TenantRepository;
import com.jaasielsilva.parkingpro.user.Papel;
import com.jaasielsilva.parkingpro.user.Usuario;
import com.jaasielsilva.parkingpro.user.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates the workspace and its first owner atomically. */
@Service
public class RegistrationWriter {

    private final TenantRepository tenants;
    private final UsuarioRepository users;

    public RegistrationWriter(TenantRepository tenants, UsuarioRepository users) {
        this.tenants = tenants;
        this.users = users;
    }

    @Transactional
    public Usuario create(RegisterRequest request, String normalizedEmail, String passwordHash) {
        long tenantId = tenants.nextId();
        tenants.saveAndFlush(new Tenant(tenantId, request.organizacao().trim()));
        // The server grants owner access only within this newly created tenant; the client cannot select a role.
        return users.saveAndFlush(new Usuario(tenantId, request.nome().trim(), normalizedEmail,
                passwordHash, Papel.ADMIN));
    }
}
