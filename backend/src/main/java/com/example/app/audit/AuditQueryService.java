package com.example.app.audit;

import com.example.app.shared.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consulta da trilha de auditoria, sempre filtrada pelo tenant de quem pergunta (vindo do token). */
@Service
public class AuditQueryService {

    private final EventoAuditoriaRepository repo;

    public AuditQueryService(EventoAuditoriaRepository repo) {
        this.repo = repo;
    }

    @Transactional(readOnly = true)
    public PageResponse<EventoResponse> listar(Long tenantId, Pageable pageable) {
        return PageResponse.of(repo.findByTenantId(tenantId, pageable), EventoResponse::of);
    }

    public record EventoResponse(Long id, java.time.Instant ocorridoEm, TipoEvento tipo, Resultado resultado,
                                 Long usuarioId, String emailInformado, String ip, String correlationId,
                                 String detalhe) {
        static EventoResponse of(EventoAuditoria e) {
            return new EventoResponse(e.getId(), e.getOcorridoEm(), e.getTipo(), e.getResultado(), e.getUsuarioId(),
                    e.getEmailInformado(), e.getIp(), e.getCorrelationId(), e.getDetalhe());
        }
    }
}
