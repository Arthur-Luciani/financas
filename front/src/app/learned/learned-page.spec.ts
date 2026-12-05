import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { account } from '../api/testing';
import { flushAccountRequests } from '../ledger/testing';
import { PayeeEntry, PayeePage, Preview, Rule, RuleEntry, StandardizeProposal } from '../api/types';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { SidePanels } from '../shared/side-panels';
import { LearnedPage } from './learned-page';

const ACCOUNTS = [account({ id: 2, name: 'Restaurantes' }), account({ id: 3, name: 'Mercado' })];

function rule(id: number, payeeId: number | null, over: Partial<Rule> = {}): Rule {
  return {
    id,
    priority: id,
    enabled: true,
    payeeId,
    counterpartyOp: payeeId === null ? 'CONTAINS' : null,
    counterpartyText: payeeId === null ? 'UBER' : null,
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
    title: null,
    counterAccountId: 2,
    extraordinary: false,
    createdAt: null,
    updatedAt: null,
    ...over,
  };
}

// a ordem global: 1 (geral), 2 (Aurora), 3 (Primor), 4 (geral), 5 (Aurora)
const RULES: RuleEntry[] = [
  { rule: rule(1, null), label: 'nome contém UBER · saída → Restaurantes', followCount: 2, lastMonth: '2026-10', position: 1 },
  {
    rule: rule(2, 7),
    label: 'Favorecido é Aurora · valor é igual a 55,00 → Restaurantes',
    followCount: 3,
    lastMonth: '2026-10',
    position: 2,
  },
  { rule: rule(3, 8), label: 'Favorecido é Primor → Mercado', followCount: 1, lastMonth: '2026-09', position: 3 },
  {
    rule: rule(4, null, { counterpartyText: 'IFOOD' }),
    label: 'nome contém IFOOD · saída → Restaurantes',
    followCount: 0,
    lastMonth: null,
    position: 4,
  },
  {
    rule: rule(5, 7),
    label: 'Favorecido é Aurora · descrição contém JANTAR → Restaurantes',
    followCount: 0,
    lastMonth: '2026-05',
    position: 5,
  },
];

function suggestion(
  payeeId: number | null,
  name: string,
  reason: 'TRUNCATED_NAME' | 'SAME_COMPANY',
): PayeeEntry['mergeSuggestions'][number] {
  return {
    payeeId,
    name,
    reason,
    signature: `MERGE:${payeeId ?? name}`,
    cnpj: reason === 'SAME_COMPANY' ? '12345678000270' : null,
    transactionCount: 3,
    firstDate: '2026-08-03',
    lastDate: '2026-10-09',
  };
}

function payee(over: Partial<PayeeEntry> & { name: string }): PayeeEntry {
  return {
    id: null,
    nameSource: 'REPORTED',
    nickname: null,
    identifiers: [{ kind: 'NAME', value: over.name.toUpperCase(), transactionCount: 2 }],
    transactionCount: 2,
    total: -50,
    lastDate: '2026-10-01',
    mergeSuggestions: [],
    ruleIds: [],
    factAccountIds: [],
    createdAt: null,
    updatedAt: null,
    ruleHint: null,
    company: null,
    firstDate: '2026-08-01',
    rules: [],
    ...over,
  };
}

const HINT = {
  signal: 'MIXED_CATEGORIES' as const,
  text: '3 à mão em 2 categorias diferentes nos últimos 90 dias',
  signature: 'NEEDS_RULE:9:MIXED_CATEGORIES',
  direction: 'OUT' as const,
  amountMin: 18.5,
  amountMax: 18.5,
  accountId: 14,
  title: null,
};

const PAYEES: PayeeEntry[] = [
  payee({
    id: 7,
    name: 'Aurora',
    identifiers: [
      { kind: 'NAME', value: 'AURORA', transactionCount: 8 },
      { kind: 'NAME', value: 'AURORA VILANOVA', transactionCount: 4 },
    ],
    ruleIds: [2, 5],
    transactionCount: 12,
    createdAt: '2026-10-01T15:00:00Z',
    updatedAt: '2026-10-05T15:00:00Z',
  }),
  payee({ id: 8, name: 'Primor', ruleIds: [3], mergeSuggestions: [suggestion(null, 'PRIMOR LTDA', 'TRUNCATED_NAME')] }),
  payee({
    id: 10,
    name: 'Estrela Centro',
    ruleIds: [3],
    mergeSuggestions: [suggestion(11, 'Padaria Estrela', 'SAME_COMPANY')],
  }),
  payee({ name: 'PIX MARKETPLACE' }),
  payee({ id: 9, name: 'Feira', ruleIds: [3], ruleHint: HINT }),
];

