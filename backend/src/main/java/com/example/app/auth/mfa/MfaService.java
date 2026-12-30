package com.example.app.auth.mfa;

import com.example.app.audit.AuditService;
import com.example.app.audit.TipoEvento;
import com.example.app.auth.throttle.ThrottleService;
import com.example.app.config.AppProperties;
import com.example.app.mail.AccountMailer;
import com.example.app.shared.BusinessException;
import com.example.app.shared.Hashing;
import com.example.app.user.Usuario;
import com.example.app.user.UsuarioRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;

/**
 * Configuracao e uso do segundo fator (TOTP + codigos de recuperacao).
 *
 * <p>setup/enable/disable NAO sao {@code @Transactional}: senha e codigo sao conferidos fora de transacao, a falha
 * e contada e auditada fora dela (ThrottleService exige isso) e so a mudanca vai num {@link TransactionTemplate}.
 */
@Service
public class MfaService {

    private static final int RECOVERY_CODES = 8;
    private static final String RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // sem 0/O/1/I

    private final UsuarioRepository usuarios;
    private final MfaRecoveryCodeRepository recoveryCodes;
    private final TotpService totp;
    private final SecretCipher cipher;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final ThrottleService throttle;
    private final AccountMailer mailer;
    private final String issuer;
    private final TransactionTemplate tx;

    public MfaService(UsuarioRepository usuarios, MfaRecoveryCodeRepository recoveryCodes, TotpService totp,
                      SecretCipher cipher, PasswordEncoder encoder, AuditService audit, ThrottleService throttle,
                      AccountMailer mailer, AppProperties props, PlatformTransactionManager tm) {
        this.usuarios = usuarios;
        this.recoveryCodes = recoveryCodes;
        this.totp = totp;
        this.cipher = cipher;
        this.encoder = encoder;
        this.audit = audit;
        this.throttle = throttle;
        this.mailer = mailer;
        this.issuer = props.mfa().issuer();
        this.tx = new TransactionTemplate(tm);
    }

    public record Setup(String secret, String otpauthUri) {
    }

    /**
     * Gera um segredo novo (ainda inativo). Exige a senha atual: sem isso, quem pegasse uma sessao aberta (ou um
     * access token roubado) poderia ligar o MFA com o proprio celular e trancar o dono fora da conta.
     * O MFA so passa a valer depois de confirmar um codigo em enable().
     */
    public Setup setup(Long userId, String senha) {
        String key = ThrottleService.userKey("mfa", userId);
        throttle.assertNotBlocked(key);
        Usuario lido = load(userId);
        if (lido.isMfaAtivo()) {
            throw BusinessException.conflict("O MFA ja esta ativo. Desative-o antes de configurar de novo.");
        }
        if (senha == null || !encoder.matches(senha, lido.getSenhaHash())) {
            throttle.hit(key, throttle.maxLoginPerEmail());
            audit.falha(TipoEvento.MFA_FALHA, lido.getId(), lido.getTenantId(), null, "senha errada ao configurar o MFA");
            // 400 (e nao 401): 401 faria o frontend achar que a sessao expirou.
            throw BusinessException.badRequest("Senha incorreta");
        }
        byte[] secret = totp.newSecret();
        return tx.execute(s -> {
            Usuario u = load(userId);
            if (u.isMfaAtivo()) {
                throw BusinessException.conflict("O MFA ja esta ativo. Desative-o antes de configurar de novo.");
            }
            u.iniciarConfiguracaoMfa(cipher.encrypt(secret));
            return new Setup(totp.base32(secret), totp.otpauthUri(issuer, u.getEmail(), secret));
        });
    }

    /** Confirma o primeiro codigo, ativa o MFA e devolve os codigos de recuperacao (mostrados uma unica vez). */
    public List<String> enable(Long userId, String code) {
        String key = ThrottleService.userKey("mfa", userId);
        throttle.assertNotBlocked(key);
        Usuario lido = load(userId);
        if (lido.isMfaAtivo() || lido.getMfaSegredo() == null) {
            throw BusinessException.conflict("Inicie a configuracao do MFA primeiro.");
        }
        String segredo = lido.getMfaSegredo();
        OptionalLong step = totp.verify(cipher.decrypt(segredo), code, null, Instant.now());
        if (step.isEmpty()) {
            throttle.hit(key, throttle.maxLoginPerEmail());
            audit.falha(TipoEvento.MFA_FALHA, lido.getId(), lido.getTenantId(), null, "confirmacao do MFA");
            throw BusinessException.badRequest("Codigo invalido");
        }
        return tx.execute(s -> {
            Usuario u = load(userId);
            // O segredo conferido tem que ser o mesmo que esta no banco agora (outro setup pode ter trocado).
            if (u.isMfaAtivo() || !segredo.equals(u.getMfaSegredo())) {
                throw BusinessException.conflict("Inicie a configuracao do MFA primeiro.");
            }
            u.ativarMfa(step.getAsLong());
            List<String> codes = generateRecoveryCodes(u.getId());
            audit.sucesso(TipoEvento.MFA_HABILITADO, u.getId(), u.getTenantId(), null);
            mailer.sendSecurityNotice(u.getEmail(), "A verificacao em duas etapas (MFA) da sua conta foi ativada.");
            return codes;
        });
    }

