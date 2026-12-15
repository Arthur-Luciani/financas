import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { account, payeePage } from '../api/testing';
import { Preview, Rule, RuleEntry, RulePage } from '../api/types';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { isIdle } from '../shared/rule-form';
import { RulesPage } from './rules-page';

/** A página do servidor: os itens, o total e as contagens dos filtros. */
function page(items: RuleEntry[], total = items.length, counts = { all: total, off: 0, idle: 0, recent: 0 }): RulePage {
  return { items, total, counts };
}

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
    position: 1,
  },
  {
    rule: rule(2, 'Primor', false),
    label: 'nome contém PRIMOR · saída → Primor · Restaurantes',
    followCount: 0,
    lastMonth: null,
    position: 2,
  },
  {
    rule: { ...rule(3, 'Aula Bateria'), counterpartyOp: null, counterpartyText: null, descriptionOp: 'IS', descriptionText: 'PIX ENVIADO' },
    label: 'descrição é PIX ENVIADO · saída → Aula Bateria · Restaurantes',
    followCount: 4,
    lastMonth: '2026-07',
    position: 3,
  },
];

/** O dia dos testes da tela: a janela de uso vai de agosto a outubro. */
const TODAY = new Date(2026, 9, 16);

const PREVIEW: Preview = { draftId: 1, changes: [], classified: [], takenFrom: [], shadowedBy: [], manual: [], matchCount: 3 };

describe('regras em várias páginas', () => {
  const MANY: RuleEntry[] = Array.from({ length: 120 }, (_, i) => ({
    rule: rule(i + 1, `Regra ${i + 1}`),
    label: `nome contém REGRA ${i + 1} · saída → Regra ${i + 1} · Restaurantes`,
    followCount: 1,
    lastMonth: '2026-10',
    position: i + 1,
  }));
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  async function open(url: string): Promise<HTMLElement> {
    await harness.navigateByUrl(url, RulesPage);
    for (let i = 0; i < 3; i++) {
      for (const req of http.match(() => true)) {
        if (req.request.url === '/api/rules') {
          const offset = Number(req.request.params.get('offset'));
          req.flush(page(MANY.slice(offset, offset + 50), MANY.length));
        } else if (req.request.url === '/api/accounts') req.flush(ACCOUNTS);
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

  it('trocar de página pede a página nova ao servidor', async () => {
    const el = await open('/aprendido/regras');
    [...el.querySelectorAll<HTMLButtonElement>('app-pagination button')].find((b) => b.textContent!.trim() === '3')!.click();
    await harness.fixture.whenStable();
    harness.detectChanges();
    const req = http.expectOne((r) => r.url === '/api/rules' && r.params.get('offset') === '100');
    expect(req.request.params.get('limit')).toBe('50');
    req.flush(page(MANY.slice(100, 150), MANY.length));
  });

  it('buscar pede ao servidor e volta para a primeira página', async () => {
    const el = await open('/aprendido/regras?pagina=2');
    const input = el.querySelector<HTMLInputElement>('app-search-field input')!;
    input.value = 'Regra 1';
    input.dispatchEvent(new Event('input'));
    harness.detectChanges();
    // a busca espera a pessoa parar de digitar
    await new Promise((done) => setTimeout(done, 400));
    harness.detectChanges();
    const req = http.match((r) => r.url === '/api/rules' && r.params.get('q') === 'Regra 1').at(-1)!;
    expect(req.request.params.get('offset')).toBe('0');
    req.flush(page(MANY.slice(0, 3), 3));
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).not.toContain('pagina');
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
    position: 1,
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
      if (req.request.method === 'GET' && url === '/api/rules') {
        // o servidor filtra: o "Sem uso" devolve só a terceira
        const idle = req.request.params.get('filter') === 'IDLE';
        req.flush(
          idle ? page([ENTRIES[2]], 1, { all: 3, off: 1, idle: 1, recent: 0 }) : page(ENTRIES, 3, { all: 3, off: 1, idle: 1, recent: 0 }),
        );
      } else if (req.request.method === 'GET' && url === '/api/payees') req.flush(payeePage());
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
    // o filtro é do servidor: a tela pede a página com ele
    await fixture.whenStable();
    answer();
    await fixture.whenStable();
    fixture.detectChanges();
    const filtered = [...el.querySelectorAll('.list-item')];
    expect(filtered.length).toBe(1);
    expect(filtered[0].textContent).toContain('PIX ENVIADO');
  });

  it('desce a primeira regra pedindo ao servidor a troca com a vizinha, sem mandar a ordem inteira', async () => {
    el.querySelector<HTMLButtonElement>('button[title="Descer"]')!.click();
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/1/move');
    expect(req.request.body).toEqual({ delta: 1, scope: 'ALL' });
    req.flush({ changeSetId: 5 });
  });

  it('clicar numa regra abre o diálogo de regra, não expande a linha', async () => {
    el.querySelector<HTMLButtonElement>('.what')!.click();
    await render();
    expect(el.querySelector('app-rule-editor')).toBeNull();
    const request = TestBed.inject(RuleDialogStore).request();
    expect(request).toMatchObject({ transactionId: null, form: null });
    expect(request?.entry?.rule.id).toBe(1);
    // gravada ou desfeita no diálogo, a lista recarrega
    request?.reload?.();
    http.expectOne((r) => r.method === 'GET' && r.url === '/api/rules').flush(page(ENTRIES));
  });

  it('"+ Nova regra" abre o diálogo com a regra vazia', async () => {
    [...el.querySelectorAll<HTMLButtonElement>('.search .btn')].find((b) => b.textContent!.includes('Nova regra'))!.click();
    await render();
    expect(el.querySelector('app-rule-editor')).toBeNull();
    const request = TestBed.inject(RuleDialogStore).request();
    expect(request).toMatchObject({ transactionId: null, entry: null });
    expect(request?.form).not.toBeNull();
  });

  it('diz desde quando cada regra vale: a mudança mais recente na lista', async () => {
    const rows = [...el.querySelectorAll('.list-item')];
    expect(rows[0].querySelector('.stamp')?.textContent?.trim()).toBe('mudou em 05/10/26');
    expect(rows[1].querySelector('.stamp')).toBeNull();
  });
});
