import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Title } from '@angular/platform-browser';

import { routes } from './app.routes';
import { fakeViewport } from './shared/viewport.testing';

/**
 * Nenhum destino se perde (ADR-0027, itens 2 e 3): as telas que saíram do menu levam à seção delas no
 * Sistema, e a Conta e o Início, às Contas (#646). A bandeja do Cofre instalado abre `/celular`.
 */
describe('rotas', () => {
  let harness: RouterTestingHarness;
  let viewport: ReturnType<typeof fakeViewport>;

  beforeEach(async () => {
    viewport = fakeViewport();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter(routes), viewport.provider],
    });
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => TestBed.inject(HttpTestingController).match(() => true));

  it.each([
    ['/conexoes', '/sistema#conexao'],
    ['/celular', '/sistema#celular'],
    ['/sobre', '/sistema#versao'],
    ['/atividade', '/sistema#historico'],
  ])('%s leva a %s', async (from, to) => {
    await harness.navigateByUrl(from);

    expect(TestBed.inject(Router).url).toBe(to);
    expect(harness.routeNativeElement!.querySelector('app-system-page, .system')).not.toBeNull();
  });

  it.each([
    ['/', '/contas'],
    ['/conta', '/contas'],
    ['/conta/5', '/contas/5'],
    ['/inicio', '/contas'],
    ['/inicio/5', '/contas/5'],
    ['/nao-existe', '/contas'],
  ])('%s leva a %s', async (from, to) => {
    await harness.navigateByUrl(from);

    expect(TestBed.inject(Router).url).toBe(to);
    expect(TestBed.inject(Title).getTitle()).toBe('Contas');
  });

  it.each([
    ['/favorecidos', '/aprendido', 'O que o Cofre aprendeu'],
    ['/regras?favorecido=5', '/aprendido?favorecido=5', 'O que o Cofre aprendeu'],
    ['/regras', '/aprendido/regras', 'Todas as regras'],
  ])('%s leva a %s (Favorecidos e Regras viraram uma tela, ADR-0027, item 4)', async (from, to, title) => {
    await harness.navigateByUrl(from);

    expect(TestBed.inject(Router).url).toBe(to);
    expect(TestBed.inject(Title).getTitle()).toBe(title);
  });

  it.each(['/mes', '/transacoes', '/recorrentes', '/tendencias'])(
    'trocar de mês em %s reaproveita a tela, sem recriar nem voltar ao esqueleto (#144)',
    async (base) => {
      const first = await harness.navigateByUrl(base);
      const second = await harness.navigateByUrl(base + '/2026-08');
      const third = await harness.navigateByUrl(base + '/2026-09');

      expect(TestBed.inject(Router).url).toBe(base + '/2026-09');
      expect(second).toBe(first);
      expect(third).toBe(first);
    },
  );

  it('/mes/2026-08/outra-coisa não é o Mês', async () => {
    await harness.navigateByUrl('/mes/2026-08/outra-coisa');

    expect(TestBed.inject(Router).url).toBe('/contas');
  });

  it('/sistema abre a página Sistema', async () => {
    await harness.navigateByUrl('/sistema');

    expect(TestBed.inject(Router).url).toBe('/sistema');
    expect(TestBed.inject(Title).getTitle()).toBe('Sistema');
  });

  it('no celular, a página inicial é o Mês (#627); o resto não muda', async () => {
    viewport.phone.set(true);
    await harness.navigateByUrl('/');

    expect(TestBed.inject(Router).url).toBe('/mes');
    expect(TestBed.inject(Title).getTitle()).toBe('Mês');

    await harness.navigateByUrl('/conta');
    expect(TestBed.inject(Router).url).toBe('/contas');
  });

  it('/explorar abre o Explorar, também no computador', async () => {
    await harness.navigateByUrl('/explorar');

    expect(TestBed.inject(Router).url).toBe('/explorar');
    expect(TestBed.inject(Title).getTitle()).toBe('Explorar');
  });
});
