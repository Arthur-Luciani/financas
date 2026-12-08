import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';

import { outcome } from '../api/testing';
import { Preview, PreviewChange } from '../api/types';
import { RuleDraftChange, RuleEditor } from './rule-editor';
import { RuleForm, emptyForm } from '../shared/rule-form';
import { flushPayeeRequests } from '../shared/payee-options.testing';

const PREVIEW: Preview = { draftId: 1, changes: [], classified: [], takenFrom: [], shadowedBy: [], manual: [], matchCount: 2 };

function change(id: number): PreviewChange {
  return {
    transactionId: id,
    date: '2026-08-05',
    amount: -60,
    nameBefore: 'Aurora',
    nameAfter: 'Aurora',
    accountBefore: 9,
    accountAfter: 2,
    extraordinaryBefore: false,
    extraordinaryAfter: false,
    pendingAfter: false,
  };
}

function form(over: Partial<RuleForm> = {}): RuleForm {
  return { ...emptyForm(), payeeOp: 'CONTAINS', payeeText: 'Aurora', title: 'Futebol', ...over };
}

describe('app-rule-editor', () => {
  let fixture: ComponentFixture<RuleEditor>;
  let http: HttpTestingController;

  function create(initial: RuleForm, inputs: Record<string, unknown> = {}): HTMLElement {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RuleEditor);
    fixture.componentRef.setInput('initial', initial);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  const text = (el: HTMLElement): string => (el.textContent ?? '').replace(/\s+/g, ' ');
  const names = (el: HTMLElement): string[] => [...el.querySelectorAll('.cond-name')].map((n) => n.textContent!.trim());
  const buttonWith = (el: HTMLElement, label: string): HTMLButtonElement =>
    [...el.querySelectorAll('button')].find((b) => b.textContent!.includes(label))! as HTMLButtonElement;
  const later = (ms = 300): Promise<void> => new Promise((resolve) => setTimeout(resolve, ms));

  it('diz numa frase o que a regra faz, e a frase acompanha as mudanças', () => {
    const el = create(form());
    expect(text(el)).toContain('Quando nome contém AURORA e saída → nome Futebol.');
    const input = el.querySelector<HTMLInputElement>('input[placeholder="ex.: AURORA"]')!;
    input.value = 'Primor';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(text(el)).toContain('Quando nome contém PRIMOR e saída → nome Futebol.');
  });

  it('mostra só as condições em uso e acrescenta as que faltam pelo menu "+ Condição"', () => {
    const el = create(form());
    expect(names(el).slice(0, 2)).toEqual(['Favorecido', 'Sentido']);
    expect(names(el)).not.toContain('Valor');
    buttonWith(el, '+ Condição').click();
    fixture.detectChanges();
    const items = [...el.querySelectorAll('.menu-item')].map((b) => b.textContent!.trim());
    expect(items).toEqual(['Descrição', 'Meio', 'Conta', 'Documento', 'Valor', 'Dia do mês']);
    buttonWith(el, 'Valor').click();
    fixture.detectChanges();
    expect(names(el)).toContain('Valor');
    expect(el.querySelector('.menu')).toBeNull();
  });

  it('o × tira a condição e devolve o valor dela ao padrão', () => {
    const el = create(form({ amountOp: 'eq', amountA: '55' }));
    expect(names(el)).toContain('Valor');
    expect(text(el)).toContain('de R$ 55,00');
    el.querySelector<HTMLButtonElement>('button[aria-label="Tirar a condição valor"]')!.click();
    fixture.detectChanges();
    expect(names(el)).not.toContain('Valor');
    expect(text(el)).not.toContain('R$ 55,00');
  });

  it('a condição esvaziada pela edição continua na tela, sem ×; ele só aparece com valor', () => {
    const el = create(form({ document: '123' }));
    const remove = () => el.querySelector('button[aria-label="Tirar a condição documento"]');
    expect(remove()).not.toBeNull();
    const doc = el.querySelector<HTMLInputElement>('input[placeholder^="CPF"]')!;
    doc.value = '';
    doc.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(names(el)).toContain('Documento');
    expect(remove()).toBeNull();
  });

  it('o estado vazio oferece por onde começar e os atalhos acrescentam a condição', () => {
    const el = create(emptyForm());
    expect(text(el)).toContain('Comece por uma condição:');
    expect(text(el)).not.toContain('Vale para qualquer transação.');
    buttonWith(el, '+ Meio').click();
    fixture.detectChanges();
    expect(names(el)).toContain('Meio');
    expect(text(el)).not.toContain('Comece por uma condição');
  });

  it('QUANDO e ENTÃO são seções com cabeçalho; a prévia é o rodapé do QUANDO e o ENTÃO traz categoria, nome e os dois marcadores', () => {
    const el = create(form({ amountOp: 'eq', amountA: '55' }));
    const quando = el.querySelector('section[aria-label="Quando"]')!;
    const entao = el.querySelector<HTMLElement>('section[aria-label="Então"]')!;
    expect(quando.querySelector('.section-title')!.textContent).toContain('Quando');
    expect(entao.querySelector('.section-title')!.textContent).toContain('Então');
    // o rótulo fica acima dos controles e o × na linha do rótulo
    const cond = quando.querySelector('.cond')!;
    expect(cond.firstElementChild!.classList).toContain('cond-head');
    expect(cond.querySelector('.cond-head .x-btn')).not.toBeNull();
    expect(quando.querySelector('.preview')).not.toBeNull();
    expect(entao.querySelector('.preview')).toBeNull();
    expect([...entao.querySelectorAll('.then-grid .cond-name')].map((n) => n.textContent!.trim())).toEqual(['Categoria', 'Nome']);
    expect(text(entao)).toContain('Fora da rotina');
    expect(text(entao)).toContain('Ligada');
  });

  it('embutido, o ENTÃO não traz "Ligada"; "Fora da rotina" liga o marcador', () => {
    const el = create(form(), { mode: 'embedded' });
    const entao = el.querySelector<HTMLElement>('section[aria-label="Então"]')!;
    expect(text(entao)).not.toContain('Ligada');
    entao.querySelector<HTMLInputElement>('.toggle.extra input')!.click();
    fixture.detectChanges();
    expect(entao.querySelector('.toggle.extra')!.classList).toContain('on');
  });

  it('sem nenhuma condição, o estado vazio diz que vale para qualquer transação e "+ Mais…" abre o menu', () => {
    const el = create({ ...emptyForm(), direction: '' });
    expect(text(el)).toContain('Vale para qualquer transação. Comece por uma condição:');
    expect(el.querySelector('.menu')).toBeNull();
    buttonWith(el, '+ Mais…').click();
    fixture.detectChanges();
    expect(el.querySelector('.menu')).not.toBeNull();
  });

  it('os meios: seis à vista, os outros cinco atrás de "mais 5…", e um raro marcado aparece sempre', () => {
    const el = create(form({ channels: ['PIX'] }));
    const chips = () => [...el.querySelectorAll('.chip:not(.more)')].map((c) => c.textContent!.trim());
    expect(chips()).toEqual(['Pix', 'Débito', 'Crédito', 'Boleto', 'TED', 'Tarifa']);
    expect(el.querySelector('.chip[aria-pressed="true"]')!.textContent).toContain('Pix');
    buttonWith(el, 'mais 5…').click();
    fixture.detectChanges();
    expect(chips().length).toBe(11);
    expect(buttonWith(el, 'menos')).toBeTruthy();
    const raro = create(form({ channels: ['DEPOSIT'] }));
    expect([...raro.querySelectorAll('.chip:not(.more)')].map((c) => c.textContent!.trim())).toContain('Depósito');
  });

  it('Ctrl+Enter não salva com a regra inválida nem com a exclusão esperando', () => {
    const el = create(form({ payeeText: 'Au' }));
    el.querySelector('.editor')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', ctrlKey: true, bubbles: true }));
    http.expectNone('/api/rules');
  });

  it('no modo autônomo grava pelo /api/rules e emite saved com a alteração', () => {
    const el = create(form());
    const saved: unknown[] = [];
    fixture.componentInstance.saved.subscribe((s) => saved.push(s));
    buttonWith(el, 'Criar regra').click();
    const req = http.expectOne('/api/rules');
    expect(req.request.method).toBe('POST');
    req.flush({ changeSetId: 5, outcome: outcome({ kind: 'RULE', title: 'Aurora', along: 3 }) });
    // o aviso diz o que a regra ensinou, como o do diálogo da transação (#476)
    expect(saved).toEqual([{ text: 'Aprendi: as próximas se chamam Aurora.', detail: 'Mudei também 3 transações junto.', changeSetId: 5 }]);
  });

  it('no modo embutido não tem Salvar nem Excluir e devolve o rascunho válido, ou null', () => {
    const el = create(form(), { mode: 'embedded' });
    const drafts: (RuleDraftChange | null)[] = [];
    fixture.componentInstance.draftChange.subscribe((d) => drafts.push(d));
    fixture.detectChanges();
    expect(buttonWith(el, 'Criar regra')).toBeUndefined();
    expect(buttonWith(el, 'Excluir')).toBeUndefined();
    const input = el.querySelector<HTMLInputElement>('input[placeholder="ex.: AURORA"]')!;
    input.value = 'Au';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    input.value = 'Aurora';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(drafts.at(-2)).toBeNull();
    const last = drafts.at(-1)!;
    expect(last.rule.counterpartyText).toBe('AURORA');
    expect(last.payeeOfTransaction).toBe(false);
    expect(last.adopt).toEqual([]);
    expect(last.aboveRuleId).toBeNull();
  });

  it('"é o desta transação" só é oferecido quando a semente o traz, e vai à parte no rascunho', () => {
    const el = create(form({ payeeOp: 'this', payeeText: '' }), { mode: 'embedded' });
    const drafts: (RuleDraftChange | null)[] = [];
    fixture.componentInstance.draftChange.subscribe((d) => drafts.push(d));
    const title = el.querySelector<HTMLInputElement>('input[placeholder^="sem nome"]')!;
    title.value = 'Futebol 2';
    title.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(el.querySelector('option[value="this"]')).not.toBeNull();
    const last = drafts.at(-1)!;
    expect(last.payeeOfTransaction).toBe(true);
    expect(last.rule.payeeId).toBeNull();
    expect(text(el)).toContain('favorecido é o desta transação');

    const other = create(form());
    expect(other.querySelector('option[value="this"]')).toBeNull();
  });

  it('usa a prévia de quem hospeda e, no embutido, devolve as marcadas e o "Pôr acima"', async () => {
    const preview = vi.fn(() => of({ ...PREVIEW, classified: [change(7)], shadowedBy: [{ ruleId: 3, label: 'Outra', count: 1 }] }));
    const el = create(form(), { mode: 'embedded', preview });
    const drafts: (RuleDraftChange | null)[] = [];
    fixture.componentInstance.draftChange.subscribe((d) => drafts.push(d));
    await later();
    fixture.detectChanges();
    expect(preview).toHaveBeenCalled();
    http.expectNone('/api/rules/preview');
    el.querySelector<HTMLInputElement>('.pv-pick input')!.click();
    buttonWith(el, 'Pôr acima').click();
    fixture.detectChanges();
    await later();
    fixture.detectChanges();
    expect(drafts.at(-1)!.adopt).toEqual([7]);
    expect(drafts.at(-1)!.aboveRuleId).toBe(3);
    expect(text(el)).toContain('Vai entrar acima da regra escolhida');
  });

  it('Esc cancela; Ctrl+Enter salva no autônomo e emite submit no embutido', () => {
    const el = create(form());
    let cancels = 0;
    fixture.componentInstance.cancel.subscribe(() => cancels++);
    el.querySelector('.editor')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(cancels).toBe(1);
    el.querySelector('.editor')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', ctrlKey: true, bubbles: true }));
    http.expectOne('/api/rules').flush({ changeSetId: 1, outcome: outcome({ kind: 'RULE' }) });

    const embedded = create(form(), { mode: 'embedded' });
    let submits = 0;
    fixture.componentInstance.submit.subscribe(() => submits++);
    embedded.querySelector('.editor')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', metaKey: true, bubbles: true }));
    expect(submits).toBe(1);
    http.expectNone('/api/rules');
  });

  it('com autofocus, o foco vai à primeira condição; com touch, marca o card para os alvos de 44px', async () => {
    const el = create(form(), { autofocus: true, touch: true });
    TestBed.inject(ApplicationRef).tick();
    await fixture.whenStable();
    expect(el.querySelector('.editor')!.classList).toContain('touch');
    expect(document.activeElement).toBe(el.querySelector('.conds select'));
  });

  it('a frase e o campo mostram o favorecido escolhido pelo id, pedido ao servidor', async () => {
    const el = create(form({ payeeOp: 'payee', payeeId: 8, payeeText: '', title: 'Jantar' }));
    await later(0);
    const ask = http.expectOne((r) => r.url === '/api/payees/options' && r.params.get('ids') === '8');
    ask.flush({ items: [{ id: 8, name: 'Primor', count: 1, alias: null }], total: 2 });
    fixture.detectChanges();
    expect(el.querySelector('app-payee-picker .field b')!.textContent).toBe('Primor');
    expect(text(el)).toContain('Primor');
  });

  it('o favorecido cadastrado se escolhe na lista com busca, e a frase acompanha', async () => {
    const payees = [
      { id: 7, name: 'Aurora', count: 3, alias: null },
      { id: 8, name: 'Primor', count: 1, alias: null },
    ];
    const el = create(form({ payeeOp: 'payee', payeeText: '', title: 'Jantar' }));
    expect(el.querySelector('select[aria-label="Favorecido cadastrado"]')).toBeNull();
    el.querySelector<HTMLButtonElement>('app-payee-picker .field')!.click();
    fixture.detectChanges();
    flushPayeeRequests(http, payees);
    await fixture.whenStable();
    fixture.detectChanges();
    [...el.querySelectorAll<HTMLElement>('app-payee-picker .row')].find((r) => r.textContent!.includes('Primor'))!.click();
    fixture.detectChanges();
    expect(el.querySelector('app-payee-picker .field b')!.textContent).toBe('Primor');
    expect(text(el)).toContain('Primor');
  });
});
