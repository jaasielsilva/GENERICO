package com.example.app.auth;

import com.example.app.audit.AuditService;
import com.example.app.audit.TipoEvento;
import com.example.app.auth.AuthDtos.LoginRequest;
import com.example.app.auth.AuthDtos.RegisterRequest;
import com.example.app.auth.AuthDtos.UserResponse;
import com.example.app.auth.mfa.MfaService;
import com.example.app.auth.session.SessionService;
import com.example.app.auth.session.SessionService.IssuedTokens;
import com.example.app.auth.throttle.ThrottleService;
import com.example.app.auth.token.TipoToken;
import com.example.app.auth.token.TokenAcaoService;
import com.example.app.config.AppProperties;
import com.example.app.mail.AccountMailer;
import com.example.app.security.AuthPrincipal;
import com.example.app.security.JwtService;
import com.example.app.shared.BusinessException;
import com.example.app.shared.RequestInfo;
import com.example.app.tenant.TenantRepository;
import com.example.app.user.Usuario;
import com.example.app.user.UsuarioRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UsuarioRepository usuarios;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final SessionService sessions;
    private final ThrottleService throttle;
    private final AuditService audit;
    private final RequestInfo request;
    private final MfaService mfa;
    private final TokenAcaoService tokens;
    private final AccountMailer mailer;
    private final AppProperties props;
    private final RegistrationWriter registrationWriter;
    private final TenantRepository tenants;
    // Hash descartavel: gasta o mesmo tempo de BCrypt quando o e-mail nao existe (evita enumeracao por timing).
    private final String dummyHash;

    public AuthService(UsuarioRepository usuarios, PasswordEncoder encoder, JwtService jwt, SessionService sessions,
                       ThrottleService throttle, AuditService audit, RequestInfo request, MfaService mfa,
                       TokenAcaoService tokens, AccountMailer mailer, AppProperties props,
                       RegistrationWriter registrationWriter, TenantRepository tenants) {
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.jwt = jwt;
        this.sessions = sessions;
        this.throttle = throttle;
        this.audit = audit;
        this.request = request;
        this.mfa = mfa;
        this.tokens = tokens;
        this.mailer = mailer;
        this.props = props;
        this.registrationWriter = registrationWriter;
        this.tenants = tenants;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    /** Resultado do login: tokens prontos OU a exigencia do segundo fator. */
    public record LoginOutcome(IssuedTokens tokens, String mfaToken) {
        public boolean mfaRequired() {
            return mfaToken != null;
        }
    }

    public void register(RegisterRequest req) {
        if (!props.registrationEnabled()) {
            throw BusinessException.forbidden("O cadastro esta desabilitado");
        }
        throttle.consume(ThrottleService.ipKey("register", request.ip()), throttle.maxSensitivePerIp());

        String email = normalize(req.email());
        if (usuarios.existsByEmail(email)) {
            encoder.matches(req.senha(), dummyHash);
            return;
        }
        Usuario u;
        try {
            u = registrationWriter.create(req, email, encoder.encode(req.senha()));
        } catch (DataIntegrityViolationException ex) {
            // A unique constraint arbitrates concurrent signups. Keep duplicate-email responses generic too.
            if (!usuarios.existsByEmail(email)) {
                throw ex;
            }
            encoder.matches(req.senha(), dummyHash);
            return;
        }
        String token = tokens.emitir(u.getId(), TipoToken.VERIFICACAO_EMAIL, Duration.ofHours(24));
        mailer.sendVerification(u.getEmail(), token);
        audit.sucesso(TipoEvento.CADASTRO, u.getId(), u.getTenantId(), null);
    }

    /**
     * Sem @Transactional de proposito: o limite de tentativas e a auditoria usam transacoes proprias. Com uma
     * transacao externa aberta, cada login seguraria 2 conexoes do pool e uma rajada de logins em paralelo
     * esgotaria o pool (a API inteira travaria). Cada passo aqui usa uma conexao por vez.
     */
    public LoginOutcome login(LoginRequest req) {
        String email = normalize(req.email());
        String emailKey = ThrottleService.emailKey("login", email);
        String ipKey = ThrottleService.ipKey("login", request.ip());
        // A tentativa e contada ANTES de conferir a senha: requisicoes paralelas nao furam o limite.
        acquireBoth(ipKey, throttle.maxLoginPerIp(), emailKey, throttle.maxLoginPerEmail());

        Usuario u = usuarios.findByEmail(email).orElse(null);
        boolean passwordOk = encoder.matches(req.senha(), u != null ? u.getSenhaHash() : dummyHash);
        // Mensagem unica para e-mail inexistente, senha errada ou usuario inativo (nao revela qual).
        if (u == null || !passwordOk || !u.isAtivo()) {
            audit.falha(TipoEvento.LOGIN_FALHA, u != null ? u.getId() : null, u != null ? u.getTenantId() : null,
                    email, "credenciais invalidas");
            throw BusinessException.unauthorized("Credenciais invalidas");
        }
        if (!u.isEmailVerificado()) {
            audit.falha(TipoEvento.LOGIN_FALHA, u.getId(), u.getTenantId(), email, "e-mail nao verificado");
            throw BusinessException.forbidden("Confirme seu e-mail antes de entrar");
        }
        exigirTenantAtivo(u, email);
        throttle.reset(emailKey);
        throttle.release(ipKey);
        if (u.isMfaAtivo()) {
            audit.sucesso(TipoEvento.LOGIN_MFA_PENDENTE, u.getId(), u.getTenantId(), "senha correta, aguardando MFA");
            return new LoginOutcome(null, jwt.generateMfaToken(u.getId()));
        }
        return complete(u);
    }

    /** Segundo passo do login quando o MFA esta ativo. Sem @Transactional pelo mesmo motivo do login(). */
    public LoginOutcome verifyMfa(String mfaToken, String codigo) {
        Long userId = jwt.parseMfaToken(mfaToken)
                .orElseThrow(() -> BusinessException.unauthorized("Verificacao expirada. Entre novamente."));
        String userKey = ThrottleService.userKey("mfa", userId);
        String ipKey = ThrottleService.ipKey("mfa", request.ip());
        acquireBoth(ipKey, throttle.maxLoginPerIp(), userKey, throttle.maxLoginPerEmail());

        MfaService.LoginCheck check = mfa.checkLoginCode(userId, codigo)
                .orElseThrow(() -> BusinessException.unauthorized("Verificacao expirada. Entre novamente."));
        Usuario u = check.user();
        if (check.result() == MfaService.CodeResult.INVALID) {
            audit.falha(TipoEvento.MFA_FALHA, u.getId(), u.getTenantId(), null, "codigo MFA invalido no login");
            throw BusinessException.unauthorized("Codigo invalido");
        }
        if (check.result() == MfaService.CodeResult.RECOVERY) {
            audit.sucesso(TipoEvento.MFA_CODIGO_RECUPERACAO_USADO, u.getId(), u.getTenantId(), null);
        }
        exigirTenantAtivo(u, null);
        throttle.reset(userKey);
        throttle.release(ipKey);
        return complete(u);
    }

    /** Renova o par de tokens a partir do cookie de refresh. */
    public IssuedTokens refresh(String rawRefreshToken) {
        return sessions.rotate(rawRefreshToken);
    }

    /** Encerra a sessao do cookie de refresh e/ou a do access token atual. Idempotente. */
    public void logout(String rawRefreshToken, AuthPrincipal principal) {
        var fromCookie = sessions.revokeByRefresh(rawRefreshToken);
        if (principal != null) {
            sessions.revoke(principal.sessionId());
        }
        Long userId = principal != null ? principal.userId() : fromCookie.orElse(null);
        if (userId != null) {
            audit.sucesso(TipoEvento.LOGOUT, userId, principal != null ? principal.tenantId() : null, null);
        }
    }

    public void logoutAll(AuthPrincipal principal) {
        sessions.revokeAll(principal.userId());
        audit.sucesso(TipoEvento.LOGOUT_TODOS, principal.userId(), principal.tenantId(), null);
    }

    @Transactional(readOnly = true)
    public UserResponse me(Long userId) {
        return usuarios.findById(userId)
                .filter(Usuario::isAtivo)
                .map(AuthService::toResponse)
                .orElseThrow(() -> BusinessException.unauthorized("Usuario nao encontrado"));
    }

    /** Reserva uma tentativa nas duas chaves; se a segunda negar, devolve a primeira. */
    private void acquireBoth(String ipKey, int maxIp, String subjectKey, int maxSubject) {
        throttle.acquire(ipKey, maxIp);
        try {
            throttle.acquire(subjectKey, maxSubject);
        } catch (RuntimeException ex) {
            throttle.release(ipKey);
            throw ex;
        }
    }

    /** Organizacao suspensa (ex.: inadimplencia) nao entra, mesmo com senha e MFA corretos. */
    private void exigirTenantAtivo(Usuario u, String email) {
        if (!tenants.isAtivo(u.getTenantId())) {
            audit.falha(TipoEvento.LOGIN_FALHA, u.getId(), u.getTenantId(), email, "organizacao suspensa");
            throw BusinessException.locked("O acesso desta organizacao esta suspenso. Fale com o suporte.");
        }
    }

    private LoginOutcome complete(Usuario u) {
        IssuedTokens issued = sessions.start(u);
        audit.sucesso(TipoEvento.LOGIN_SUCESSO, u.getId(), u.getTenantId(), null);
        return new LoginOutcome(issued, null);
    }

    static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    static UserResponse toResponse(Usuario u) {
        return new UserResponse(u.getId(), u.getNome(), u.getEmail(), u.getPapel(), u.getTenantId(),
                u.isEmailVerificado(), u.isMfaAtivo());
    }
}
