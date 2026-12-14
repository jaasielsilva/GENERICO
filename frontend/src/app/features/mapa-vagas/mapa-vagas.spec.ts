import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MapaVagas } from './mapa-vagas';

// 25 vagas, fora de ordem: a primeira livre, as demais ocupadas.
const VAGAS = Array.from({ length: 25 }, (_, i) => ({
  id: i + 1,
  empresaId: 1,
  codigo: `V${String(i + 1).padStart(3, '0')}`,
  status: i === 0 ? 'LIVRE' : 'OCUPADA',
  clienteId: null,
})).reverse();

describe('MapaVagas', () => {
  function montar() {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MapaVagas);
    fixture.detectChanges();
    http.expectOne('/api/v1/empresas').flush([{ id: 1, nome: 'Centro', cnpj: null, ativa: true }]);
    http
      .expectOne((r) => r.url === '/api/v1/vagas')
      .flush({ resumo: { total: 25, livres: 1, ocupadas: 24, reservadas: 0 }, vagas: VAGAS });
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('organiza as vagas em blocos de 20, em ordem de codigo', () => {
    const { el } = montar();
    const blocos = el.querySelectorAll('.bloco');

    expect(blocos.length).toBe(2);
    expect(blocos[0].textContent).toContain('V001 a V020');
    expect(blocos[0].textContent).toContain('1 livre');
    expect(blocos[1].querySelectorAll('.vaga').length).toBe(5);
    expect(el.textContent).toContain('Ocupação 96%');
  });

  it('esmaece o que nao corresponde ao filtro, sem remover vagas', () => {
    const { fixture, el } = montar();

    const livres = Array.from(el.querySelectorAll<HTMLButtonElement>('.filtro'))[1];
    livres.click();
    fixture.detectChanges();

    expect(el.querySelectorAll('.vaga').length).toBe(25);
    expect(el.querySelectorAll('.vaga--apagada').length).toBe(24);
  });

  it('nao altera a vaga apenas com o clique: abre as opcoes', () => {
    const { fixture, http, el } = montar();

    el.querySelector<HTMLButtonElement>('.vaga')!.click();
    fixture.detectChanges();

    http.expectNone((r) => r.method === 'PATCH');
    const opcoes = document.querySelectorAll<HTMLButtonElement>('.mat-mdc-menu-item');
    expect(opcoes.length).toBe(3);

    opcoes[2].click();
    const req = http.expectOne('/api/v1/vagas/1/status');
    expect(req.request.body).toEqual({ status: 'RESERVADA' });
  });
});
