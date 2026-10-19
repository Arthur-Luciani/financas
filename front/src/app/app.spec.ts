import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { Component } from '@angular/core';

import { App } from './app';

@Component({ template: '' })
class Blank {}

/** A casca: o menu com as Visões e os Cadastros, e a engrenagem do Sistema no rodapé (ADR-0027, item 2). */
describe('casca do app', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<App>>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: '**', component: Blank }])],
    });
    fixture = TestBed.createComponent(App);
    el = fixture.nativeElement;
  });

  afterEach(() => TestBed.inject(HttpTestingController).match(() => true));

  function links(selector: string): string[] {
    return [...el.querySelectorAll(selector)].map((a) => a.textContent!.trim());
  }

  it('o menu tem as cinco Visões e o grupo Cadastros; "Ajustes" não existe mais', async () => {
    await TestBed.inject(Router).navigateByUrl('/mes');
    fixture.detectChanges();

    expect(links('nav.nav a.nav-item')).toEqual([
      'Início',
      'Mês',
      'Transações',
      'Recorrentes',
      'Tendências',
      'Categorias',
      'Favorecidos',
      'Regras',
    ]);
    expect(links('nav.nav .nav-title')).toEqual(['Cadastros']);
    expect(el.textContent).not.toContain('Ajustes');
    expect(el.querySelector('nav.nav a[href="/conexoes"], nav.nav a[href="/sobre"]')).toBeNull();
  });

  it('a engrenagem do Sistema fica no rodapé, fora do menu, e acende em qualquer seção', async () => {
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/mes');
    fixture.detectChanges();

    const gear = el.querySelector('.foot a.system') as HTMLAnchorElement;
    expect(gear).not.toBeNull();
    expect(gear.getAttribute('href')).toBe('/sistema');
    expect(gear.getAttribute('aria-label')).toBe('Sistema');
    expect(gear.querySelector('svg')).not.toBeNull();
    expect(gear.classList).not.toContain('active');

    await router.navigateByUrl('/sistema#versao');
    fixture.detectChanges();
    expect(gear.classList).toContain('active');
  });
});
