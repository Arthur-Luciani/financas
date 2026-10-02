import { Component, Injectable, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, formatMoneyRaw, maskAmounts, parseMoney } from '../shared/format';
import { KIND_LABELS, MAX_TITLE_LENGTH, RuleCondition, Transaction, TransactionApi } from './transaction-api';
import { CAUSE_LABELS, Decision, HistoryApi, TransactionEntry, formatDateTime } from '../history/history-api';
import { UndoService } from '../history/undo';
import { autoExplanation, classify } from './transaction-view';
import { CategoryPicker } from './category-picker';
import { Money } from '../shared/ui/money';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Tip } from '../shared/ui/tip';
import { Skeleton } from '../shared/ui/skeleton';

/** Abre a sidebar de correcao de qualquer tela (Mes, Transacoes). */
@Injectable({ providedIn: 'root' })
export class TransactionDrawerStore {
  readonly transaction = signal<Transaction | null>(null);

  open(t: Transaction): void {
    this.transaction.set(t);
  }

  close(): void {
    this.transaction.set(null);
  }
}

/** A condicao de valor da regra: nenhuma, igual, entre, ate ou acima de. */
type AmountOp = 'none' | 'eq' | 'between' | 'max' | 'min';

interface Draft {
  /** o que esta no campo Nome (comeca com o nome atual) */
  name: string;
  /** categoria final (topo = "Geral", ou subcategoria) */
  categoryId: number | null;
  extraordinary: boolean;
  /** so esta transacao, ou regra do favorecido (com ou sem condicao) */
  mode: 'only' | 'rule';
  amountOp: AmountOp;
  /** valores como digitados ("55,00"); `amountB` so no "entre" */
  amountA: string;
  amountB: string;
  /** a regra so vale para a descricao do extrato desta transacao ("PIX ENVIADO") */
  withDescription: boolean;
}

export const AMOUNT_OPS: { op: AmountOp; label: string }[] = [
  { op: 'eq', label: 'é igual a' },
  { op: 'between', label: 'entre' },
  { op: 'max', label: 'até' },
  { op: 'min', label: 'a partir de' },
];

/**
 * Sidebar de correcao (prototipo-3, v2 enxuta). Abas Transacao, Extrato original e
 * Historico. Na Transacao: nome (campo visivel), categoria (seletor com busca) e a regra:
 * "So esta" ou "Regra". A regra e sempre do favorecido da transacao, fixo; sem condicao
 * vira o padrao do favorecido (apelido e categoria padrao), com condicao de valor ou de
 * descricao vira uma regra do cadastro (ADR-0008) — se a transacao ja segue uma, edita a
 * mesma. O ENTAO espelha nome e categoria escolhidos no topo e a sidebar mostra quantas
 * transacoes a regra muda. Entradas e estornos que o sistema categorizou sozinho so
 * aceitam nome. Tudo cabe na altura da tela, sem rolar. Montada uma vez na casca do app.
 */
