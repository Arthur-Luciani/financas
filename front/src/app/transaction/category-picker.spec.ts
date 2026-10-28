import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { AccountStore } from '../account/account-store';
import { ACCOUNTS } from '../api/testing';
import { CategoryPicker } from './category-picker';

/** Setas ← e → no seletor: abrem e fecham as mães sem sair da busca (#344). */
describe('category-picker: ← e →', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<CategoryPicker>>;

  async function render(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function search(): HTMLInputElement {
    return el.querySelector<HTMLInputElement>('.search input')!;
  }

  /** a tecla na busca; devolve se o componente a tomou (preventDefault) */
  async function press(key: string): Promise<boolean> {
    const ev = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true });
    search().dispatchEvent(ev);
    await render();
    return ev.defaultPrevented;
  }

  function labels(): string[] {
    return [...el.querySelectorAll('.row')].map((r) => r.querySelector('.label')!.textContent!.trim());
  }

  function activeLabel(): string {
    return el.querySelector('.row.active .label')!.textContent!.trim();
  }

  /** marca a linha pelo nome, descendo com ↓ */
  async function goTo(label: string): Promise<void> {
    for (let i = 0; i < 30 && activeLabel() !== label; i++) await press('ArrowDown');
    expect(activeLabel()).toBe(label);
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(CategoryPicker);
    el = fixture.nativeElement;
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(AccountStore).ensureLoaded();
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      for (const req of http.match((r) => r.url === '/api/accounts')) req.flush(ACCOUNTS);
      await fixture.whenStable();
    }
    fixture.componentInstance.open();
    await render();
  });

  it('→ numa mãe fechada abre as subcategorias, mantendo a mãe marcada', async () => {
    await goTo('Lazer');
    expect(labels()).not.toContain('Futebol');
    expect(await press('ArrowRight')).toBe(true);
    expect(labels()).toContain('Futebol');
    expect(activeLabel()).toBe('Lazer');
  });

  it('→ numa mãe aberta marca a primeira subcategoria', async () => {
    await goTo('Lazer');
    await press('ArrowRight');
    expect(await press('ArrowRight')).toBe(true);
    expect(activeLabel()).toBe('Geral');
  });

  it('← numa subcategoria volta a marcar a mãe e a fecha', async () => {
    await goTo('Lazer');
    await press('ArrowRight');
    await goTo('Futebol');
    expect(await press('ArrowLeft')).toBe(true);
    expect(activeLabel()).toBe('Lazer');
    expect(labels()).not.toContain('Futebol');
  });

  it('← numa mãe aberta a fecha; numa fechada não faz nada', async () => {
    await goTo('Lazer');
    await press('ArrowRight');
    expect(await press('ArrowLeft')).toBe(true);
    expect(labels()).not.toContain('Futebol');
    expect(activeLabel()).toBe('Lazer');
    expect(await press('ArrowLeft')).toBe(false);
  });

  it('→ e ← numa categoria sem filhas seguem o campo', async () => {
    await goTo('Mercado');
    expect(await press('ArrowRight')).toBe(false);
    expect(await press('ArrowLeft')).toBe(false);
  });

  it('com texto na busca, → e ← não são tomadas', async () => {
    search().value = 'laz';
    search().dispatchEvent(new Event('input'));
    await render();
    expect(await press('ArrowRight')).toBe(false);
    expect(await press('ArrowLeft')).toBe(false);
  });
});
