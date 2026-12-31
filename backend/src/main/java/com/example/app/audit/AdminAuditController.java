package com.example.app.audit;

import com.example.app.audit.AuditQueryService.EventoResponse;
import com.example.app.security.AuthPrincipal;
import com.example.app.shared.PageResponse;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Consulta da trilha de auditoria. Restrito a ADMIN duas vezes (SecurityConfig por URL e @PreAuthorize aqui) e ao
 * tenant do proprio administrador.
 */
@RestController
@RequestMapping("/api/v1/admin/auditoria")
@PreAuthorize("hasRole('ADMIN')")
public class AdminAuditController {

    private final AuditQueryService service;

    public AdminAuditController(AuditQueryService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<EventoResponse> listar(@AuthenticationPrincipal AuthPrincipal admin,
                                               @RequestParam(defaultValue = "0") int pagina,
                                               @RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int tamanho) {
        // O filtro por tenant vem do token do administrador, nunca de parametro da requisicao.
        return service.listar(admin.tenantId(), PageResponse.pageable(pagina, tamanho,
                Sort.by(Sort.Direction.DESC, "ocorridoEm", "id")));
    }
}
