import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Dashboard } from './dashboard';

const DADOS = {
  mes: '2026-12',
  vagas: { total: 200, ocupadas: 156, livres: 44, reservadas: 0, ocupacaoPercentual: 78 },
  recebido: { valor: 177000, mesAnterior: 163000, variacaoPercentual: 8.6 },
  reconciliacao: { baixadosHoje: 12, valorBaixadoHoje: 24600, aguardandoConferencia: 2 },
  ultimosPagamentos: [{ id: 1, pagoEm: '2026-12-13T10:45:00Z', clienteNome: 'Maria Silva', valor: 150, status: 'CONFIRMADO' }],
  recebimentoDiario: [{ dia: '2026-12-13', recebido: 177000, pendente: 0 }],
  porEmpresa: [{ empresaId: 1, nome: 'Estacionamento Centro', recebido: 62500, percentual: 35 }],
};

describe('Dashboard', () => {
  it('carrega o painel do mes e mostra os indicadores', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Dashboard);
    fixture.detectChanges();

    http.expectOne((r) => r.url === '/api/v1/dashboard' && r.params.get('mes') !== null).flush(DADOS);
    http.expectOne('/api/v1/vagas').flush({ resumo: {}, vagas: [] });
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('156');
    expect(texto).toContain('78% de ocupação');
    expect(texto).toContain('12 pagamentos');
    expect(texto).toContain('2 pagamentos');
    expect(texto).toContain('Estacionamento Centro');
    http.verify();
  });

  it('mostra erro amigavel quando a API falha', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Dashboard);
    fixture.detectChanges();

    http.expectOne((r) => r.url === '/api/v1/dashboard').flush({ message: 'x' }, { status: 500, statusText: 'err' });
    http.expectOne('/api/v1/vagas').flush({}, { status: 500, statusText: 'err' });
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('x');
  });
});