@Component({
  selector: 'app-transaction-drawer',
  imports: [CategoryPicker, RouterLink, Segmented, Tip, Money, Skeleton],
  templateUrl: './transaction-drawer.html',
  styleUrl: './transaction-drawer.css',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class TransactionDrawer {
  private readonly api = inject(TransactionApi);
  private readonly overview = inject(OverviewStore);
  private readonly undoService = inject(UndoService);
  private readonly history = inject(HistoryApi);
  protected readonly drawer = inject(TransactionDrawerStore);
  protected readonly categories = inject(CategoryStore);

  private readonly picker = viewChild(CategoryPicker);

  protected readonly draft = signal<Draft | null>(null);
  /** o modo com que a sidebar abriu: mudar de modo ja e uma mudanca */
  private readonly initialMode = signal<'only' | 'rule'>('only');
  /** quantas transacoes a regra muda, com a condicao atual (null enquanto carrega) */
  protected readonly scopeCount = signal<number | null>(null);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly tab = signal<'main' | 'raw' | 'hist'>('main');
  /** A linha do tempo (null enquanto carrega). */
  protected readonly entries = signal<TransactionEntry[] | null>(null);

  protected readonly current = this.drawer.transaction;
  protected readonly amountOps = AMOUNT_OPS;
  protected readonly kindLabels = KIND_LABELS;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly brl = formatBrl;
  protected readonly dayMonth = formatDayMonth;
  protected readonly causeLabels = CAUSE_LABELS;
  protected readonly when = formatDateTime;
  protected readonly mask = maskAmounts;

  /** O sistema decidiu sozinho (entrada, estorno): so o nome se corrige. */
  protected readonly infoOnly = computed(() => this.current()?.categorySource === 'AUTO');
  protected readonly explanation = computed(() => {
    const t = this.current();
    // a faixa ja diz "Entrada"; a explicacao nao repete
    return t ? autoExplanation(classify(t, this.categories.get(t.categoryId))).replace(/^Entrada\. /, '') : '';
  });
  protected readonly autoLabel = computed(() => {
    const t = this.current();
    return t && t.amount < 0 ? 'Estorno' : 'Entrada';
  });

  /** A transacao segue uma regra ou o padrao do favorecido. */
  protected readonly followsRule = computed(() => {
    const t = this.current();
    return !!t && (!!t.matchedRule || t.categorySource === 'RULE' || t.nameSource === 'RULE');
  });

  /** "Só esta | Regra" ("Criar regra" quando a transacao ainda nao segue nenhuma). */
  protected readonly modeOptions = computed<SegmentOption<'only' | 'rule'>[]>(() => [
    { id: 'only', label: 'Só esta' },
    { id: 'rule', label: this.followsRule() ? 'Regra' : 'Criar regra' },
  ]);

  /** "agosto/2026", o mes do extrato da transacao. */
  protected readonly statementMonth = computed(() => {
    const t = this.current();
    if (!t) {
      return '';
    }
    const [year, month] = t.date.split('-').map(Number);
    return `${MONTHS[month - 1]}/${year}`;
  });

  /** A condicao da regra, ja entendida; null fora do modo regra. */
  protected readonly condition = computed<RuleCondition | null>(() => {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || d.mode !== 'rule') {
      return null;
    }
    const a = d.amountOp === 'none' ? null : parseMoney(d.amountA);
    const b = d.amountOp === 'between' ? parseMoney(d.amountB) : null;
    const [amountMin, amountMax] =
      d.amountOp === 'eq' ? [a, a] : d.amountOp === 'between' ? [a, b] : d.amountOp === 'max' ? [null, a] : [a, null];
    return { amountMin, amountMax, description: d.withDescription ? t.description : null };
  });

  protected readonly hasCondition = computed(() => {
    const c = this.condition();
    return !!c && (c.amountMin !== null || c.amountMax !== null || c.description !== null);
  });

  /** O que ha de errado na condicao digitada; null se esta boa. */
  protected readonly conditionError = computed(() => {
    const t = this.current();
    const c = this.condition();
    const d = this.draft();
    if (!t || !c || !d) {
      return null;
    }
    if (Number.isNaN(c.amountMin) || Number.isNaN(c.amountMax)) {
      return 'Não entendi o valor. Use algo como 55 ou 1.234,50.';
    }
    if (d.amountOp !== 'none' && c.amountMin === null && c.amountMax === null) {
      return 'Falta o valor.';
    }
    if (d.amountOp === 'between' && (c.amountMin === null || c.amountMax === null)) {
      return 'Falta um dos valores.';
    }
    if (c.amountMin !== null && c.amountMax !== null && c.amountMin > c.amountMax) {
      return 'O primeiro valor é maior que o segundo.';
    }
    const value = Math.abs(t.amount);
    if ((c.amountMin !== null && value < c.amountMin) || (c.amountMax !== null && value > c.amountMax)) {
      return `A condição não inclui esta transação (${formatBrl(value)}).`;
    }
    return null;
  });

  /** O nome que a regra da: o do campo, se nao for o do favorecido. */
  protected readonly ruleTitle = computed(() => {
    const t = this.current();
    const d = this.draft();
    if (!t || !d) {
      return null;
    }
    const name = d.name.trim();
    return name && name !== t.payeeName && name !== t.originalName ? name : null;
  });

  /** A categoria que a regra da (nenhuma nas entradas automaticas). */
  protected readonly ruleCategory = computed(() => (this.infoOnly() ? null : (this.draft()?.categoryId ?? null)));

  /** Por que a regra nao pode ser salva assim; null se pode. */
  protected readonly ruleProblem = computed(() => {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || d.mode !== 'rule') {
      return null;
    }
    if (this.conditionError()) {
      return this.conditionError();
    }
    if (!this.hasCondition()) {
      if (t.genericPayee && !this.infoOnly()) {
        return `${t.originalName} é genérico: acrescente uma condição.`;
      }
      return null;
    }
    if (this.ruleTitle() === null && this.ruleCategory() === null) {
      return this.infoOnly() ? 'Dê um nome para a regra.' : 'Escolha uma categoria ou dê um nome.';
    }
    return null;
  });

  /** A transacao segue uma regra com condicao e nao pode ficar sem nenhuma. */
  protected readonly keepsCondition = computed(() => !!this.current()?.matchedRule);

  protected readonly nameChanged = computed(() => {
    const t = this.current();
    const d = this.draft();
    return !!t && !!d && d.name.trim() !== t.name;
  });

  /** Algo mudou desde que abriu? Sem mudanca, o botao diz "Nada mudou". */
  protected readonly dirty = computed(() => {
    const t = this.current();
    const d = this.draft();
    if (!t || !d) {
      return false;
    }
    if (this.nameChanged() || d.categoryId !== t.categoryId || d.extraordinary !== t.extraordinary) {
      return true;
    }
    if (d.mode !== this.initialMode()) {
      return true;
    }
    // a condicao, pelos valores ("55" e "55,00" sao o mesmo), contra a da regra seguida
    const c = this.condition();
    if (c) {
      const r = t.matchedRule;
      return c.amountMin !== (r?.amountMin ?? null) || c.amountMax !== (r?.amountMax ?? null) || c.description !== (r?.description ?? null);
    }
    return false;
  });

  protected readonly canSave = computed(() => this.dirty() && !this.ruleProblem() && !this.saving());

  /** O rotulo do botao principal. */
  protected readonly saveLabel = computed(() => {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || !this.dirty()) {
      return 'Nada mudou';
    }
    if (d.mode === 'only') {
      return this.infoOnly() ? 'Salvar nome' : 'Salvar';
    }
    const existing = this.hasCondition() ? !!t.matchedRule : t.categorySource === 'RULE' && !t.matchedRule;
    return existing ? 'Salvar regra' : 'Criar regra';
  });

  /** O cabecalho da caixa da regra. */
  protected readonly ruleHeading = computed(() => {
    const t = this.current();
    if (!t) {
      return '';
    }
    if (!this.hasCondition()) {
      return 'Padrão do favorecido — vale para todas as transações dele';
    }
    return t.matchedRule ? 'A regra que esta transação segue' : 'Nova regra — vale para esta e para as próximas';
  });

  constructor() {
    this.categories.ensureLoaded();
    // cada transacao aberta comeca um rascunho novo e busca o historico (o numero da aba)
    effect((onCleanup) => {
      const t = this.current();
      if (!t) {
        return;
      }
      untracked(() => this.startDraft(t));
      const sub = this.history.ofTransaction(t.id).subscribe((list) => this.entries.set(list));
      onCleanup(() => sub.unsubscribe());
    });
    // quantas a regra muda acompanha a condicao digitada
    effect((onCleanup) => {
      const t = this.current();
      const c = this.condition();
      const has = this.hasCondition();
      this.scopeCount.set(null);
      if (!t || !c || !t.counterpartyKey || this.conditionError()) {
        return;
      }
      const sub = this.api.ruleScope(t.id, has ? c : undefined).subscribe((r) => this.scopeCount.set(r.count));
      onCleanup(() => sub.unsubscribe());
    });
  }

  /** Esc fecha a lista de categorias antes da sidebar; `/` abre a lista; 1–9, 0, - escolhem. */
  protected onKey(e: KeyboardEvent): void {
    if (!this.current()) {
      return;
    }
    const picker = this.picker();
    if (e.key === 'Escape') {
      if (picker?.opened()) {
        picker.close();
      } else {
        this.close();
      }
      return;
    }
    const target = e.target as HTMLElement | null;
    const typing = !!target && (target.tagName === 'INPUT' || target.tagName === 'SELECT' || target.tagName === 'TEXTAREA');
    if (typing || e.ctrlKey || e.metaKey || e.altKey || this.tab() !== 'main' || this.infoOnly() || !picker) {
      return;
    }
    if (e.key === '/') {
      e.preventDefault();
      picker.open();
      return;
    }
    if (picker.opened()) {
      return;
    }
    const node = this.categories.tree().find((n) => n.key === e.key);
    if (node) {
      e.preventDefault();
      if (node.children.length > 0) {
        picker.open(node.category.id);
      } else {
        this.patch({ categoryId: node.category.id });
      }
    }
  }

  protected close(): void {
    if (this.current()) {
      this.drawer.close();
    }
  }

  /** Modo inicial: regra se a transacao ja segue o cadastro; condicoes da regra seguida. */
  private startDraft(t: Transaction): void {
    const mode = t.counterpartyKey && (this.followsRuleOf(t) || t.nameSource === 'NICKNAME') ? 'rule' : 'only';
    this.initialMode.set(mode);
    this.draft.set({
      name: t.name,
      categoryId: t.categoryId,
      extraordinary: t.extraordinary,
      mode,
      ...this.initialCondition(t),
    });
    this.error.set(null);
    this.scopeCount.set(null);
    this.entries.set(null);
    this.tab.set('main');
  }

  private followsRuleOf(t: Transaction): boolean {
    return !!t.matchedRule || t.categorySource === 'RULE' || t.nameSource === 'RULE';
  }

  /** A condicao da regra que a transacao segue (ou nenhuma, com o valor dela sugerido). */
  private initialCondition(t: Transaction): Pick<Draft, 'amountOp' | 'amountA' | 'amountB' | 'withDescription'> {
    const r = t.matchedRule;
    const value = formatMoneyRaw(t.amount);
    if (!r) {
      return { amountOp: 'none', amountA: value, amountB: value, withDescription: false };
    }
    const min = r.amountMin;
    const max = r.amountMax;
    const op: AmountOp =
      min !== null && max !== null ? (min === max ? 'eq' : 'between') : min !== null ? 'min' : max !== null ? 'max' : 'none';
    const a = op === 'max' ? max : min;
    return {
      amountOp: op,
      amountA: a === null ? value : formatMoneyRaw(a),
      amountB: max === null ? value : formatMoneyRaw(max),
      withDescription: r.description !== null,
    };
  }

  protected patch(change: Partial<Draft>): void {
    const d = this.draft();
    if (d) {
      this.draft.set({ ...d, ...change });
    }
  }

  /** Acrescenta a condicao de valor (comeca em "e igual a" o valor desta transacao). */
  protected addAmount(): void {
    const t = this.current();
    if (t) {
      this.patch({ amountOp: 'eq', amountA: formatMoneyRaw(t.amount), amountB: formatMoneyRaw(t.amount) });
    }
  }

  /** Pode tirar esta condicao? A regra que a transacao segue nao fica sem nenhuma. */
  protected canRemove(which: 'amount' | 'description'): boolean {
    const d = this.draft();
    if (!d || !this.keepsCondition()) {
      return true;
    }
    return which === 'amount' ? d.withDescription : d.amountOp !== 'none';
  }

  protected opLabel(op: AmountOp): string {
    return AMOUNT_OPS.find((o) => o.op === op)?.label ?? '';
  }

  protected countText(): string {
    const n = this.scopeCount();
    if (n === null) {
      return 'Calculando…';
    }
    return n === 1 ? 'Muda só esta transação' : `Muda ${n} transações`;
  }

  /** O que mudou numa linha do tempo: "Mercado → Lazer", "nome: Futebol", ... */
  protected changesOf(e: TransactionEntry): string[] {
    const b: Decision = e.before;
    const a: Decision = e.after;
    const out: string[] = [];
    if (b.categoryId !== a.categoryId) {
      out.push(`${this.categories.label(b.categoryId)} → ${this.categories.label(a.categoryId)}`);
    } else if (b.source !== a.source && a.source) {
      out.push(`passa a seguir ${a.source === 'RULE' ? 'o cadastro' : a.source === 'MANUAL' ? 'a escolha manual' : 'o sistema'}`);
    }
    if (b.title !== a.title) {
      out.push(a.title ? `nome: ${a.title}` : 'nome removido');
    }
    if (b.extraordinary !== a.extraordinary) {
      out.push(a.extraordinary ? 'marcada como extraordinária' : 'deixa de ser extraordinária');
    }
    if (b.note !== a.note) {
      out.push(a.note ? `anotação: ${a.note}` : 'anotação removida');
    }
    return out;
  }

  protected save(): void {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || !this.canSave()) {
      return;
    }
    if (d.mode === 'only' || !t.counterpartyKey) {
      this.saveOnly(t, d);
    } else if (this.hasCondition()) {
      this.saveRule(t, d);
    } else {
      this.savePayeeDefault(t, d);
    }
  }

  /**
   * So esta: o nome (se mudou, ou se vinha da regra) e a categoria (se mudou, ou se vinha
   * do cadastro) viram escolha manual desta transacao.
   */
  private saveOnly(t: Transaction, d: Draft): void {
    const name = d.name.trim();
    const withName = this.nameChanged() || t.nameSource === 'RULE';
    const withCategory =
      !this.infoOnly() &&
      d.categoryId !== null &&
      (d.categoryId !== t.categoryId || d.extraordinary !== t.extraordinary || t.categorySource === 'RULE');
    const categoryId = withCategory ? d.categoryId : null;
    this.saving.set(true);
    this.api
      .correct(t.id, { name: withName ? name : null, nameScope: 'ONLY_THIS', categoryId, extraordinary: d.extraordinary, updateRule: false })
      .subscribe({
        next: (r) => {
          const shown = withName ? name || t.originalName : t.name;
          const text = categoryId === null ? `Nome salvo: ${shown}` : `${shown} → ${this.categories.label(categoryId)}`;
          this.done(text, 'Só esta transação.', r.batchId);
        },
        error: (e: HttpErrorResponse) => this.fail(e),
      });
  }

  /** Regra sem condicao: apelido e categoria padrao do favorecido. */
  private savePayeeDefault(t: Transaction, d: Draft): void {
    const name = d.name.trim();
    const withName = name !== t.payeeName;
    const categoryId = this.ruleCategory();
    this.saving.set(true);
    this.api
      .correct(t.id, {
        name: withName ? name : null,
        nameScope: 'PAYEE',
        categoryId,
        extraordinary: d.extraordinary,
        updateRule: categoryId !== null,
      })
      .subscribe({
        next: (r) => {
          const shown = withName ? name || t.originalName : t.payeeName;
          const text = categoryId === null ? `Apelido salvo: ${shown}` : `Sempre: ${shown} → ${this.categories.label(categoryId)}`;
          this.done(text, this.changedText(r.changed), r.batchId);
        },
        error: (e: HttpErrorResponse) => this.fail(e),
      });
  }

  /** Regra com condicao: cria, ou edita a que a transacao segue (o backend decide). */
  private saveRule(t: Transaction, d: Draft): void {
    const c = this.condition();
    if (!c) {
      return;
    }
    const title = this.ruleTitle();
    const categoryId = this.ruleCategory();
    this.saving.set(true);
    this.api.addRule(t.id, { ...c, title, categoryId, extraordinary: d.extraordinary }).subscribe({
      next: (r) => {
        const what = [title, categoryId === null ? null : this.categories.label(categoryId)].filter(Boolean).join(' · ');
        this.done(`Regra: ${t.payeeName} ${describeCondition(c)} → ${what}`, this.changedText(r.changed), r.batchId);
      },
      error: (e: HttpErrorResponse) => this.fail(e),
    });
  }

  private changedText(changed: number): string {
    return changed === 1 ? '1 transação atualizada.' : `${changed} transações atualizadas.`;
  }

  /** Fecha a sidebar e avisa, com "Desfazer" para o lote da acao (ADR-0010). */
  private done(text: string, detail: string, batchId: number | null): void {
    this.undoService.offer(text, detail, batchId);
    this.saving.set(false);
    this.close();
    this.overview.refresh();
  }

  private fail(e: HttpErrorResponse): void {
    this.saving.set(false);
    this.error.set(e.error?.message ?? 'Não foi possível salvar.');
  }
}

const MONTHS = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];

/** "de R$ 55,00", "de R$ 3.500,00 a R$ 4.500,00", "a partir de R$ 100,00", "com PIX ENVIADO". */
function describeCondition(c: RuleCondition): string {
  const parts: string[] = [];
  if (c.amountMin !== null && c.amountMax !== null) {
    parts.push(c.amountMin === c.amountMax ? `de ${formatBrl(c.amountMin)}` : `de ${formatBrl(c.amountMin)} a ${formatBrl(c.amountMax)}`);
  } else if (c.amountMin !== null) {
    parts.push(`a partir de ${formatBrl(c.amountMin)}`);
  } else if (c.amountMax !== null) {
    parts.push(`até ${formatBrl(c.amountMax)}`);
  }
  if (c.description) {
    parts.push(`com ${c.description}`);
  }
  return parts.join(' ');
}
