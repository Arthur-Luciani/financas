import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Title } from '@angular/platform-browser';

import { routes } from './app.routes';

/**
 * Nenhum destino se perde (ADR-0027, itens 2 e 3): as telas que saíram do menu levam à seção delas no
 * Sistema, e a Conta, ao Início. A bandeja do Cofre instalado abre `/celular`.
 */
describe('rotas', () => {
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter(routes)] });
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
    ['/', '/inicio'],
    ['/conta', '/inicio'],
    ['/conta/5', '/inicio/5'],
    ['/nao-existe', '/inicio'],
  ])('%s leva a %s', async (from, to) => {
    await harness.navigateByUrl(from);

    expect(TestBed.inject(Router).url).toBe(to);
    expect(TestBed.inject(Title).getTitle()).toBe('Início');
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

  it('/sistema abre a página Sistema', async () => {
    await harness.navigateByUrl('/sistema');

    expect(TestBed.inject(Router).url).toBe('/sistema');
    expect(TestBed.inject(Title).getTitle()).toBe('Sistema');
  });
});
