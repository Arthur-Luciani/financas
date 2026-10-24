import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { account } from '../api/testing';
import { Preview, PreviewChange, Rule, RuleEntry } from '../api/types';
import { isIdle } from './rule-form';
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
    createdAt: null,
    updatedAt: null,
  };
}

const ENTRIES: RuleEntry[] = [
  {
    rule: { ...rule(1, 'Aurora'), createdAt: '2026-10-01T15:00:00Z', updatedAt: '2026-10-05T15:00:00Z' },
    label: 'nome contém AURORA · saída → Aurora · Restaurantes',
    followCount: 3,
    lastMonth: '2026-08',
  },
  { rule: rule(2, 'Primor', false), label: 'nome contém PRIMOR · saída → Primor · Restaurantes', followCount: 0, lastMonth: null },
  {
    rule: { ...rule(3, 'Aula Bateria'), counterpartyOp: null, counterpartyText: null, descriptionOp: 'IS', descriptionText: 'PIX ENVIADO' },
    label: 'descrição é PIX ENVIADO · saída → Aula Bateria · Restaurantes',
    followCount: 4,
    lastMonth: '2026-07',
  },
];

/** O dia dos testes da tela: a janela de uso vai de agosto a outubro. */
const TODAY = new Date(2026, 9, 16);

/** Uma já classificada que a regra mudaria (de outra conta para Restaurantes). */
function classified(id: number): PreviewChange {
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

const PREVIEW: Preview = { draftId: 1, changes: [], classified: [], takenFrom: [], shadowedBy: [], manual: [], matchCount: 3 };

describe('regras em várias páginas', () => {
  const MANY: RuleEntry[] = Array.from({ length: 120 }, (_, i) => ({
    rule: rule(i + 1, `Regra ${i + 1}`),
    label: `nome contém REGRA ${i + 1} · saída → Regra ${i + 1} · Restaurantes`,
    followCount: 1,
    lastMonth: '2026-10',
  }));
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  async function open(url: string): Promise<HTMLElement> {
    await harness.navigateByUrl(url, RulesPage);
    for (let i = 0; i < 3; i++) {
      for (const req of http.match(() => true)) {
        if (req.request.url === '/api/rules') req.flush(MANY);
        else if (req.request.url === '/api/accounts') req.flush(ACCOUNTS);
        else req.flush([]);
      }
      await harness.fixture.whenStable();
      harness.detectChanges();
    }
    return harness.routeNativeElement!;
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'aprendido/regras', component: RulesPage }])],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  it('mostra 50 por página, com o total e a paginação', async () => {
    const el = await open('/aprendido/regras');
    expect(el.querySelectorAll('.list-item').length).toBe(50);
    expect(el.querySelector('.total')!.textContent).toContain('120 regras');
    expect(el.querySelector('app-pagination')!.textContent).toContain('3');
  });

  it('a página vem da URL', async () => {
    const el = await open('/aprendido/regras?pagina=3');
    expect(el.querySelectorAll('.list-item').length).toBe(20);
    expect(el.textContent).toContain('REGRA 101');
  });

  it('subir e descer valem para o grupo inteiro: só a primeira e a última de todas ficam paradas', async () => {
    const second = await open('/aprendido/regras?pagina=2');
    expect(second.querySelector<HTMLButtonElement>('.icon-btn[title="Subir"]')!.disabled).toBe(false);
    const first = await open('/aprendido/regras');
    expect(first.querySelector<HTMLButtonElement>('.icon-btn[title="Subir"]')!.disabled).toBe(true);
    expect(first.querySelectorAll<HTMLButtonElement>('.icon-btn[title="Descer"]')[49].disabled).toBe(false);
  });
});

describe('regra sem uso', () => {
  const entry = (lastMonth: string | null, enabled = true): RuleEntry => ({
    rule: rule(1, 'Aurora', enabled),
    label: '',
    followCount: lastMonth ? 1 : 0,
    lastMonth,
  });

  it('é a ligada que ninguém seguiu no mês atual nem nos dois anteriores', () => {
    expect(isIdle(entry('2026-10'), TODAY)).toBe(false);
    expect(isIdle(entry('2026-08'), TODAY)).toBe(false);
    expect(isIdle(entry('2026-07'), TODAY)).toBe(true);
    expect(isIdle(entry(null), TODAY)).toBe(true);
  });

  it('conta os meses através da virada do ano', () => {
    expect(isIdle(entry('2025-11'), new Date(2026, 0, 5))).toBe(false);
    expect(isIdle(entry('2025-10'), new Date(2026, 0, 5))).toBe(true);
  });

  it('a desligada não conta como sem uso', () => {
    expect(isIdle(entry(null, false), TODAY)).toBe(false);
  });
});

