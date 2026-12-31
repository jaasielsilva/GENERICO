package com.example.app.audit;

import com.example.app.shared.RequestInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Grava eventos de seguranca.
 *
 * <p>Com transacao aberta, o evento entra NELA (nunca abre uma segunda conexao: uma rajada de requisicoes nao
 * esgota o pool, pentest PT-A01) e fica gravado junto com a operacao. Sem transacao, abre uma curta so para ele.
 * Uma falha (senha errada, codigo invalido) quase sempre termina em excecao, entao audite a falha FORA de
 * transacao, ou numa transacao que confirma mesmo com erro ({@code noRollbackFor}), senao o registro some
 * junto com o rollback.
 *
 * <p>Sem transacao, um erro ao gravar NAO derruba a operacao (fica no log). Dentro de uma, o evento e confirmado
 * junto com ela: se a auditoria nao grava, a operacao tambem nao.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final EventoAuditoriaRepository repo;
    private final RequestInfo request;
    private final TransactionTemplate tx;

    public AuditService(EventoAuditoriaRepository repo, RequestInfo request, PlatformTransactionManager tm) {
        this.repo = repo;
        this.request = request;
        this.tx = new TransactionTemplate(tm);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
    }

    public void sucesso(TipoEvento tipo, Long usuarioId, Long tenantId, String detalhe) {
        record(tipo, Resultado.SUCESSO, usuarioId, tenantId, null, detalhe);
    }

    public void falha(TipoEvento tipo, Long usuarioId, Long tenantId, String emailInformado, String detalhe) {
        record(tipo, Resultado.FALHA, usuarioId, tenantId, emailInformado, detalhe);
    }

    private void record(TipoEvento tipo, Resultado resultado, Long usuarioId, Long tenantId,
                        String emailInformado, String detalhe) {
        try {
            var evento = new EventoAuditoria(tipo, resultado, usuarioId, tenantId, emailInformado,
                    request.ip(), request.correlationId(), detalhe);
            tx.executeWithoutResult(s -> repo.save(evento));
        } catch (RuntimeException ex) {
            log.error("Falha ao gravar evento de auditoria {} ({})", tipo, resultado, ex);
        }
    }
}
