package com.jaasielsilva.parkingpro.pagamento;

import com.jaasielsilva.parkingpro.cliente.Cliente;
import com.jaasielsilva.parkingpro.cliente.ClienteRepository;
import com.jaasielsilva.parkingpro.security.AuthPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/pagamentos")
public class PagamentoController {

    public record PagamentoResponse(Long id, Long clienteId, String clienteNome, Long mensalidadeId, BigDecimal valor,
                                    Instant pagoEm, OrigemPagamento origem, StatusPagamento status,
                                    String documentoInformado, String observacao) {
    }

    public record BaixaRequest(@NotNull Long mensalidadeId, LocalDate data) {
    }

    public record ConfirmarRequest(@NotNull Long mensalidadeId) {
    }

    public record RejeitarRequest(@Size(max = 200) String motivo) {
    }

    /** O CSV vai no corpo JSON (o frontend le o arquivo); limite de ~1 MB. */
    public record ConciliacaoRequest(@NotBlank @Size(max = 1_000_000) String csv) {
    }

    private final PagamentoRepository pagamentos;
    private final ClienteRepository clientes;
    private final PagamentoService service;

    public PagamentoController(PagamentoRepository pagamentos, ClienteRepository clientes, PagamentoService service) {
        this.pagamentos = pagamentos;
        this.clientes = clientes;
        this.service = service;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<PagamentoResponse> listar(@RequestParam(required = false) StatusPagamento status) {
        List<Pagamento> lista = status == null ? pagamentos.findTop200ByOrderByPagoEmDescIdDesc()
                : pagamentos.findTop200ByStatusOrderByPagoEmDescIdDesc(status);
        return responder(lista);
    }

    @PostMapping("/baixa")
    @ResponseStatus(HttpStatus.CREATED)
    public PagamentoResponse baixa(@AuthenticationPrincipal AuthPrincipal user, @Valid @RequestBody BaixaRequest req) {
        return um(service.baixaManual(req.mensalidadeId(), req.data(), user));
    }

    @PostMapping("/conciliacao")
    public PagamentoService.Conciliacao conciliar(@AuthenticationPrincipal AuthPrincipal user,
                                                  @Valid @RequestBody ConciliacaoRequest req) {
        return service.conciliar(req.csv(), user);
    }

    @PostMapping("/{id}/confirmar")
    public PagamentoResponse confirmar(@PathVariable Long id, @AuthenticationPrincipal AuthPrincipal user,
                                       @Valid @RequestBody ConfirmarRequest req) {
        return um(service.confirmar(id, req.mensalidadeId(), user));
    }

    @PostMapping("/{id}/rejeitar")
    public PagamentoResponse rejeitar(@PathVariable Long id, @AuthenticationPrincipal AuthPrincipal user,
                                      @Valid @RequestBody RejeitarRequest req) {
        return um(service.rejeitar(id, req.motivo(), user));
    }

    private PagamentoResponse um(Pagamento p) {
        return responder(List.of(p)).get(0);
    }

    private List<PagamentoResponse> responder(List<Pagamento> lista) {
        Map<Long, Cliente> porId = clientes.findAll().stream().collect(Collectors.toMap(Cliente::getId, Function.identity()));
        return lista.stream().map(p -> {
            Cliente c = p.getClienteId() == null ? null : porId.get(p.getClienteId());
            return new PagamentoResponse(p.getId(), p.getClienteId(), c == null ? null : c.getNome(),
                    p.getMensalidadeId(), p.getValor(), p.getPagoEm(), p.getOrigem(), p.getStatus(),
                    p.getDocumentoInformado(), p.getObservacao());
        }).toList();
    }
}
