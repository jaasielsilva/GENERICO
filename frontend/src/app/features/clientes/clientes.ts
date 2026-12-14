import { CurrencyPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatIconModule } from '@angular/material/icon';
import { formatarDocumento, mensagemDeErro } from '../../core/api/format';
import { ParkingApi } from '../../core/api/parking.api';
import { Cliente, Empresa } from '../../core/api/parking.models';
import { PageHeader } from '../../shared/page-header/page-header';

@Component({
  selector: 'app-clientes',
  imports: [ReactiveFormsModule, CurrencyPipe, MatIconModule, PageHeader],
  templateUrl: './clientes.html',
})
export class Clientes implements OnInit {
  private readonly api = inject(ParkingApi);
  private readonly fb = inject(FormBuilder);

  protected readonly lista = signal<Cliente[]>([]);
  protected readonly empresas = signal<Empresa[]>([]);
  protected readonly busca = signal('');
  protected readonly editando = signal<Cliente | 'novo' | null>(null);
  protected readonly erro = signal('');
  protected readonly formatar = formatarDocumento;

  protected readonly filtrados = computed(() => {
    const q = this.busca().trim().toLowerCase();
    const d = q.replace(/\D/g, '');
    return this.lista().filter(
      (c) =>
        !q ||
        c.nome.toLowerCase().includes(q) ||
        (d && c.documento.includes(d)) ||
        (c.placa ?? '').toLowerCase().includes(q),
    );
  });

  protected readonly form = this.fb.nonNullable.group({
    empresaId: [0, [Validators.required, Validators.min(1)]],
    nome: ['', [Validators.required, Validators.maxLength(150)]],
    documento: ['', Validators.required],
    placa: [''],
    telefone: [''],
    valorMensalidade: [0, [Validators.required, Validators.min(0.01)]],
    diaVencimento: [5, [Validators.required, Validators.min(1), Validators.max(28)]],
    ativo: [true],
  });

  ngOnInit(): void {
    this.api.empresas().subscribe((e) => this.empresas.set(e));
    this.carregar();
  }

  protected nomeEmpresa(id: number): string {
    return this.empresas().find((e) => e.id === id)?.nome ?? '—';
  }

  protected abrir(c: Cliente | 'novo'): void {
    this.erro.set('');
    this.editando.set(c);
    if (c === 'novo') {
      this.form.reset({
        empresaId: this.empresas()[0]?.id ?? 0,
        nome: '',
        documento: '',
        placa: '',
        telefone: '',
        valorMensalidade: 0,
        diaVencimento: 5,
        ativo: true,
      });
      this.form.controls.documento.enable();
    } else {
      this.form.reset({ ...c, placa: c.placa ?? '', telefone: c.telefone ?? '' });
      this.form.controls.documento.disable(); // o documento identifica o cliente nas planilhas: nao muda
    }
  }

  protected salvar(): void {
    if (this.form.invalid) return this.form.markAllAsTouched();
    const alvo = this.editando();
    const valor = this.form.getRawValue();
    const req =
      alvo && alvo !== 'novo'
        ? this.api.atualizarCliente(alvo.id, valor)
        : this.api.criarCliente(valor);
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
      .clientes()
      .subscribe({
        next: (l) => this.lista.set(l),
        error: (e) => this.erro.set(mensagemDeErro(e)),
      });
  }
}