    /** Exige senha E um codigo valido (TOTP ou de recuperacao) para desativar. */
    public void disable(Long userId, String senha, String code) {
        String key = ThrottleService.userKey("mfa", userId);
        throttle.assertNotBlocked(key);
        Usuario lido = load(userId);
        if (!lido.isMfaAtivo()) {
            throw BusinessException.conflict("O MFA nao esta ativo.");
        }
        boolean senhaOk = senha != null && encoder.matches(senha, lido.getSenhaHash()); // BCrypt fora da transacao
        // Conferir o codigo grava (passo do TOTP usado, codigo de recuperacao consumido): transacao curta.
        CodeResult result = !senhaOk ? CodeResult.INVALID : tx.execute(s -> {
            Usuario u = load(userId);
            if (!u.isMfaAtivo()) {
                throw BusinessException.conflict("O MFA nao esta ativo.");
            }
            CodeResult r = verifyCode(u, code);
            if (r == CodeResult.INVALID) {
                return r;
            }
            if (r == CodeResult.RECOVERY) {
                audit.sucesso(TipoEvento.MFA_CODIGO_RECUPERACAO_USADO, u.getId(), u.getTenantId(), null);
            }
            u.desativarMfa();
            recoveryCodes.apagarDoUsuario(u.getId());
            audit.sucesso(TipoEvento.MFA_DESABILITADO, u.getId(), u.getTenantId(), null);
            mailer.sendSecurityNotice(u.getEmail(), "A verificacao em duas etapas (MFA) da sua conta foi desativada.");
            return r;
        });
        if (result == CodeResult.INVALID) {
            throttle.hit(key, throttle.maxLoginPerEmail());
            audit.falha(TipoEvento.MFA_FALHA, lido.getId(), lido.getTenantId(), null, "tentativa de desativar o MFA");
            // 400 (e nao 401): 401 faria o frontend achar que a sessao expirou e desconectar o usuario.
            throw BusinessException.badRequest("Senha ou codigo invalido");
        }
    }

    /** Resultado da conferencia de um codigo do segundo fator. */
    public enum CodeResult { TOTP, RECOVERY, INVALID }

    /** Usuario e resultado da conferencia no login. */
    public record LoginCheck(Usuario user, CodeResult result) {
    }

    /**
     * Segundo passo do login numa transacao CURTA e sem auditoria dentro dela: quem chama audita depois.
     * Assim cada requisicao usa uma conexao do pool por vez e uma rajada de tentativas nao esgota o pool.
     * Devolve vazio se o usuario nao existe, esta inativo ou nao tem MFA.
     */
    @Transactional
    public java.util.Optional<LoginCheck> checkLoginCode(Long userId, String code) {
        return usuarios.findById(userId)
                .filter(Usuario::isAtivo)
                .filter(Usuario::isMfaAtivo)
                .map(u -> new LoginCheck(u, verifyCode(u, code)));
    }

    /** Confere TOTP (com protecao contra replay) ou codigo de recuperacao (uso unico). Deve rodar numa transacao. */
    CodeResult verifyCode(Usuario u, String code) {
        if (code == null || u.getMfaSegredo() == null) {
            return CodeResult.INVALID;
        }
        String normalized = code.trim();
        OptionalLong step = totp.verify(cipher.decrypt(u.getMfaSegredo()), normalized, u.getMfaUltimoPasso(), Instant.now());
        if (step.isPresent()) {
            u.registrarPassoMfa(step.getAsLong());
            return CodeResult.TOTP;
        }
        String recovery = normalized.toUpperCase(Locale.ROOT).replace("-", "").replace(" ", "");
        if (recovery.length() == 10
                && recoveryCodes.consumir(u.getId(), Hashing.sha256Hex(recovery), Instant.now()) == 1) {
            return CodeResult.RECOVERY;
        }
        return CodeResult.INVALID;
    }

    private List<String> generateRecoveryCodes(Long userId) {
        recoveryCodes.apagarDoUsuario(userId);
        List<String> shown = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            StringBuilder raw = new StringBuilder();
            for (int c = 0; c < 10; c++) {
                raw.append(RECOVERY_ALPHABET.charAt(Hashing.randomInt(RECOVERY_ALPHABET.length())));
            }
            recoveryCodes.save(new MfaRecoveryCode(userId, Hashing.sha256Hex(raw.toString())));
            shown.add(raw.substring(0, 5) + "-" + raw.substring(5));
        }
        return shown;
    }

    private Usuario load(Long userId) {
        return usuarios.findById(userId).orElseThrow(() -> BusinessException.unauthorized("Usuario nao encontrado"));
    }
}
