import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatIconModule } from '@angular/material/icon';
import { AuthService } from '../../core/auth/auth.service';
import { formatarDocumento, mensagemDeErro } from '../../core/api/format';
import { ParkingApi } from '../../core/api/parking.api';
import { Empresa } from '../../core/api/parking.models';
import { PageHeader } from '../../shared/page-header/page-header';

@Component({
  selector: 'app-empresas',
  imports: [ReactiveFormsModule, MatIconModule, PageHeader],
  templateUrl: './empresas.html',
})
export class Empresas implements OnInit {
  private readonly api = inject(ParkingApi);
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  protected readonly isAdmin = computed(() => this.auth.user()?.papel === 'ADMIN');

  protected readonly lista = signal<Empresa[]>([]);
  protected readonly editando = signal<Empresa | 'nova' | null>(null);
  protected readonly erro = signal('');
  protected readonly formatar = formatarDocumento;

  protected readonly form = this.fb.nonNullable.group({
    nome: ['', [Validators.required, Validators.maxLength(150)]],
    cnpj: [''],
    ativa: [true],
  });

  ngOnInit(): void {
    this.carregar();
  }

  protected abrir(e: Empresa | 'nova'): void {
    this.erro.set('');
    this.editando.set(e);
    this.form.reset(
      e === 'nova'
        ? { nome: '', cnpj: '', ativa: true }
        : { nome: e.nome, cnpj: e.cnpj ?? '', ativa: e.ativa },
    );
  }

  protected salvar(): void {
    if (this.form.invalid) return this.form.markAllAsTouched();
    const alvo = this.editando();
    const valor = this.form.getRawValue();
    const req =
      alvo && alvo !== 'nova'
        ? this.api.atualizarEmpresa(alvo.id, valor)
        : this.api.criarEmpresa(valor);
    req.subscribe({
      next: () => {
        this.editando.set(null);
        this.carregar();
      },
      error: (e) => this.erro.set(mensagemDeErro(e)),
    });
  }

  private carregar(): void {
    this.api
      .empresas()
      .subscribe({
        next: (l) => this.lista.set(l),
        error: (e) => this.erro.set(mensagemDeErro(e)),
      });
  }
}
