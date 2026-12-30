package com.example.app.auth.throttle;

import com.example.app.config.AppProperties;
import com.example.app.shared.Hashing;
import com.example.app.shared.TooManyRequestsException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Limite de tentativas com bloqueio temporario, guardado no banco (vale com varias instancias da API).
 * Cada operacao de escrita roda em transacao PROPRIA: o registro de uma falha nao e desfeito
 * quando a requisicao termina com erro (que e justamente o caso de uso).
 *
 * <p>Regra: chame as escritas FORA de transacao (o metodo de servico que usa o limite nao e {@code @Transactional};
 * o trabalho de verdade vai num {@code TransactionTemplate} depois). Dentro de uma transacao, cada requisicao
 * seguraria uma conexao e pediria outra: uma rajada de requisicoes enche o pool e trava a API inteira
 * (pentest PT-A01). Por isso as escritas falham na hora se houver transacao aberta, e os testes pegam o erro.
 */
@Service
public class ThrottleService {

    private final LoginTentativaRepository repo;
    private final AppProperties.Throttle cfg;
    private final TransactionTemplate tx;

    public ThrottleService(LoginTentativaRepository repo, AppProperties props, PlatformTransactionManager tm) {
        this.repo = repo;
        this.cfg = props.throttle();
        this.tx = new TransactionTemplate(tm);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Chave por e-mail: guarda o HASH, nao o endereco. */
    public static String emailKey(String scope, String email) {
        return scope + ":email:" + Hashing.sha256Hex(email);
    }

    public static String ipKey(String scope, String ip) {
        return scope + ":ip:" + (ip == null ? "desconhecido" : ip);
    }

    public static String userKey(String scope, Long userId) {
        return scope + ":user:" + userId;
    }

    /** Lanca 429 se alguma das chaves esta bloqueada agora. */
    public void assertNotBlocked(String... keys) {
        Instant now = Instant.now();
        List<LoginTentativa> blocked = repo.bloqueadas(Arrays.asList(keys), now);
        blocked.stream()
                .map(LoginTentativa::getBloqueadoAte)
                .max(Comparator.naturalOrder())
                .ifPresent(until -> {
                    throw new TooManyRequestsException(Duration.between(now, until).toSeconds() + 1);
                });
    }

    /** Conta uma tentativa (normalmente uma falha) e bloqueia ao atingir o maximo na janela. */
    public void hit(String key, int max) {
        requireNoTransaction();
        try {
            tx.executeWithoutResult(s -> doHit(key, max));
        } catch (DataIntegrityViolationException racedInsert) {
            // Duas requisicoes criaram a mesma chave ao mesmo tempo: a segunda tenta de novo, agora encontrando a linha.
            tx.executeWithoutResult(s -> doHit(key, max));
        }
    }

    /**
     * Reserva uma tentativa ANTES do trabalho (atomico: a linha fica travada durante a contagem). Lanca 429 se a chave
     * ja estava bloqueada ou se esta tentativa passa do limite. Use antes de conferir senha ou codigo, para que
     * requisicoes paralelas nao passem todas pela checagem antes de a primeira falha ser contada.
     * Permite exatamente {@code max} tentativas por janela; a seguinte e bloqueada.
     */
    public void acquire(String key, int max) {
        requireNoTransaction();
        Instant blockedUntil;
        try {
            blockedUntil = tx.execute(s -> doAcquire(key, max));
        } catch (DataIntegrityViolationException racedInsert) {
            blockedUntil = tx.execute(s -> doAcquire(key, max));
        }
        if (blockedUntil != null) {
            throw new TooManyRequestsException(Duration.between(Instant.now(), blockedUntil).toSeconds() + 1);
        }
    }

    /** Devolve uma tentativa reservada por {@link #acquire} (ex.: login certo nao conta no limite por IP). */
    public void release(String key) {
        requireNoTransaction();
        tx.executeWithoutResult(s -> repo.buscarParaAtualizar(key).ifPresent(LoginTentativa::decrementar));
    }

    /** Conta a tentativa e ja lanca 429 se passou do limite: para acoes sensiveis (cadastro, esqueci a senha...). */
    public void consume(String key, int max) {
        hit(key, max);
        assertNotBlocked(key);
    }

    public void reset(String key) {
        requireNoTransaction();
        tx.executeWithoutResult(s -> repo.apagarPorChave(key));
    }

    public int maxLoginPerEmail() {
        return cfg.maxLoginPerEmail();
    }

    public int maxLoginPerIp() {
        return cfg.maxLoginPerIp();
    }

    public int maxSensitivePerIp() {
        return cfg.maxSensitivePerIp();
    }

    private static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("ThrottleService deve ser chamado fora de transacao (veja o javadoc da classe)");
        }
    }

    /** Devolve o fim do bloqueio se a tentativa foi negada, ou null se foi aceita. */
    private Instant doAcquire(String key, int max) {
        Instant now = Instant.now();
        LoginTentativa t = repo.buscarParaAtualizar(key).orElseGet(() -> repo.saveAndFlush(new LoginTentativa(key, now)));
        if (t.bloqueadoEm(now)) {
            return t.getBloqueadoAte();
        }
        if (t.getJanelaInicio().plus(Duration.ofMinutes(cfg.windowMinutes())).isBefore(now)) {
            t.reiniciarJanela(now);
        }
        t.incrementar();
        if (t.getTentativas() > max) {
            t.bloquearAte(now.plus(Duration.ofMinutes(cfg.lockMinutes())));
            return t.getBloqueadoAte();
        }
        return null;
    }

    private void doHit(String key, int max) {
        Instant now = Instant.now();
        LoginTentativa t = repo.buscarParaAtualizar(key).orElseGet(() -> repo.saveAndFlush(new LoginTentativa(key, now)));
        if (t.bloqueadoEm(now)) {
            return;
        }
        if (t.getJanelaInicio().plus(Duration.ofMinutes(cfg.windowMinutes())).isBefore(now)) {
            t.reiniciarJanela(now);
        }
        t.incrementar();
        if (t.getTentativas() >= max) {
            t.bloquearAte(now.plus(Duration.ofMinutes(cfg.lockMinutes())));
        }
    }
}
