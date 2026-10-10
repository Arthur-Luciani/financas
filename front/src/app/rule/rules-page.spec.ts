import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { account } from '../api/testing';
import { Preview, Rule, RuleEntry } from '../api/types';
import { RulesPage } from './rules-page';

const ACCOUNTS = [account({ id: 2, name: 'Restaurantes' })];

function rule(id: number, title: string, enabled = true): Rule {
  return {
    id,
    priority: id,
    enabled,
    payeeId: null,
    counterpartyOp: 'CONTAINS',
    counterpartyText: title.toUpperCase(),
    descriptionOp: null,
    descriptionText: null,
    channels: null,
    direction: 'OUT',
    amountMin: null,
    amountMax: null,
    dayMin: null,
    dayMax: null,
    accountId: null,
    document: null,
    title,
    counterAccountId: 2,
    extraordinary: false,
  };
}

const ENTRIES: RuleEntry[] = [
  { rule: rule(1, 'Norden'), label: 'nome contém NORDEN · saída → Norden · Restaurantes', followCount: 3, lastMonth: '2026-08' },
  { rule: rule(2, 'Giassi', false), label: 'nome contém GIASSI · saída → Giassi · Restaurantes', followCount: 0, lastMonth: null },
];

const PREVIEW: Preview = { draftId: 1, changes: [], takenFrom: [], shadowedBy: [], manual: [], matchCount: 3 };

/** A tela Regras montada, com o HTTP simulado. */
describe('tela Regras', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<RulesPage>>;

  function answer(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method === 'GET' && url === '/api/rules') req.flush(ENTRIES);
      else if (req.request.method === 'GET' && url === '/api/payees') req.flush([]);
      else if (req.request.method === 'GET' && url === '/api/accounts') req.flush(ACCOUNTS);
      else if (req.request.method === 'POST' && url === '/api/rules/preview') req.flush(PREVIEW);
    }
  }

  async function render(): Promise<void> {
    fixture.detectChanges();
    answer();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RulesPage);
    el = fixture.nativeElement;
    await render();
  });

  it('lista as regras em ordem, com quantas seguem cada uma e as desligadas marcadas', () => {
    const rows = [...el.querySelectorAll('.list-item')];
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('NORDEN');
    expect(rows[0].textContent).toContain('3 transações');
    expect(rows[1].textContent).toContain('desligada');
  });

  it('desce a primeira regra mandando a nova ordem', async () => {
    el.querySelector<HTMLButtonElement>('button[title="Descer"]')!.click();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/order');
    expect(req.request.body).toEqual({ ids: [2, 1] });
    req.flush({ batchId: 5 });
  });

  it('abre o editor, mostra a prévia e salva no lugar', async () => {
    el.querySelector<HTMLButtonElement>('.what')!.click();
    await render();
    await new Promise((r) => setTimeout(r, 300));
    answer();
    fixture.detectChanges();
    expect(el.querySelector('.preview')?.textContent).toContain('as 3 que ela pega já estão assim');

    const title = el.querySelector<HTMLInputElement>('.editor input[maxlength]')!;
    title.value = 'Norden Blumenau';
    title.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('.editor .actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/1');
    expect(req.request.body.title).toBe('Norden Blumenau');
    expect(req.request.body.counterpartyText).toBe('NORDEN');
    req.flush({ rule: rule(1, 'Norden Blumenau'), batchId: 6 });
  });
});
