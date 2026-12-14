import { Component, inject, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { LayoutService } from '../../layout/layout.service';

/** Cabecalho de pagina: botao do menu, titulo/subtitulo e acoes (projetadas) a direita. */
@Component({
  selector: 'app-page-header',
  imports: [MatIconModule],
  template: `
    <header class="page-header">
      <button
        type="button"
        class="page-header__menu"
        aria-label="Abrir ou fechar o menu"
        (click)="layout.alternar()"
      >
        <mat-icon>menu</mat-icon>
      </button>
      <div class="page-header__text">
        <h1 class="page-header__title">{{ title() }}</h1>
        @if (subtitle()) {
          <p class="page-header__subtitle">{{ subtitle() }}</p>
        }
      </div>
      <div class="page-header__actions"><ng-content /></div>
    </header>
  `,
})
export class PageHeader {
  protected readonly layout = inject(LayoutService);
  readonly title = input.required<string>();
  readonly subtitle = input<string>('');
}