/** A tela Regras montada, com o HTTP simulado. */
describe('tela Regras', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<RulesPage>>;

  /** o que a prévia devolve */
  let preview: Preview = PREVIEW;

  function answer(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method === 'GET' && url === '/api/rules') req.flush(ENTRIES);
      else if (req.request.method === 'GET' && url === '/api/payees') req.flush([]);
      else if (req.request.method === 'GET' && url === '/api/accounts') req.flush(ACCOUNTS);
      else if (req.request.method === 'POST' && url === '/api/rules/preview') req.flush(preview);
    }
  }

  async function render(): Promise<void> {
    fixture.detectChanges();
    answer();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(async () => {
    preview = PREVIEW;
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(TODAY);
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RulesPage);
    el = fixture.nativeElement;
    await render();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('lista as regras em ordem, com quantas seguem cada uma e as desligadas marcadas', () => {
    const rows = [...el.querySelectorAll('.list-item')];
    expect(rows.length).toBe(3);
    expect(rows[0].textContent).toContain('AURORA');
    expect(rows[0].textContent).toContain('3 transações');
    expect(rows[1].textContent).toContain('desligada');
  });

  it('marca e filtra as regras sem uso nos últimos meses', async () => {
    const rows = [...el.querySelectorAll('.list-item')];
    expect(rows.map((r) => r.textContent!.includes('Sem uso'))).toEqual([false, false, true]);

    const chip = [...el.querySelectorAll<HTMLButtonElement>('app-chips button')].find((b) => b.textContent!.includes('Sem uso'))!;
    expect(chip.textContent).toContain('1');
    chip.click();
    fixture.detectChanges();
    const filtered = [...el.querySelectorAll('.list-item')];
    expect(filtered.length).toBe(1);
    expect(filtered[0].textContent).toContain('PIX ENVIADO');
  });

  it('a regra sem uso aberta diz desde quando e, com "descrição é" que não pega nada, sugere "contém"', async () => {
    el.querySelectorAll<HTMLButtonElement>('.what')[2].click();
    fixture.detectChanges();
    await new Promise((r) => setTimeout(r, 300));
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/rules/preview');
    req.flush({ ...PREVIEW, matchCount: 0 });
    fixture.detectChanges();

    expect(el.querySelector('.idle-note')?.textContent).toContain('desde jul/26');
    expect(el.querySelector('.preview')?.textContent).toContain('Experimente “contém”');
  });

  it('desce a primeira regra mandando a nova ordem', async () => {
    el.querySelector<HTMLButtonElement>('button[title="Descer"]')!.click();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/order');
    expect(req.request.body).toEqual({ ids: [2, 1, 3] });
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
    title.value = 'Aurora Vilanova';
    title.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    el.querySelector<HTMLButtonElement>('.editor .actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/1');
    expect(req.request.body.title).toBe('Aurora Vilanova');
    expect(req.request.body.counterpartyText).toBe('AURORA');
    req.flush({ rule: rule(1, 'Aurora Vilanova'), batchId: 6 });
  });

  it('diz desde quando cada regra vale: a mudança mais recente na lista, as duas datas no editor', async () => {
    const rows = [...el.querySelectorAll('.list-item')];
    expect(rows[0].querySelector('.stamp')?.textContent?.trim()).toBe('mudou em 05/10/26');
    expect(rows[1].querySelector('.stamp')).toBeNull();

    el.querySelector<HTMLButtonElement>('.what')!.click();
    await render();
    expect(el.querySelector('.editor .stamp-full')?.textContent?.trim()).toBe('Desde 01/10/26 · mudou em 05/10/26.');
  });

  it('a prévia conta à parte as já classificadas que mudariam e ficam (ADR-0033, item 3)', async () => {
    preview = { ...PREVIEW, classified: [classified(5), classified(6)] };
    el.querySelector<HTMLButtonElement>('.what')!.click();
    await render();
    await new Promise((r) => setTimeout(r, 300));
    answer();
    fixture.detectChanges();

    const text = el.querySelector('.preview')?.textContent?.replace(/\s+/g, ' ');
    expect(text).toContain('Nada muda: a transação que ela pega já está assim');
    expect(text).toContain('2 já classificadas mudariam e ficam como estão (para aplicar também, use a sidebar da transação).');
  });

  it('excluir diz que as que ela classificou ficam onde estão', async () => {
    el.querySelector<HTMLButtonElement>('.what')!.click();
    await render();
    [...el.querySelectorAll<HTMLButtonElement>('.editor button')].find((b) => b.textContent?.includes('Excluir…'))!.click();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/rules/preview' && r.body.delete === true);
    req.flush({ ...PREVIEW, classified: [classified(5), classified(6), classified(7)] });
    fixture.detectChanges();

    const text = el.querySelector('.delete-confirm')?.textContent?.replace(/\s+/g, ' ');
    expect(text).toContain('Excluir não muda nenhuma transação: as 3 que ela classificou ficam onde estão.');
    expect(text).not.toContain('revisão');
  });
});
