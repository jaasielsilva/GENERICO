import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, OnInit, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterOutlet } from '@angular/router';
import { map } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { LayoutService } from '../layout.service';
import { Sidebar } from '../sidebar/sidebar';

/** Area logada: menu lateral escuro + conteudo. Em telas estreitas o menu abre sobre o conteudo. */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, Sidebar],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell implements OnInit {
  private readonly auth = inject(AuthService);
  protected readonly layout = inject(LayoutService);

  protected readonly isMobile = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 899.98px)')
      .pipe(map((r) => r.matches)),
    { initialValue: false },
  );

  ngOnInit(): void {
    // Apos recarregar a pagina o token existe, mas o usuario precisa ser buscado de novo.
    if (!this.auth.user()) this.auth.loadUser().subscribe({ error: () => undefined });
  }
}
