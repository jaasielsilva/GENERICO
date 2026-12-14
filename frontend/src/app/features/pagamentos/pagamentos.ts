import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { formatarDocumento, mensagemDeErro, mesAtual } from '../../core/api/format';
import { ParkingApi } from '../../core/api/parking.api';
import { Conciliacao, Mensalidade, Pagamento } from '../../core/api/parking.models';
import { PageHeader } from '../../shared/page-header/page-header';

const MAX_BYTES = 900_000;

/** Reconciliacao: importa a planilha (CSV), da baixa no que reconhece e deixa o resto para conferencia. */
@Component({
  selector: 'app-pagamentos',
  imports: [CurrencyPipe, DatePipe, MatIconModule, PageHeader],
  templateUrl: './pagamentos.html',
})
export class Pagamentos implements OnInit {
  private readonly api = inject(ParkingApi);

  protected readonly todos = signal<Pagamento[]>([]);
  protected readonly pendentes = signal<Pagamento[]>([]);
  protected readonly abertas = signal<Mensalidade[]>([]);
  protected readonly resultado = signal<Conciliacao | null>(null);
  protected readonly erro = signal('');
  protected readonly enviando = signal(false);
  protected readonly formatar = formatarDocumento;

  ngOnInit(): void {
    this.carregar();
  }

  protected async importar(input: HTMLInputElement): Promise<void> {
    const arquivo = input.files?.[0];
    input.value = '';
    if (!arquivo) return;
    this.erro.set('');
    this.resultado.set(null);
    if (arquivo.size > MAX_BYTES) {
      this.erro.set('Arquivo muito grande (limite de cerca de 900 KB / 5.000 linhas).');
      return;
    }
    this.enviando.set(true);
    const texto = await arquivo.text();
    this.api.conciliar(texto).subscribe({
      next: (r) => {
        this.resultado.set(r);
        this.enviando.set(false);
        this.carregar();
      },
      error: (e) => {
        this.erro.set(mensagemDeErro(e));
        this.enviando.set(false);
      },
    });
  }

  /** Mensalidades em aberto do cliente do pagamento (so as dele), para o operador escolher qual foi quitada. */
  protected opcoes(p: Pagamento): Mensalidade[] {
    return this.abertas().filter((m) => m.clienteId === p.clienteId);
  }

  protected confirmar(p: Pagamento, select: HTMLSelectElement): void {
    const id = Number(select.value);
    if (!id) return;
    this.api
      .confirmarPagamento(p.id, id)
      .subscribe({ next: () => this.carregar(), error: (e) => this.erro.set(mensagemDeErro(e)) });
  }

  protected rejeitar(p: Pagamento): void {
    const motivo = prompt('Motivo da rejeição (opcional):');
    if (motivo === null) return;
    this.api
      .rejeitarPagamento(p.id, motivo)
      .subscribe({ next: () => this.carregar(), error: (e) => this.erro.set(mensagemDeErro(e)) });
  }

  protected rotulo(p: Pagamento): string {
    return p.status === 'CONFIRMADO'
      ? 'Pago'
      : p.status === 'EM_CONFERENCIA'
        ? 'Em conferência'
        : 'Rejeitado';
  }

  protected classe(p: Pagamento): string {
    return p.status === 'CONFIRMADO'
      ? 'pp-badge--ok'
      : p.status === 'EM_CONFERENCIA'
        ? 'pp-badge--warn'
        : 'pp-badge--muted';
  }

  private carregar(): void {
    this.api
      .pagamentos()
      .subscribe({
        next: (l) => this.todos.set(l),
        error: (e) => this.erro.set(mensagemDeErro(e)),
      });
    this.api.pagamentos('EM_CONFERENCIA').subscribe((l) => {
      this.pendentes.set(l);
      if (l.length) {
        // As mensalidades em aberto de todos os meses recentes: o mes corrente basta para o caso comum.
        this.api
          .mensalidades(mesAtual())
          .subscribe((m) => this.abertas.set(m.filter((x) => x.status === 'ABERTA')));
      }
    });
  }
}
