import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { PayeeOption } from '../../api/types';
import { flushPayeeRequests } from '../payee-options.testing';
import { PayeePicker } from './payee-picker';

const OPTIONS: PayeeOption[] = [
  { id: 1, name: 'Zé da Feira', count: 1, alias: null },
  { id: 2, name: 'Aurora', count: 9, alias: 'AURORA LTDA' },
  { id: 3, name: 'Mercado', count: 30, alias: null },
  { id: 4, name: 'Padaria', count: 4, alias: null },
  { id: 5, name: 'Ótica', count: 4, alias: null },
  { id: 6, name: 'Banca', count: 2, alias: null },
  { id: 7, name: 'Sem uso', count: 0, alias: null },
  ...[1, 2, 3, 4, 5].map((n) => ({ id: 10 + n, name: `Extra ${n}`, count: 1, alias: null })),
];

describe('app-payee-picker', () => {
  let fixture: ReturnType<typeof TestBed.createComponent<PayeePicker>>;
  let el: HTMLElement;
  let picked: number[];
  let server: PayeeOption[];

  /** desenha e responde o que o seletor pediu ao servidor, como ele responderia */
  async function render(): Promise<void> {
    const http = TestBed.inject(HttpTestingController);
    for (let i = 0; i < 2; i++) {
      fixture.detectChanges();
      await new Promise((r) => setTimeout(r));
      flushPayeeRequests(http, server);
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  async function create(value: number | null = null, touch = false, options = OPTIONS): Promise<void> {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    server = options;
    fixture = TestBed.createComponent(PayeePicker);
    fixture.componentRef.setInput('value', value);
    fixture.componentRef.setInput('touch', touch);
    picked = [];
    fixture.componentInstance.valueChange.subscribe((id) => picked.push(id));
    el = fixture.nativeElement as HTMLElement;
    await render();
  }

  const field = (): HTMLButtonElement => el.querySelector<HTMLButtonElement>('.field')!;
  const search = (): HTMLInputElement => el.querySelector<HTMLInputElement>('.search input')!;
  const labels = (): string[] => [...el.querySelectorAll('.options .row .label')].map((n) => n.textContent!.trim());
  const headings = (): string[] => [...el.querySelectorAll('.options .heading')].map((n) => n.textContent!.trim());

  async function open(): Promise<void> {
    field().click();
    await render();
    await new Promise((r) => setTimeout(r));
  }

  async function press(key: string): Promise<KeyboardEvent> {
    const ev = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true });
    search().dispatchEvent(ev);
    await render();
    return ev;
  }

  /** digita sem esperar a resposta da busca */
  async function typeOnly(text: string): Promise<void> {
    search().value = text;
    search().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  /** digita e espera a busca: a pausa do digitar e a resposta do servidor */
  async function type(text: string): Promise<void> {
    await typeOnly(text);
    await new Promise((r) => setTimeout(r, 150));
    await render();
  }

  const notes = (): string[] => [...el.querySelectorAll('.options .none')].map((n) => n.textContent!.trim());

  it('fechado mostra "escolha…" ou o nome escolhido', async () => {
    await create();
    expect(field().textContent).toContain('escolha…');
    expect(field().getAttribute('aria-haspopup')).toBe('listbox');
    expect(field().getAttribute('aria-expanded')).toBe('false');
    await create(3);
    expect(field().querySelector('b')!.textContent).toBe('Mercado');
  });

  it('aberto, tem a busca com o foco, os dez mais usados e a dica de buscar entre todos', async () => {
    await create();
    await open();
    expect(field().getAttribute('aria-expanded')).toBe('true');
    expect(document.activeElement).toBe(search());
    expect(headings()).toEqual(['Mais usados']);
    expect(labels()).toEqual(['Mercado', 'Aurora', 'Ótica', 'Padaria', 'Banca', 'Extra 1', 'Extra 2', 'Extra 3', 'Extra 4', 'Extra 5']);
    expect(notes()).toEqual(['Digite para buscar entre os 12 favorecidos cadastrados']);
    expect(el.querySelector('.options .row .row-hint')!.textContent).toBe('30 transações');
  });

  it('usa o singular com uma transação', async () => {
    await create();
    await open();
    const extra = [...el.querySelectorAll('.options .row')].find((r) => r.textContent!.includes('Extra 1'))!;
    expect(extra.querySelector('.row-hint')!.textContent).toBe('1 transação');
  });

  it('busca no servidor pelo nome e pelo apelido, sem acento e sem caixa, os mais usados primeiro', async () => {
    await create();
    await open();
    await type('otica');
    expect(labels()).toEqual(['Ótica']);
    expect(headings()).toEqual([]);
    await type('ltda');
    expect(labels()).toEqual(['Aurora']);
    expect(el.querySelector('.options .row .row-hint')!.textContent).toBe('AURORA LTDA');
    await type('a');
    expect(labels()[0]).toBe('Mercado');
    await type('feira');
    expect(labels()).toEqual(['Zé da Feira']);
    await type('xyz');
    expect(el.querySelector('.none')!.textContent).toContain('Nenhum favorecido.');
  });

  it('enquanto a busca não volta, mostra "Buscando…" e o ↵ não escolhe um achado velho', async () => {
    await create();
    await open();
    await typeOnly('banca');
    expect(notes()).toEqual(['Buscando…']);
    expect(labels()).toEqual([]);
    await press('Enter');
    expect(picked).toEqual([]);
    await new Promise((r) => setTimeout(r, 150));
    await render();
    expect(labels()).toEqual(['Banca']);
    await press('Enter');
    expect(picked).toEqual([6]);
  });

  it('marca o escolhido', async () => {
    await create(2);
    await open();
    const marked = [...el.querySelectorAll('.options .row[aria-selected="true"]')];
    expect(marked.length).toBe(1);
    expect(marked[0].querySelector('.mark')!.textContent).toBe('✓');
  });

  it('o escolhido fora dos mais usados fica à vista, em cima', async () => {
    await create(7);
    await open();
    expect(headings()).toEqual(['Escolhido', 'Mais usados']);
    expect(labels()[0]).toBe('Sem uso');
    const marked = [...el.querySelectorAll('.options .row[aria-selected="true"]')];
    expect(marked.map((r) => r.querySelector('.label')!.textContent!.trim())).toEqual(['Sem uso']);
  });

  it('o escolhido entre os mais usados não se repete em cima', async () => {
    await create(3);
    await open();
    expect(headings()).toEqual(['Mais usados']);
    expect(labels().filter((l) => l === 'Mercado')).toHaveLength(1);
  });

  it('a busca que falha diz que falhou, em vez de "Nenhum favorecido."', async () => {
    await create();
    await open();
    await typeOnly('banca');
    await new Promise((r) => setTimeout(r, 150));
    const http = TestBed.inject(HttpTestingController);
    for (const req of http.match((r) => r.url === '/api/payees/options' && r.params.has('q'))) {
      req.flush('falhou', { status: 500, statusText: 'Erro' });
    }
    await render();
    expect(notes()).toEqual(['Não deu para buscar os favorecidos. Tente de novo.']);
    expect(labels()).toEqual([]);
  });

  it('os mais usados que falham dizem que falharam e convidam a buscar', async () => {
    await create();
    field().click();
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    for (const req of http.match((r) => r.url === '/api/payees/options' && !r.params.has('q') && !r.params.has('ids'))) {
      req.flush('falhou', { status: 500, statusText: 'Erro' });
    }
    await render();
    expect(notes()).toEqual(['Não deu para carregar os favorecidos. Digite para buscar.']);
  });

  it('reaberta, o mesmo texto busca de novo, sem mostrar o achado da vez anterior', async () => {
    await create();
    await open();
    await type('banca');
    expect(labels()).toEqual(['Banca']);
    await press('Escape');
    await press('Escape');
    expect(el.querySelector('.pop')).toBeNull();
    await open();
    server = OPTIONS.map((o) => (o.id === 6 ? { ...o, name: 'Banca do Zé' } : o));
    await typeOnly('banca');
    expect(notes()).toEqual(['Buscando…']);
    await new Promise((r) => setTimeout(r, 150));
    await render();
    expect(labels()).toEqual(['Banca do Zé']);
  });

  it('↑/↓ andam, ↵ escolhe e fecha', async () => {
    await create();
    await open();
    await press('ArrowDown');
    await press('ArrowDown');
    await press('ArrowUp');
    const ev = await press('Enter');
    expect(ev.defaultPrevented).toBe(true);
    expect(picked).toEqual([2]);
    expect(el.querySelector('.pop')).toBeNull();
  });

  it('Esc com texto na busca só a limpa; o segundo Esc fecha (como no seletor de categoria)', async () => {
    await create();
    await open();
    await type('aur');
    expect((await press('Escape')).defaultPrevented).toBe(true);
    expect(search().value).toBe('');
    expect(el.querySelector('.pop')).not.toBeNull();
    await press('Escape');
    expect(el.querySelector('.pop')).toBeNull();
  });

  it('o mouse marca a linha e o ↵ escolhe a que está sob ele; compondo um acento, o ↵ não escolhe', async () => {
    await create();
    await open();
    const banca = [...el.querySelectorAll<HTMLElement>('.options .row')].find((r) => r.textContent!.includes('Banca'))!;
    banca.dispatchEvent(new MouseEvent('mousemove', { bubbles: true }));
    await render();
    expect(el.querySelector('.options .row.active .label')!.textContent!.trim()).toBe('Banca');
    const composing = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true, isComposing: true });
    search().dispatchEvent(composing);
    await render();
    expect(picked).toEqual([]);
    await press('Enter');
    expect(picked).toEqual([6]);
  });

  it('Esc fecha a lista sem deixar o evento subir, e o clique fora também fecha', async () => {
    await create();
    await open();
    const outer = vi.fn();
    document.body.appendChild(el);
    document.body.addEventListener('keydown', outer);
    const ev = await press('Escape');
    expect(ev.defaultPrevented).toBe(true);
    expect(outer).not.toHaveBeenCalled();
    expect(el.querySelector('.pop')).toBeNull();
    expect(picked).toEqual([]);
    await new Promise((r) => setTimeout(r));
    expect(document.activeElement).toBe(field());
    await open();
    // o clique fora (o app-popover ouve o pointerdown no documento)
    document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    document.body.dispatchEvent(new Event('pointerup', { bubbles: true }));
    await new Promise((r) => setTimeout(r));
    await render();
    expect(el.querySelector('.pop')).toBeNull();
  });

  it('a lista abre dentro do host, logo abaixo do campo; escolher devolve o foco ao botão', async () => {
    await create();
    await open();
    expect(el.querySelector('.field + app-popover.pop')).not.toBeNull();
    el.querySelector<HTMLElement>('.options .row')!.click();
    await new Promise((r) => setTimeout(r));
    expect(document.activeElement).toBe(field());
  });

  it('com touch, o host leva a classe das linhas de 44px', async () => {
    await create(null, true);
    expect(el.classList).toContain('touch');
    await create(null, false);
    expect(el.classList).not.toContain('touch');
  });

  it('clicar numa linha escolhe', async () => {
    await create();
    await open();
    [...el.querySelectorAll<HTMLElement>('.options .row')].find((r) => r.textContent!.includes('Banca'))!.click();
    expect(picked).toEqual([6]);
  });

  it('sem nenhum favorecido com transação, não há "Mais usados", só a dica', async () => {
    await create(
      null,
      false,
      OPTIONS.map((o) => ({ ...o, count: 0 })),
    );
    await open();
    expect(headings()).toEqual([]);
    expect(labels()).toEqual([]);
    expect(notes()).toEqual(['Digite para buscar entre os 12 favorecidos cadastrados']);
  });

  it('com todos entre os mais usados, não há dica; sem nenhum cadastrado, "Nenhum favorecido."', async () => {
    await create(null, false, OPTIONS.slice(1, 4));
    await open();
    expect(labels()).toEqual(['Mercado', 'Aurora', 'Padaria']);
    expect(notes()).toEqual([]);
    await create(null, false, []);
    await open();
    expect(notes()).toEqual(['Nenhum favorecido.']);
  });
});
