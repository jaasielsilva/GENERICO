import { Injectable, signal } from '@angular/core';

/** Estado do menu lateral (aberto/fechado), compartilhado entre o Shell e o botao do cabecalho de pagina. */
@Injectable({ providedIn: 'root' })
export class LayoutService {
  /** Em telas largas o menu comeca aberto; em telas estreitas, fechado. */
  readonly menuAberto = signal(
    typeof matchMedia === 'function' ? matchMedia('(min-width: 900px)').matches : true,
  );

  alternar(): void {
    this.menuAberto.update((v) => !v);
  }

  fechar(): void {
    this.menuAberto.set(false);
  }
}
