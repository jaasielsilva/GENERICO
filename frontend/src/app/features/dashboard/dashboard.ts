import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { mensagemDeErro, mesAtual } from '../../core/api/format';
import { ParkingApi } from '../../core/api/parking.api';
import { Dashboard as DashboardData, Vaga } from '../../core/api/parking.models';
import { PageHeader } from '../../shared/page-header/page-header';

/** Painel inicial: vagas, recebido no mes, reconciliacao de pagamentos, ultimos pagamentos e resumo por empresa. */
@Component({
  selector: 'app-dashboard',
  imports: [CurrencyPipe, DatePipe, DecimalPipe, MatIconModule, RouterLink, PageHeader],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard implements OnInit {
  private readonly api = inject(ParkingApi);

  protected readonly mes = signal(mesAtual());
  protected readonly dados = signal<DashboardData | null>(null);
  protected readonly vagas = signal<Vaga[]>([]);
  protected readonly erro = signal('');

  /** Eixo do grafico: maior valor arredondado para cima (1, 2 ou 5 x 10^n) para o topo ficar "redondo". */
  protected readonly escala = computed(() => {
    const max = Math.max(
      1,
      ...(this.dados()?.recebimentoDiario ?? []).flatMap((p) => [p.recebido, p.pendente]),
    );
    const pot = Math.pow(10, Math.floor(Math.log10(max)));
    const base = [1, 2, 5, 10].find((m) => m * pot >= max) ?? 10;
    return base * pot;
  });
  protected readonly marcas = computed(() => [1, 0.75, 0.5, 0.25, 0].map((f) => f * this.escala()));

  ngOnInit(): void {
    this.carregar();
    this.api.vagas().subscribe({ next: (m) => this.vagas.set(m.vagas), error: () => undefined });
  }

  protected mudarMes(valor: string): void {
    if (/^\d{4}-\d{2}$/.test(valor)) {
      this.mes.set(valor);
      this.carregar();
    }
  }

  protected altura(valor: number): number {
    return Math.max(valor > 0 ? 2 : 0, (valor / this.escala()) * 100);
  }

  protected corVaga(v: Vaga): string {
    return v.status === 'OCUPADA' ? 'occ' : v.status === 'RESERVADA' ? 'res' : 'free';
  }

  private carregar(): void {
    this.erro.set('');
    this.api.dashboard(this.mes()).subscribe({
      next: (d) => this.dados.set(d),
      error: (e) => this.erro.set(mensagemDeErro(e, 'Não foi possível carregar o painel.')),
    });
  }
}