const PREVIEW: Preview = { draftId: 1, changes: [], classified: [], takenFrom: [], shadowedBy: [], manual: [], matchCount: 1 };

const TODAY = new Date(2026, 9, 16);

describe('O que o Cofre aprendeu', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let el: HTMLElement;
  let payees = PAYEES;
  let proposals: StandardizeProposal[] = [];

  /** O servidor, como o contrato dele diz: filtra, busca, pagina e manda as regras de cada favorecido. */
  function serve(params: { get(name: string): string | null }): PayeePage {
    const filter = params.get('filter') ?? 'ALL';
    const q = (params.get('q') ?? '').trim().toLowerCase();
    const destinations = (p: PayeeEntry): string =>
      RULES.filter((r) => r.rule.payeeId === p.id)
        .map((r) => ACCOUNTS.find((a) => a.id === r.rule.counterAccountId)?.name ?? '')
        .join(' ');
    const matching = payees.filter(
      (p) =>
        (filter !== 'WITH_RULE' || p.ruleIds.length > 0) &&
        (filter !== 'NO_RULE' || p.ruleIds.length === 0) &&
        (filter !== 'MERGE' || p.mergeSuggestions.length > 0) &&
        (!q ||
          p.name.toLowerCase().includes(q) ||
          p.identifiers.some((i) => i.value.toLowerCase().includes(q)) ||
          destinations(p).toLowerCase().includes(q)),
    );
    const limit = Number(params.get('limit') ?? 50);
    let offset = Number(params.get('offset') ?? 0);
    const focus = params.get('focus');
    if (focus !== null) {
      const at = matching.findIndex((p) => p.id === Number(focus));
      if (at >= 0) offset = Math.floor(at / limit) * limit;
    }
    const general = RULES.filter((r) => r.rule.payeeId === null);
    const showGeneral = (filter === 'ALL' || filter === 'WITH_RULE') && (!q || general.some((r) => r.label.toLowerCase().includes(q)));
    return {
      items: matching
        .slice(offset, offset + limit)
        .map((p) => ({ ...p, rules: RULES.filter((r) => p.id !== null && r.rule.payeeId === p.id) })),
      total: matching.length,
      offset,
      mergeCount: payees.filter((p) => p.mergeSuggestions.length > 0).length,
      general: showGeneral ? { items: general, total: general.length } : { items: [], total: 0 },
    };
  }

  function answer(): void {
    flushAccountRequests(http, ACCOUNTS);
    for (const req of http.match(() => true)) {
      // o pedido que a tela trocou por outro (a busca ou a página mudou) já foi cancelado
      if (req.cancelled) continue;
      const url = req.request.url;
      if (req.request.method === 'GET' && url === '/api/payees') req.flush(serve(req.request.params));
      else if (req.request.method === 'GET' && url === '/api/payees/standardize') req.flush(proposals);
      else if (req.request.method === 'GET' && url === '/api/accounts') req.flush(ACCOUNTS);
      else if (req.request.method === 'POST' && url === '/api/rules/preview') req.flush(PREVIEW);
    }
  }

  async function open(url = '/aprendido'): Promise<void> {
    await harness.navigateByUrl(url, LearnedPage);
    answer();
    await harness.fixture.whenStable();
    harness.detectChanges();
    // os nomes das contas chegam num segundo pedido, em lote
    answer();
    await harness.fixture.whenStable();
    harness.detectChanges();
    el = harness.routeNativeElement!;
  }

  /** as linhas da lista; o favorecido aberto fica no painel lateral (`panel()`) */
  const items = () => [...el.querySelectorAll<HTMLElement>('.page > .card > .row')];
  const item = (text: string) => items().find((i) => i.textContent!.includes(text))!;
  const panel = () => el.querySelector<HTMLElement>('app-side-panel.payee-panel')!;
  const button = (scope: HTMLElement, text: string) =>
    [...scope.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.trim().startsWith(text))!;

  /** O servidor responde o pedido que a tela fez (filtro, busca, página) e a tela se atualiza. */
  async function settle(): Promise<void> {
    await harness.fixture.whenStable();
    answer();
    await harness.fixture.whenStable();
    harness.detectChanges();
  }

  function click(b: HTMLElement): void {
    b.click();
    harness.detectChanges();
  }

  function toggle(text: string): HTMLElement {
    click(item(text));
    return panel();
  }

  beforeEach(async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(TODAY);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'aprendido', component: LearnedPage },
          { path: 'aprendido/regras', children: [] },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => {
    vi.useRealTimers();
    proposals = [];
  });

  it('o favorecido que pede regra tem a etiqueta e, aberto, o motivo inteiro; "Não sugerir" manda a assinatura e a etiqueta some', async () => {
    await open();
    expect(item('Feira').textContent).toContain('Regra sugerida');
    const opened = toggle('Feira');
    expect(opened.textContent).toContain(HINT.text);

    payees = PAYEES.map((p) => (p.id === 9 ? { ...p, ruleHint: null } : p));
    click(button(opened, 'Não sugerir'));
    const dismiss = http.expectOne('/api/rules/suggestions/dismiss');
    expect(dismiss.request.body).toEqual({ signature: HINT.signature });
    dismiss.flush(null);
    answer();
    await harness.fixture.whenStable();
    harness.detectChanges();

    expect(item('Feira').textContent).not.toContain('Regra sugerida');
  });

  it('na linha aberta de quem pede regra, "Criar regra" abre o diálogo de regra com a regra proposta (favorecido, valor e categoria)', async () => {
    payees = PAYEES;
    await open();
    const opened = toggle('Feira');

    click(button(opened, 'Criar regra'));
    harness.detectChanges();

    expect(panel().querySelector('app-rule-editor')).toBeNull();
    const request = TestBed.inject(RuleDialogStore).request();
    expect(request).toMatchObject({ transactionId: null, entry: null });
    expect(request?.form?.amountA).toBe('18,50');
  });

  it('sem nome em maiúsculas para padronizar, a faixa do Padronizar nomes não aparece', async () => {
    await open();
    expect(el.querySelector('.standardize')).toBeNull();
  });

  it('com nomes em maiúsculas, mostra a prévia e grava numa alteração só', async () => {
    proposals = [
      { payeeId: 7, from: 'PADARIA DO ZE', to: 'Padaria do Ze' },
      { payeeId: 8, from: 'MERCADO BOM PRECO', to: 'Mercado Bom Preco' },
    ];
    await open();
    const banner = el.querySelector<HTMLElement>('.standardize')!;
    expect(banner.textContent).toContain('2 favorecidos estão com o nome em maiúsculas');
    expect(banner.querySelector('.standardize-list')).toBeNull();

    click(button(banner, 'Ver como ficaria'));
    const rows = [...el.querySelectorAll('.standardize-list li')].map((li) => li.textContent!.replace(/\s+/g, ' ').trim());
    expect(rows).toEqual(['PADARIA DO ZE→Padaria do Ze', 'MERCADO BOM PRECO→Mercado Bom Preco']);

    click(button(banner, 'Padronizar estes 2 nomes'));
    const post = http.expectOne((r) => r.method === 'POST' && r.url === '/api/payees/standardize');
    post.flush({ count: 2, changeSetId: 9 });
    proposals = [];
    answer();
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(el.querySelector('.standardize')).toBeNull();
  });

  it('a faixa do Padronizar só fala do nome em maiúsculas do banco', async () => {
    proposals = [
      { payeeId: 7, from: 'PADARIA DO ZE', to: 'Padaria do Ze' },
      { payeeId: 8, from: 'MERCADO BOM PRECO', to: 'Mercado Bom Preco' },
    ];
    await open();
    const banner = el.querySelector<HTMLElement>('.standardize')!;
    expect(banner.textContent).not.toContain('CNPJ');
    click(button(banner, 'Ver como ficaria'));
    const rows = [...el.querySelectorAll('.standardize-list li')].map((li) => li.textContent!.replace(/\s+/g, ' ').trim());
    expect(rows).toEqual(['PADARIA DO ZE→Padaria do Ze', 'MERCADO BOM PRECO→Mercado Bom Preco']);
  });

  it('a ficha da empresa só aparece com a resposta do CNPJ, com o CNPJ mascarado', async () => {
    payees = [
      {
        ...PAYEES[0],
        nameSource: 'COMPANY',
        company: { cnpj: '12345678000190', legalName: 'Aurora Comércio Ltda', tradeName: 'Aurora', activity: 'Restaurantes e similares' },
      },
      ...PAYEES.slice(1),
    ];
    await open();
    const opened = toggle('Aurora');
    const card = opened.querySelector<HTMLElement>('.company')!;
    expect(card.textContent).toContain('Aurora Comércio Ltda');
    expect(card.textContent).toContain('Restaurantes e similares');
    expect(card.textContent).toContain('CNPJ 12.345.678/0001-90');
    expect(toggle('Primor').querySelector('.company')).toBeNull();
  });

  it('diz de onde vem o nome mostrado', async () => {
    payees = [
      { ...PAYEES[0], nameSource: 'COMPANY' },
      { ...PAYEES[1], nameSource: 'REPORTED' },
      { ...PAYEES[2], nameSource: 'NICKNAME', nickname: 'Meu nome' },
      ...PAYEES.slice(3),
    ];
    await open();
    expect(toggle('Aurora').querySelector('.name-origin')?.textContent).toBe('Hoje: o nome fantasia do CNPJ. Escreva para dar outro.');
    expect(toggle('Primor').querySelector('.name-origin')?.textContent).toBe('Hoje: o nome que o banco manda.');
    expect(toggle('Estrela Centro').querySelector('.name-origin')).toBeNull();
  });

  it('mostra cada nome e documento com a contagem, o CNPJ com máscara', async () => {
    payees = [
      {
        ...PAYEES[0],
        identifiers: [
          { kind: 'DOCUMENT', value: '12345678000190', transactionCount: 5 },
          { kind: 'NAME', value: 'AURORA', transactionCount: 1 },
        ],
      },
      ...PAYEES.slice(1),
    ];
    await open();
    const rows = [...toggle('Aurora').querySelectorAll('.aliases .alias')].map((r) => r.textContent!.replace(/\s+/g, ' ').trim());
    expect(rows[0]).toContain('12.345.678/0001-90');
    expect(rows[0]).toContain('5 transações');
    expect(rows[1]).toContain('AURORA');
    expect(rows[1]).toContain('1 transação');
  });

  it('se o Padronizar nomes falha, o aviso mostra o erro e mantém a lista', async () => {
    proposals = [{ payeeId: 7, from: 'PADARIA DO ZE', to: 'Padaria do Ze' }];
    await open();
    const banner = el.querySelector<HTMLElement>('.standardize')!;
    click(button(banner, 'Ver como ficaria'));

    click(button(banner, 'Padronizar este nome'));
    http
      .expectOne((r) => r.method === 'POST' && r.url === '/api/payees/standardize')
      .flush({ code: 'INVALID', message: 'Não deu' }, { status: 400, statusText: 'Bad Request' });
    harness.detectChanges();

    expect(banner.querySelector('.alert-error')!.textContent).toContain('Não deu');
    expect(banner.querySelector('.standardize-list')).not.toBeNull();
  });

  it('uma linha por favorecido, com as etiquetas, para onde as regras levam e quantas transações', async () => {
    await open();
    const aurora = item('Aurora');
    expect(aurora.textContent).not.toContain('AURORA VILANOVA');
    expect(aurora.textContent).toContain('2 regras');
    expect(aurora.textContent).toContain('Sem uso');
    expect(aurora.textContent).toContain('Restaurantes');
    expect(aurora.textContent).toContain('12 transações');
    expect(item('Primor').textContent).toContain('Juntar?');
    expect(item('PIX MARKETPLACE').textContent).toContain('Sem regra');
  });

  it('as regras sem favorecido ficam em "Regras gerais", no topo', async () => {
    await open();
    expect(items()[0].textContent).toContain('Regras gerais');
    expect(items()[0].textContent).toContain('2 regras');

    const general = toggle('Regras gerais');
    const rules = [...general.querySelectorAll('app-rule-list .label')].map((l) => l.textContent!);
    expect(rules.length).toBe(2);
    expect(rules[0]).toContain('UBER');
    expect(rules[1]).toContain('IFOOD');
  });

  it('o favorecido aberto mostra as regras dele em QUANDO … ENTÃO …, na ordem em que valem', async () => {
    await open();
    const aurora = toggle('Aurora');
    const rules = [...aurora.querySelectorAll('app-rule-list .label')].map((l) => l.textContent!.replace(/\s+/g, ' ').trim());
    expect(rules).toEqual([
      'QUANDO Favorecido é Aurora · valor é igual a 55,00 ENTÃO Restaurantes',
      'QUANDO Favorecido é Aurora · descrição contém JANTAR ENTÃO Restaurantes',
    ]);
    expect(aurora.querySelector('app-rule-list')!.textContent).toContain('Sem uso');
  });

  it('o favorecido aberto diz desde quando o cadastro vale; o nome sem cadastro, não (ADR-0033, item 3)', async () => {
    await open();
    const aurora = toggle('Aurora');
    expect(aurora.querySelector('.payee-stamp')?.textContent?.trim()).toBe('Cadastro desde 01/10/26 · mudou em 05/10/26.');
    const pix = toggle('PIX MARKETPLACE');
    expect(pix.querySelector('.payee-stamp')).toBeNull();
  });

  it('chegando com ?favorecido=, abre o favorecido', async () => {
    await open('/aprendido?favorecido=8');
    expect(item('Primor').classList).toContain('active');
    expect(panel().textContent).toContain('Favorecido é Primor');
  });

  describe('com mais de 50 favorecidos', () => {
    beforeEach(() => {
      payees = Array.from({ length: 120 }, (_, i) => payee({ id: 100 + i, name: `Loja ${String(i + 1).padStart(3, '0')}` }));
    });
    afterEach(() => {
      payees = PAYEES;
    });

    it('mostra 50 por página, com o total e a paginação', async () => {
      await open();
      // 50 favorecidos e, só na primeira página, a linha das regras gerais
      expect(items().length).toBe(51);
      expect(el.querySelector('.total')!.textContent).toContain('120 favorecidos');
      expect([...el.querySelectorAll('app-pagination button')].map((b) => b.textContent!.trim())).toEqual(['‹', '1', '2', '3', '›']);
    });

    it('a página vem da URL e a última tem o resto', async () => {
      await open('/aprendido?pagina=3');
      expect(items().length).toBe(20);
      expect(items()[0].textContent).toContain('Loja 101');
    });

    it('chegando com ?favorecido= de quem está na segunda página, cai nela e o abre', async () => {
      await open('/aprendido?favorecido=160');
      harness.detectChanges();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(items().length).toBe(50);
      expect(item('Loja 061').classList).toContain('active');
    });

    it('chegando com ?favorecido=, trocar de página (↑ ou a paginação) não volta para ele', async () => {
      await open('/aprendido?favorecido=150');
      harness.detectChanges();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(item('Loja 051').classList).toContain('active');

      click(button(el.querySelector('app-pagination')!, '3'));
      await harness.fixture.whenStable();
      answer();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(TestBed.inject(Router).url).toContain('pagina=3');
      // o aberto era da página que saiu: o painel fecha
      expect(panel()).toBeNull();
    });

    it('buscar volta para a primeira página', async () => {
      await open('/aprendido?pagina=2');
      const input = el.querySelector<HTMLInputElement>('app-search-field input')!;
      input.value = 'Loja 1';
      input.dispatchEvent(new Event('input'));
      harness.detectChanges();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(TestBed.inject(Router).url).not.toContain('pagina');
    });
  });

  it('o favorecido aberto liga às transações dele', async () => {
    await open();
    const aurora = toggle('Aurora');
    const link = aurora.querySelector<HTMLAnchorElement>('a[href^="/transacoes"]')!;

    expect(link.getAttribute('href')).toMatch(/^\/transacoes\?favorecido=\d+$/);
    expect(link.textContent).toMatch(/Ver (a transação|as \d+ transações)/);
  });

  it('o favorecido abre no painel lateral: a lista fica, outra linha troca o aberto e o Esc fecha', async () => {
    await open();
    const rows = items().length;
    toggle('Aurora');
    expect(items().length).toBe(rows);
    expect(panel().querySelector('h2')!.textContent).toBe('Aurora');

    toggle('Primor');
    expect(item('Primor').classList).toContain('active');
    expect(item('Aurora').classList).not.toContain('active');
    expect(panel().querySelector('h2')!.textContent).toBe('Primor');

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    harness.detectChanges();
    expect(el.querySelector('app-side-panel')).toBeNull();
    expect(item('Primor').classList).not.toContain('active');
  });

  it('um painel por vez: abrir outro painel fecha o favorecido; sair da tela libera o painel (#476)', async () => {
    const panels = TestBed.inject(SidePanels);
    await open();
    toggle('Aurora');
    let other = false;
    const update = { hide: () => (other = false) };
    panels.open(update, () => (other = true));
    harness.detectChanges();
    expect(other).toBe(true);
    expect(el.querySelector('app-side-panel')).toBeNull();
    expect(item('Aurora').classList).not.toContain('active');

    toggle('Aurora');
    expect(other).toBe(false);
    harness.fixture.destroy();
    expect(panels.current()).toBeNull();
  });

  describe('com o apelido alterado e não salvo (#488)', () => {
    const opened = () => panel().querySelector('h2')!.textContent;
    const note = () => panel().querySelector('.switch-note')?.textContent ?? null;
    const nickname = () => panel().querySelector<HTMLInputElement>('.field input.input')!;

    function type(text: string): void {
      nickname().value = text;
      nickname().dispatchEvent(new Event('input'));
      harness.detectChanges();
    }

    it('↓ pergunta antes; "Continuar editando" fica com o apelido e "Descartar" segue', async () => {
      await open();
      toggle('Aurora');
      type('Aurora Vilanova');

      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true, cancelable: true }));
      harness.detectChanges();
      expect(opened()).toBe('Aurora');
      expect(note()).toContain('alterações não salvas neste favorecido');

      click(button(panel(), 'Continuar editando'));
      expect(opened()).toBe('Aurora');
      expect(note()).toBeNull();
      expect(nickname().value).toBe('Aurora Vilanova');

      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true, cancelable: true }));
      harness.detectChanges();
      click(button(panel(), 'Descartar'));
      expect(opened()).toBe('Primor');
      expect(item('Primor').classList).toContain('active');
      expect(note()).toBeNull();
    });

    it('o clique em outra linha pergunta; "Salvar e ir" salva o apelido e abre a outra', async () => {
      await open();
      toggle('Aurora');
      type('Aurora Vilanova');

      click(item('Feira'));
      expect(opened()).toBe('Aurora');
      expect(note()).toContain('alterações não salvas');

      click(button(panel(), 'Salvar e ir'));
      const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/payees/7');
      expect(req.request.body).toEqual({ nickname: 'Aurora Vilanova' });
      req.flush({ payee: { id: 7 }, changeSetId: 9 });
      answer();
      harness.detectChanges();
      expect(opened()).toBe('Feira');
      expect(note()).toBeNull();
    });

    it('abrir outro painel (a atualização) pergunta antes; "Descartar" abre o outro', async () => {
      const panels = TestBed.inject(SidePanels);
      await open();
      toggle('Aurora');
      type('Aurora Vilanova');
      let other = false;
      panels.open({ hide: () => (other = false) }, () => (other = true));
      harness.detectChanges();
      expect(other).toBe(false);
      expect(opened()).toBe('Aurora');
      expect(note()).toContain('alterações não salvas');

      click(button(panel(), 'Descartar'));
      expect(other).toBe(true);
      expect(el.querySelector('app-side-panel')).toBeNull();
    });

    it('sem alteração (ou com o apelido de volta ao gravado), troca sem perguntar', async () => {
      await open();
      toggle('Aurora');
      type('Aurora Vilanova');
      type('');
      click(item('Primor'));
      expect(opened()).toBe('Primor');
      expect(note()).toBeNull();
    });
  });

  describe('↑ e ↓ com o painel aberto (#472)', () => {
    const key = (k: string, init: KeyboardEventInit = {}, target: EventTarget = document) => {
      target.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true, cancelable: true, ...init }));
      harness.detectChanges();
    };
    const opened = () => panel().querySelector('h2')!.textContent;
    const position = () => panel().querySelector('.position')!.textContent!.trim();

    it('trocam na ordem da lista, com as regras gerais como a primeira linha, e param nas pontas', async () => {
      await open();
      toggle('Aurora');
      expect(position()).toBe('2 de 6');

      key('ArrowDown');
      expect(opened()).toBe('Primor');
      expect(item('Primor').classList).toContain('active');
      expect(position()).toBe('3 de 6');

      key('ArrowUp');
      key('ArrowUp');
      expect(opened()).toBe('Regras gerais');
      expect(position()).toBe('1 de 6');
      key('ArrowUp');
      expect(opened()).toBe('Regras gerais');

      key('ArrowDown');
      expect(opened()).toBe('Aurora');
      toggle('Feira');
      key('ArrowDown');
      expect(opened()).toBe('Feira');
      expect(panel().querySelector<HTMLButtonElement>('button[aria-label="Próximo favorecido"]')!.disabled).toBe(true);
    });

    it('os botões ↑ ↓ do cabeçalho trocam também', async () => {
      await open();
      toggle('Aurora');
      click(panel().querySelector<HTMLButtonElement>('button[aria-label="Próximo favorecido"]')!);
      expect(opened()).toBe('Primor');
      click(panel().querySelector<HTMLButtonElement>('button[aria-label="Favorecido anterior"]')!);
      expect(opened()).toBe('Aurora');
    });

    it('seguem a lista filtrada', async () => {
      await open();
      click(button(el.querySelector('app-chips')!, 'Com regra'));
      await settle();
      toggle('Estrela Centro');
      key('ArrowDown');
      // o PIX MARKETPLACE, sem regra, ficou de fora
      expect(opened()).toBe('Feira');
    });

    it('não trocam digitando, com modificador nem com o menu ⋯ aberto', async () => {
      await open();
      const aurora = toggle('Aurora');
      key('ArrowDown', {}, aurora.querySelector('input')!);
      key('ArrowDown', { altKey: true });
      key('ArrowDown', { ctrlKey: true });
      key('ArrowDown', { shiftKey: true });
      expect(opened()).toBe('Aurora');

      click(aurora.querySelector<HTMLButtonElement>('button[aria-label="Mais sobre AURORA"]')!);
      key('ArrowDown');
      expect(opened()).toBe('Aurora');
    });

    it('só percorrem a página aberta: do último da primeira, ↓ não passa de página', async () => {
      payees = Array.from({ length: 120 }, (_, i) => payee({ id: 100 + i, name: `Loja ${String(i + 1).padStart(3, '0')}` }));
      try {
        await open();
        toggle('Loja 050');
        key('ArrowDown');
        await settle();
        expect(TestBed.inject(Router).url).not.toContain('pagina');
        expect(opened()).toBe('Loja 050');
        expect(position()).toBe('51 de 51');
      } finally {
        payees = PAYEES;
      }
    });
  });

  it('o link leva a todas as regras, na ordem em que valem', async () => {
    await open();
    const link = el.querySelector<HTMLAnchorElement>('a[href="/aprendido/regras"]')!;
    expect(link.textContent).toContain('Todas as regras');
  });

  it('os filtros: Sem regra deixa de fora quem tem', async () => {
    await open();
    click(button(el.querySelector('app-chips')!, 'Sem regra'));
    await settle();
    const names = items().map((i) => i.querySelector('.name')!.textContent);
    expect(names).toEqual(['PIX MARKETPLACE']);
  });

  it('salva só o nome (sem conta própria no favorecido nem caixinha de "sou eu")', async () => {
    await open();
    const aurora = toggle('Aurora');
    const name = aurora.querySelector<HTMLInputElement>('.field input.input')!;
    name.value = 'Aurora Vilanova';
    name.dispatchEvent(new Event('input'));
    expect(aurora.querySelector('input[type=checkbox]')).toBeNull();
    expect(aurora.textContent).not.toContain('Sou eu');
    harness.detectChanges();
    click(button(aurora, 'Salvar'));

    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/payees/7');
    expect(req.request.body).toEqual({ nickname: 'Aurora Vilanova' });
    req.flush({ payee: { id: 7 }, changeSetId: 9 });
  });

  it('o nome sem cadastro é cadastrado antes de salvar', async () => {
    await open();
    const pix = toggle('PIX MARKETPLACE');
    const name = pix.querySelector<HTMLInputElement>('.field input.input')!;
    name.value = 'Marketplace';
    name.dispatchEvent(new Event('input'));
    harness.detectChanges();
    click(button(pix, 'Salvar'));

    const create = http.expectOne((r) => r.method === 'POST' && r.url === '/api/payees');
    expect(create.request.body).toEqual({ name: 'PIX MARKETPLACE' });
    create.flush({ payee: { id: 20 }, changeSetId: 10 });
    http.expectOne((r) => r.method === 'PUT' && r.url === '/api/payees/20').flush({ payee: { id: 20 }, changeSetId: 11 });
  });

  it('o nome sem cadastro que foi cadastrado mas não salvou continua aberto, com o erro', async () => {
    await open();
    const pix = toggle('PIX MARKETPLACE');
    const name = pix.querySelector<HTMLInputElement>('.field input.input')!;
    name.value = 'Marketplace';
    name.dispatchEvent(new Event('input'));
    harness.detectChanges();
    click(button(pix, 'Salvar'));

    http.expectOne((r) => r.method === 'POST' && r.url === '/api/payees').flush({ payee: { id: 20 }, changeSetId: 10 });
    http
      .expectOne((r) => r.method === 'PUT' && r.url === '/api/payees/20')
      .flush({ code: 'INVALID', message: 'Não deu' }, { status: 400, statusText: 'Bad Request' });
    // a lista volta com o nome já cadastrado
    const registered = PAYEES.map((p) => (p.id === null ? { ...p, id: 20 } : p));
    payees = registered;
    answer();
    harness.detectChanges();

    expect(item('PIX MARKETPLACE').classList).toContain('active');
    expect(panel().querySelector('.alert-error')!.textContent).toContain('Não deu');
    payees = PAYEES;
  });

  it('clicar numa regra do favorecido abre o diálogo de regra, sem expandir a linha', async () => {
    await open();
    const aurora = toggle('Aurora');
    click(aurora.querySelector<HTMLButtonElement>('app-rule-list .what')!);
    harness.detectChanges();

    expect(aurora.querySelector('app-rule-editor')).toBeNull();
    const request = TestBed.inject(RuleDialogStore).request();
    expect(request).toMatchObject({ transactionId: null, form: null });
    expect(request?.entry?.rule.id).toBe(2);
    request?.reload?.();
    answer();
    const toggles = [...aurora.querySelectorAll<HTMLButtonElement>('app-rule-list .row-actions .link-btn')];
    expect(toggles.some((b) => b.disabled)).toBe(false);
  });

  it('diz o motivo da sugestão de juntar e compara os dois', async () => {
    await open();
    const primor = toggle('Primor');
    expect(primor.textContent).toContain('Nome cortado pelo banco');
    expect(primor.textContent).not.toContain('Mesma empresa');
    const estrela = toggle('Estrela Centro');
    expect(estrela.textContent).toContain('Pode ser o mesmo');
    expect(estrela.textContent).toContain('Mesma empresa pelo CNPJ (outra filial)');
    const compare = estrela.querySelector('.merge-compare')!.textContent!.replace(/\s+/g, ' ');
    expect(compare).toContain('Padaria Estrela');
    expect(compare).toContain('12.345.678/0002-70');
    expect(compare).toContain('03/08/26 a 09/10/26');
  });

  it('"São diferentes" chama a dispensa e a sugestão some quando a lista recarrega', async () => {
    await open();
    const estrela = toggle('Estrela Centro');
    click(button(estrela, 'São diferentes'));
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/payees/merge-suggestions/dismissed');
    expect(req.request.body).toEqual({ signature: 'MERGE:11' });
    req.flush(null);
    payees = PAYEES.map((p) => (p.id === 10 ? { ...p, mergeSuggestions: [] } : p));
    answer();
    await harness.fixture.whenStable();
    harness.detectChanges();

    expect(item('Estrela Centro').classList).toContain('active');
    expect(el.querySelector('.merges')).toBeNull();
  });

  it('junta a sugestão com "Juntar os dois"', async () => {
    await open();
    const primor = toggle('Primor');
    click(button(primor, 'Juntar os dois'));
    const merge = http.expectOne((r) => r.method === 'POST' && r.url === '/api/payees/8/merge');
    expect(merge.request.body).toEqual({ name: 'PRIMOR LTDA' });
    merge.flush({ payee: { id: 8 }, changeSetId: 12 });
    answer();
  });

  it('"Não é este favorecido…" abre a confirmação com a contagem e só separa depois do botão', async () => {
    await open();
    const aurora = toggle('Aurora');
    click(aurora.querySelector<HTMLButtonElement>('button[aria-label="Mais sobre AURORA"]')!);
    harness.detectChanges();
    click(button(el, 'Não é este favorecido…'));
    harness.detectChanges();

    const confirm = aurora.querySelector<HTMLElement>('.confirm')!;
    expect(confirm.textContent).toContain('Tirar AURORA deste favorecido?');
    expect(confirm.textContent).toContain('As 8 de hoje ficam como estão.');
    http.expectNone((r) => r.url === '/api/payees/7/separate');

    click(button(confirm, 'Cancelar'));
    harness.detectChanges();
    expect(aurora.querySelector('.confirm')).toBeNull();
    http.expectNone((r) => r.url === '/api/payees/7/separate');

    click(aurora.querySelector<HTMLButtonElement>('button[aria-label="Mais sobre AURORA"]')!);
    harness.detectChanges();
    click(button(el, 'Não é este favorecido…'));
    harness.detectChanges();
    click(button(aurora.querySelector<HTMLElement>('.confirm')!, 'Não é este favorecido'));
    const separate = http.expectOne((r) => r.method === 'POST' && r.url === '/api/payees/7/separate');
    expect(separate.request.body).toEqual({ kind: 'NAME', value: 'AURORA' });
    separate.flush({ payee: { id: 7 }, changeSetId: 13 });
  });

  it('liga e desliga uma regra do favorecido sem fechar o favorecido', async () => {
    await open();
    const aurora = toggle('Aurora');
    click(button(aurora.querySelector('app-rule-list')!, 'Desligar'));
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/2');
    expect(req.request.body.enabled).toBe(false);
    req.flush({ rule: rule(2, 7, { enabled: false }), changeSetId: 14 });
    answer();
    harness.detectChanges();
    expect(item('Aurora').classList).toContain('active');
  });

  it('subir uma regra do favorecido a põe antes da anterior dele, na ordem global', async () => {
    await open();
    const aurora = toggle('Aurora');
    const ups = aurora.querySelectorAll<HTMLButtonElement>('app-rule-list button[title="Subir"]');
    click(ups[1]);
    const req = http.expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/5/move');
    expect(req.request.body).toEqual({ delta: -1, scope: 'PAYEE' });
    req.flush({ changeSetId: 15 });
  });

  it('"+ Nova regra para …" abre o diálogo de regra já com o favorecido na condição', async () => {
    await open();
    const aurora = toggle('Aurora');
    click(button(aurora, '+ Nova regra para Aurora'));
    harness.detectChanges();

    expect(aurora.querySelector('app-rule-editor')).toBeNull();
    const request = TestBed.inject(RuleDialogStore).request();
    expect(request).toMatchObject({ transactionId: null, entry: null });
    expect(request?.form).toMatchObject({ payeeOp: 'payee', payeeId: 7 });
  });
});
