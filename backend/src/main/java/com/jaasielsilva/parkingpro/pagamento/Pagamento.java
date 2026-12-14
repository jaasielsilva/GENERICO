package com.jaasielsilva.parkingpro.pagamento;

import com.jaasielsilva.parkingpro.shared.BusinessException;
import com.jaasielsilva.parkingpro.tenant.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/** Dinheiro que entrou. Nasce CONFIRMADO (baixa feita) ou EM_CONFERENCIA (nao reconhecido automaticamente). */
@Entity
@Table(name = "pagamento")
public class Pagamento extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "empresa_id")
    private Long empresaId;

    @Column(name = "cliente_id")
    private Long clienteId;

    @Column(name = "mensalidade_id")
    private Long mensalidadeId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal valor;

    @Column(name = "pago_em", nullable = false)
    private Instant pagoEm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private OrigemPagamento origem;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatusPagamento status;

    @Column(name = "documento_informado", length = 14)
    private String documentoInformado;

    @Column(length = 200)
    private String observacao;

    @Column(name = "criado_por", nullable = false, updatable = false)
    private Long criadoPor;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    protected Pagamento() {
    }

    public Pagamento(BigDecimal valor, Instant pagoEm, OrigemPagamento origem, StatusPagamento status,
                     String documentoInformado, String observacao, Long criadoPor) {
        this.valor = valor;
        this.pagoEm = pagoEm;
        this.origem = origem;
        this.status = status;
        this.documentoInformado = documentoInformado;
        this.observacao = observacao;
        this.criadoPor = criadoPor;
    }

    @PrePersist
    void aoCriar() {
        this.criadoEm = Instant.now();
    }

    public void vincular(Long empresaId, Long clienteId, Long mensalidadeId) {
        this.empresaId = empresaId;
        this.clienteId = clienteId;
        this.mensalidadeId = mensalidadeId;
    }

    public void confirmar(String observacao) {
        exigirEmConferencia();
        this.status = StatusPagamento.CONFIRMADO;
        this.observacao = observacao;
    }

    public void rejeitar(String observacao) {
        exigirEmConferencia();
        this.status = StatusPagamento.REJEITADO;
        this.observacao = observacao;
    }

    private void exigirEmConferencia() {
        if (status != StatusPagamento.EM_CONFERENCIA) {
            throw BusinessException.conflict("Este pagamento nao esta aguardando conferencia");
        }
    }

    public Long getId() { return id; }
    public Long getEmpresaId() { return empresaId; }
    public Long getClienteId() { return clienteId; }
    public Long getMensalidadeId() { return mensalidadeId; }
    public BigDecimal getValor() { return valor; }
    public Instant getPagoEm() { return pagoEm; }
    public OrigemPagamento getOrigem() { return origem; }
    public StatusPagamento getStatus() { return status; }
    public String getDocumentoInformado() { return documentoInformado; }
    public String getObservacao() { return observacao; }
}
