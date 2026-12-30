package com.example.app.auth;

import com.example.app.audit.AuditService;
import com.example.app.audit.TipoEvento;
import com.example.app.auth.session.SessionService;
import com.example.app.auth.throttle.ThrottleService;
import com.example.app.auth.token.TipoToken;
import com.example.app.auth.token.TokenAcaoService;
import com.example.app.mail.AccountMailer;
import com.example.app.security.AuthPrincipal;
import com.example.app.shared.BusinessException;
import com.example.app.shared.RequestInfo;
import com.example.app.user.Usuario;
import com.example.app.user.UsuarioRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;

/**
 * Fluxos de conta: verificacao de e-mail, recuperacao e troca de senha.
 *
 * <p>Os metodos que usam o limite de tentativas NAO sao {@code @Transactional}: o limite roda primeiro, na transacao
 * dele, e o trabalho vem depois num {@link TransactionTemplate}. Assim nenhuma requisicao segura duas conexoes ao
 * mesmo tempo (pentest PT-A01). O BCrypt tambem fica fora de transacao.
 */
@Service
public class AccountService {

    private static final String INVALID_LINK = "Link invalido ou expirado";

    private final UsuarioRepository usuarios;
    private final PasswordEncoder encoder;
    private final TokenAcaoService tokens;
    private final SessionService sessions;
    private final ThrottleService throttle;
    private final AuditService audit;
    private final RequestInfo request;
    private final AccountMailer mailer;
    private final TransactionTemplate tx;

    public AccountService(UsuarioRepository usuarios, PasswordEncoder encoder, TokenAcaoService tokens,
                          SessionService sessions, ThrottleService throttle, AuditService audit,
                          RequestInfo request, AccountMailer mailer, PlatformTransactionManager tm) {
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.tokens = tokens;
        this.sessions = sessions;
        this.throttle = throttle;
        this.audit = audit;
        this.request = request;
        this.mailer = mailer;
        this.tx = new TransactionTemplate(tm);
    }

    @Transactional
    public void verifyEmail(String token) {
        Long userId = tokens.consumir(token, TipoToken.VERIFICACAO_EMAIL)
                .orElseThrow(() -> BusinessException.badRequest(INVALID_LINK));
        Usuario u = usuarios.findById(userId).orElseThrow(() -> BusinessException.badRequest(INVALID_LINK));
        u.marcarEmailVerificado();
        audit.sucesso(TipoEvento.EMAIL_VERIFICADO, u.getId(), u.getTenantId(), null);
    }

    /** Sempre responde igual, exista a conta ou nao (nao revela quais e-mails estao cadastrados). */
    public void resendVerification(String rawEmail) {
        String email = AuthService.normalize(rawEmail);
        throttle.consume(ThrottleService.ipKey("resend", request.ip()), throttle.maxSensitivePerIp());
        throttle.consume(ThrottleService.emailKey("resend", email), 3);
        tx.executeWithoutResult(s -> usuarios.findByEmail(email)
                .filter(u -> u.isAtivo() && !u.isEmailVerificado()).ifPresent(u -> {
                    String token = tokens.emitir(u.getId(), TipoToken.VERIFICACAO_EMAIL, Duration.ofHours(24));
                    mailer.sendVerification(u.getEmail(), token);
                }));
    }

    /** Sempre responde igual, exista a conta ou nao. */
    public void forgotPassword(String rawEmail) {
        String email = AuthService.normalize(rawEmail);
        throttle.consume(ThrottleService.ipKey("forgot", request.ip()), throttle.maxSensitivePerIp());
        throttle.consume(ThrottleService.emailKey("forgot", email), 3);
        tx.executeWithoutResult(s -> usuarios.findByEmail(email).filter(Usuario::isAtivo).ifPresent(u -> {
            String token = tokens.emitir(u.getId(), TipoToken.RESET_SENHA, Duration.ofHours(1));
            mailer.sendPasswordReset(u.getEmail(), token);
            audit.sucesso(TipoEvento.SENHA_RESET_SOLICITADO, u.getId(), u.getTenantId(), null);
        }));
    }

    public void resetPassword(String token, String novaSenha) {
        throttle.consume(ThrottleService.ipKey("reset", request.ip()), throttle.maxSensitivePerIp());
        String hash = encoder.encode(novaSenha); // BCrypt antes de abrir a transacao
        tx.executeWithoutResult(s -> {
            Long userId = tokens.consumir(token, TipoToken.RESET_SENHA)
                    .orElseThrow(() -> BusinessException.badRequest(INVALID_LINK));
            Usuario u = usuarios.findById(userId).filter(Usuario::isAtivo)
                    .orElseThrow(() -> BusinessException.badRequest(INVALID_LINK));
            u.definirSenhaHash(hash);
            u.marcarEmailVerificado(); // quem recebeu o link no e-mail provou ter acesso a ele
            sessions.revokeAll(u.getId()); // derruba todos os dispositivos: a senha antiga pode estar comprometida
            audit.sucesso(TipoEvento.SENHA_REDEFINIDA, u.getId(), u.getTenantId(), null);
            mailer.sendSecurityNotice(u.getEmail(), "A senha da sua conta foi redefinida pelo link de recuperacao.");
        });
    }

    public void changePassword(AuthPrincipal principal, String senhaAtual, String novaSenha) {
        String key = ThrottleService.userKey("pwd", principal.userId());
        throttle.assertNotBlocked(key);
        String hashAtual = usuarios.findById(principal.userId()).filter(Usuario::isAtivo).map(Usuario::getSenhaHash)
                .orElseThrow(() -> BusinessException.unauthorized("Usuario nao encontrado"));
        if (!encoder.matches(senhaAtual, hashAtual)) {
            throttle.hit(key, throttle.maxLoginPerEmail());
            throw BusinessException.badRequest("Senha atual incorreta");
        }
        String novoHash = encoder.encode(novaSenha);
        tx.executeWithoutResult(s -> {
            Usuario u = usuarios.findById(principal.userId()).filter(Usuario::isAtivo)
                    .orElseThrow(() -> BusinessException.unauthorized("Usuario nao encontrado"));
            if (!u.getSenhaHash().equals(hashAtual)) {
                // A senha mudou entre a conferencia e agora (outra requisicao): confere de novo do zero.
                throw BusinessException.conflict("A senha foi alterada em outra sessao. Tente de novo.");
            }
            u.definirSenhaHash(novoHash);
            sessions.revokeOthers(u.getId(), principal.sessionId()); // mantem so esta sessao
            audit.sucesso(TipoEvento.SENHA_ALTERADA, u.getId(), u.getTenantId(), null);
            mailer.sendSecurityNotice(u.getEmail(), "A senha da sua conta foi alterada.");
        });
    }
}
