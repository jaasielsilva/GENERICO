package com.example.app.auth.session;

import com.example.app.audit.AuditService;
import com.example.app.audit.TipoEvento;
import com.example.app.config.AppProperties;
import com.example.app.security.AuthPrincipal;
import com.example.app.security.JwtService;
import com.example.app.shared.BusinessException;
import com.example.app.shared.Hashing;
import com.example.app.shared.RequestInfo;
import com.example.app.tenant.TenantRepository;
import com.example.app.user.Usuario;
import com.example.app.user.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Sessoes e refresh tokens.
 * - Cada login cria uma sessao; o access token carrega o id dela e e invalidado quando ela e revogada.
 * - O refresh token e opaco, de uso unico e rotacionado a cada uso. Reapresentar um refresh token JA usado
 *   (alem de uma pequena tolerancia para abas concorrentes) indica roubo: a sessao inteira e revogada.
 */
@Service
public class SessionService {

    private final SessaoRepository sessoes;
    private final RefreshTokenRepository refreshTokens;
    private final UsuarioRepository usuarios;
    private final JwtService jwt;
    private final AuditService audit;
    private final RequestInfo request;
    private final TenantRepository tenants;
    private final Duration refreshTtl;
    /** Tempo de vida maximo de uma sessao, contado do login. */
    private final Duration maxSession;
    /** Tolerancia para duas abas do mesmo navegador renovarem ao mesmo tempo com o mesmo cookie. */
    private final Duration reuseGrace;

    public SessionService(SessaoRepository sessoes, RefreshTokenRepository refreshTokens, UsuarioRepository usuarios,
                          JwtService jwt, AuditService audit, RequestInfo request, TenantRepository tenants,
                          AppProperties props) {
        this.sessoes = sessoes;
        this.refreshTokens = refreshTokens;
        this.usuarios = usuarios;
        this.jwt = jwt;
        this.audit = audit;
        this.request = request;
        this.tenants = tenants;
        this.refreshTtl = Duration.ofDays(props.refresh().days());
        this.maxSession = Duration.ofDays(props.refresh().maxSessionDays());
        this.reuseGrace = Duration.ofSeconds(props.refresh().reuseGraceSeconds());
    }

    public record IssuedTokens(String accessToken, long expiresInSeconds, String refreshToken, Duration refreshTtl) {
    }

    @Transactional
    public IssuedTokens start(Usuario u) {
        Instant now = Instant.now();
        Sessao s = sessoes.save(new Sessao(u.getId(), now.plus(refreshTtl), now.plus(maxSession),
                request.ip(), request.userAgent()));
        return issue(u, s, now);
    }

    /** Troca um refresh token valido por um novo par de tokens (rotacao). */
    @Transactional(noRollbackFor = BusinessException.class)
    public IssuedTokens rotate(String rawRefresh) {
        if (rawRefresh == null || rawRefresh.isBlank()) {
            throw BusinessException.unauthorized("Sessao expirada");
        }
        Instant now = Instant.now();
        RefreshToken token = refreshTokens.findByTokenHash(Hashing.sha256Hex(rawRefresh))
                .orElseThrow(() -> BusinessException.unauthorized("Sessao expirada"));
        Sessao sessao = sessoes.findById(token.getSessaoId())
                .orElseThrow(() -> BusinessException.unauthorized("Sessao expirada"));
        Usuario user = usuarios.findById(sessao.getUsuarioId()).orElse(null);

        if (!sessao.estaAtiva(now) || token.getExpiraEm().isBefore(now) || user == null || !user.isAtivo()
                || !tenants.isAtivo(user.getTenantId())) {
            throw BusinessException.unauthorized("Sessao expirada");
        }
        // Marca o token como usado de forma atomica: se outra requisicao ganhou a corrida, segue como reuso.
        if (token.getUsadoEm() == null && refreshTokens.marcarUsado(token.getId(), now) == 1) {
            sessao.estenderAte(now.plus(refreshTtl));
            return issue(user, sessao, now);
        }
        // Token ja usado. Dentro da tolerancia (abas concorrentes, ADR 0004) segue, auditado como aviso;
        // fora dela e sinal de roubo: a sessao inteira cai.
        Instant usadoEm = token.getUsadoEm() != null ? token.getUsadoEm() : now;
        if (usadoEm.isBefore(now.minus(reuseGrace))) {
            sessao.revogar(now);
            audit.falha(TipoEvento.REFRESH_REUSO, user.getId(), user.getTenantId(), null,
                    "refresh token reutilizado: sessao revogada");
            throw BusinessException.unauthorized("Sessao expirada");
        }
        audit.falha(TipoEvento.REFRESH_REUSO_GRACE, user.getId(), user.getTenantId(), null,
                "refresh token reutilizado dentro do grace period");
        sessao.estenderAte(now.plus(refreshTtl));
        return issue(user, sessao, now);
    }

    /** Revoga a sessao dona do refresh token informado. Retorna o usuario, se havia sessao. */
    @Transactional
    public Optional<Long> revokeByRefresh(String rawRefresh) {
        if (rawRefresh == null || rawRefresh.isBlank()) {
            return Optional.empty();
        }
        return refreshTokens.findByTokenHash(Hashing.sha256Hex(rawRefresh))
                .flatMap(t -> sessoes.findById(t.getSessaoId()))
                .map(s -> {
                    s.revogar(Instant.now());
                    return s.getUsuarioId();
                });
    }

    @Transactional
    public void revoke(UUID sessionId) {
        sessoes.findById(sessionId).ifPresent(s -> s.revogar(Instant.now()));
    }

    @Transactional
    public void revokeAll(Long userId) {
        sessoes.revogarTodasDoUsuario(userId, Instant.now());
    }

    @Transactional
    public void revokeOthers(Long userId, UUID keep) {
        sessoes.revogarOutrasDoUsuario(userId, keep, Instant.now());
    }

    private IssuedTokens issue(Usuario u, Sessao s, Instant now) {
        String raw = Hashing.randomToken(32);
        // O refresh token (e o cookie) vivem no maximo ate a sessao expirar.
        Instant expira = s.getExpiraEm();
        refreshTokens.save(new RefreshToken(s.getId(), Hashing.sha256Hex(raw), expira));
        String access = jwt.generateAccess(new AuthPrincipal(u.getId(), u.getEmail(), u.getPapel(), u.getTenantId(), s.getId()));
        return new IssuedTokens(access, jwt.accessSeconds(), raw, Duration.between(now, expira));
    }
}
