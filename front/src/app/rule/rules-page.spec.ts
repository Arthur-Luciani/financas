import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { Category } from '../category/category-store';
import { Rule, RulePreview } from '../transaction/transaction-api';
import { RuleEntry } from './rule-api';
import { RulesPage } from './rules-page';

const CATEGORIES: Category[] = [
  { id: 2, parentId: null, name: 'Restaurantes', position: 0, countsAsSpending: true, code: null, archived: false },
];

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
    kinds: null,
    direction: 'OUT',
    amountMin: null,
    amountMax: null,
    dayMin: null,
    dayMax: null,
    title,
    categoryId: 2,
    extraordinary: false,
    matchCount: 3,
  };
}

const ENTRIES: RuleEntry[] = [
  { rule: rule(1, 'Aurora'), label: 'nome contém AURORA · saída → Aurora · Restaurantes', payeeName: null, lastMonth: '2026-08' },
  { rule: rule(2, 'Primor', false), label: 'nome contém PRIMOR · saída → Primor · Restaurantes', payeeName: null, lastMonth: null },
];

const PREVIEW: RulePreview = { draftId: 1, changes: [], takenFrom: [], shadowedBy: [], manual: [], matchCount: 3 };

/** A tela Regras montada, com o HTTP simulado. */
describe('tela Regras', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<RulesPage>>;

  function answer(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method === 'GET' && url === '/api/rules') req.flush(ENTRIES);
      else if (req.request.method === 'GET' && url === '/api/rules/payees') req.flush([]);
      else if (req.request.method === 'GET' && url === '/api/categories') req.flush(CATEGORIES);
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
    expect(rows[0].textContent).toContain('AURORA');
    expect(rows[0].textContent).toContain('3 transações');
    expect(rows[1].textContent).toContain('desligada');
  });

  it('desce a primeira regra mandando a nova ordem', async () => {
    el.querySelector<HTMLButtonElement>('button[title="Descer"]')!.click();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/order');
    expect(req.request.body).toEqual([2, 1]);
    req.flush({ changed: 0, batchId: 5 });
  });

  it('abre o editor, mostra a prévia e salva no lugar', async () => {
    el.querySelector<HTMLButtonElement>('.what')!.click();
    await render();
    await new Promise((r) => setTimeout(r, 300));
    answer();
    fixture.detectChanges();
    expect(el.querySelector('.preview')?.textContent).toContain('as 3 que ela pega já estão assim');

    const title = el.querySelector<HTMLInputElement>('.editor input[maxlength]')!;
    title.value = 'Aurora Vilanova';
    title.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('.editor .actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/1');
    expect(req.request.body.title).toBe('Aurora Vilanova');
    expect(req.request.body.counterpartyText).toBe('AURORA');
    req.flush({ changed: 1, batchId: 6 });
  });
});
