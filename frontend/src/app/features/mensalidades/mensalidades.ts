import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { AuthService } from '../../core/auth/auth.service';
import { formatarDocumento, mensagemDeErro, mesAtual } from '../../core/api/format';
import { ParkingApi } from '../../core/api/parking.api';
import { Mensalidade, StatusMensalidade } from '../../core/api/parking.models';
import { PageHeader } from '../../shared/page-header/page-header';

@Component({
  selector: 'app-mensalidades',
  imports: [CurrencyPipe, DatePipe, MatIconModule, PageHeader],
  templateUrl: './mensalidades.html',
})
export class Mensalidades implements OnInit {
  private readonly api = inject(ParkingApi);
  private readonly auth = inject(AuthService);

  protected readonly isAdmin = computed(() => this.auth.user()?.papel === 'ADMIN');
  protected readonly mes = signal(mesAtual());
  protected readonly lista = signal<Mensalidade[]>([]);
  protected readonly filtro = signal<StatusMensalidade | 'TODAS' | 'VENCIDAS'>('TODAS');
  protected readonly erro = signal('');
  protected readonly info = signal('');
  protected readonly formatar = formatarDocumento;

  protected readonly visiveis = computed(() =>
    this.lista().filter((m) => {
      const f = this.filtro();
      return f === 'TODAS' || (f === 'VENCIDAS' ? m.vencida : m.status === f);
    }),
  );
  protected readonly totais = computed(() => {
    const soma = (s: StatusMensalidade) =>
      this.lista()
        .filter((m) => m.status === s)
        .reduce((a, m) => a + m.valor, 0);
    return { paga: soma('PAGA'), aberta: soma('ABERTA') };
  });

  ngOnInit(): void {
    this.carregar();
  }

  protected mudarMes(v: string): void {
    if (/^\d{4}-\d{2}$/.test(v)) {
      this.mes.set(v);
      this.carregar();
    }
  }

  protected gerar(): void {
    this.api.gerarMensalidades(this.mes()).subscribe({
      next: (r) => {
        this.info.set(`${r.geradas} mensalidade(s) gerada(s); ${r.jaExistentes} já existiam.`);
        this.carregar();
      },
      error: (e) => this.erro.set(mensagemDeErro(e)),
    });
  }

  protected baixar(m: Mensalidade): void {
    if (!confirm(`Dar baixa na mensalidade de ${m.clienteNome}?`)) return;
    this.api.baixaManual(m.id).subscribe({
      next: () => this.carregar(),
      error: (e) => this.erro.set(mensagemDeErro(e)),
    });
  }

  protected rotulo(m: Mensalidade): string {
    return m.status === 'PAGA'
      ? 'Paga'
      : m.status === 'CANCELADA'
        ? 'Cancelada'
        : m.vencida
          ? 'Vencida'
          : 'Em aberto';
  }

  protected classe(m: Mensalidade): string {
    return m.status === 'PAGA'
      ? 'pp-badge--ok'
      : m.status === 'CANCELADA'
        ? 'pp-badge--muted'
        : m.vencida
          ? 'pp-badge--bad'
          : 'pp-badge--warn';
  }

  private carregar(): void {
    this.erro.set('');
    this.api.mensalidades(this.mes()).subscribe({
      next: (l) => this.lista.set(l),
      error: (e) => this.erro.set(mensagemDeErro(e)),
    });
  }
}
