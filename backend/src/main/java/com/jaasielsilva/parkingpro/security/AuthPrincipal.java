package com.jaasielsilva.parkingpro.security;

import com.jaasielsilva.parkingpro.user.Papel;

import java.util.UUID;

/** Identidade autenticada extraida do access token. E a unica fonte de verdade sobre "quem e o usuario e de qual tenant". */
public record AuthPrincipal(Long userId, String email, Papel papel, Long tenantId, UUID sessionId) {
}
