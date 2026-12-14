import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { AuthService } from '../../core/auth/auth.service';
import { mensagemDeErro } from '../../core/api/format';
import { ParkingApi } from '../../core/api/parking.api';
import { Empresa, ResumoVagas, StatusVaga, Vaga } from '../../core/api/parking.models';
import { PageHeader } from '../../shared/page-header/page-header';

const PROXIMO: Record<StatusVaga, StatusVaga> = {
  LIVRE: 'OCUPADA',
  OCUPADA: 'RESERVADA',
  RESERVADA: 'LIVRE',
};

/** Mapa de vagas por empresa. Clique na vaga para alternar Livre -> Ocupada -> Reservada. */
@Component({
  selector: 'app-mapa-vagas',
  imports: [MatIconModule, PageHeader],
  templateUrl: './mapa-vagas.html',
  styleUrl: './mapa-vagas.scss',
})
export class MapaVagas implements OnInit {
  private readonly api = inject(ParkingApi);
  private readonly auth = inject(AuthService);

  protected readonly isAdmin = computed(() => this.auth.user()?.papel === 'ADMIN');
  protected readonly empresas = signal<Empresa[]>([]);
  protected readonly empresaId = signal<number | undefined>(undefined);
  protected readonly vagas = signal<Vaga[]>([]);
  protected readonly resumo = signal<ResumoVagas>({
    total: 0,
    livres: 0,
    ocupadas: 0,
    reservadas: 0,
  });
  protected readonly quantidade = signal(10);
  protected readonly erro = signal('');

  ngOnInit(): void {
    this.api.empresas().subscribe((e) => {
      this.empresas.set(e);
      this.empresaId.set(e[0]?.id);
      this.carregar();
    });
  }

  protected escolher(valor: string): void {
    this.empresaId.set(valor ? Number(valor) : undefined);
    this.carregar();
  }

  protected alternar(v: Vaga): void {
    this.api.alterarVaga(v.id, PROXIMO[v.status]).subscribe({
      next: () => this.carregar(),
      error: (e) => this.erro.set(mensagemDeErro(e)),
    });
  }

  protected gerar(): void {
    const id = this.empresaId();
    if (!id) return;
    this.api.gerarVagas(id, this.quantidade()).subscribe({
      next: () => this.carregar(),
      error: (e) => this.erro.set(mensagemDeErro(e)),
    });
  }

  private carregar(): void {
    this.erro.set('');
    this.api.vagas(this.empresaId()).subscribe({
      next: (m) => {
        this.vagas.set(m.vagas);
        this.resumo.set(m.resumo);
      },
      error: (e) => this.erro.set(mensagemDeErro(e)),
    });
  }
}
