import { Component, Injectable, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, formatMoneyRaw, maskAmounts } from '../shared/format';
import { KIND_LABELS, MAX_TITLE_LENGTH, PreviewChange, RuleCondition, RulePreview, Transaction, TransactionApi } from './transaction-api';
import * as rules from './correction';
import { AMOUNT_OPS, AmountOp, DESCRIPTION_OPS, Draft, PAYEE_OPS, SavePlan } from './correction';
import { CAUSE_LABELS, Decision, HistoryApi, TransactionEntry, formatDateTime } from '../history/history-api';
import { UndoService } from '../history/undo';
import { autoExplanation, classify } from './transaction-view';
import { CategoryPicker } from './category-picker';
import { Money } from '../shared/ui/money';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Tip } from '../shared/ui/tip';
import { Skeleton } from '../shared/ui/skeleton';
import { RuleApi, RuleSuggestion } from '../rule/rule-api';

/** Abre a sidebar de correcao de qualquer tela (Mes, Transacoes). */
@Injectable({ providedIn: 'root' })
export class TransactionDrawerStore {
  readonly transaction = signal<Transaction | null>(null);
  /** a sugestao de regra com que a sidebar abre ja preenchida (vinda da revisao) */
  readonly suggestion = signal<RuleSuggestion | null>(null);
  /** conta os salvamentos, para quem abriu a sidebar recarregar (a revisao) */
  readonly saved = signal(0);

  open(t: Transaction, suggestion: RuleSuggestion | null = null): void {
    this.suggestion.set(suggestion);
    this.transaction.set(t);
  }

  close(): void {
    this.transaction.set(null);
    this.suggestion.set(null);
  }
}

/**
 * Sidebar de correcao (prototipo-3, v2 enxuta). Abas Transacao, Extrato original e
 * Historico. Na Transacao: nome (campo visivel), categoria (seletor com busca) e a regra:
 * "So esta" ou "Regra". Sem condicao alem de "favorecido e X", a regra e o padrao do
 * favorecido (apelido e categoria padrao); com outra condicao (nome do extrato contem,
 * valor, descricao, tipo, dia) vira uma regra (ADR-0012) — se a transacao ja segue uma,
 * edita a mesma. O ENTAO espelha nome e categoria escolhidos no topo e a sidebar mostra quantas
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
  private readonly ruleApi = inject(RuleApi);
  protected readonly drawer = inject(TransactionDrawerStore);
  protected readonly categories = inject(CategoryStore);

  private readonly picker = viewChild(CategoryPicker);

  protected readonly draft = signal<Draft | null>(null);
  /** o que salvar a regra mudaria, com a condicao atual (null enquanto carrega) */
  protected readonly preview = signal<RulePreview | null>(null);
  /** manuais que a regra casa e o usuario quer que passem a segui-la */
  protected readonly adopt = signal<ReadonlySet<number>>(new Set());
  /** "por acima de": a regra logo abaixo da qual a nova entra; null = no topo / onde estava */
  protected readonly above = signal<number | null>(null);
  /** sugestoes de regra para esta transacao (ADR-0012, item 7) */
  protected readonly suggestions = signal<RuleSuggestion[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly tab = signal<'main' | 'raw' | 'hist' | 'preview'>('main');
  /** A linha do tempo (null enquanto carrega). */
  protected readonly entries = signal<TransactionEntry[] | null>(null);

  protected readonly current = this.drawer.transaction;
  protected readonly amountOps = AMOUNT_OPS;
  protected readonly payeeOps = PAYEE_OPS;
  protected readonly descriptionOps = DESCRIPTION_OPS;
  protected readonly kindLabels = KIND_LABELS;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly brl = formatBrl;
  protected readonly dayMonth = formatDayMonth;
  protected readonly causeLabels = CAUSE_LABELS;
  protected readonly when = formatDateTime;
  protected readonly mask = maskAmounts;

  /** O sistema decidiu sozinho (entrada, estorno): so o nome se corrige. */
  protected readonly infoOnly = computed(() => {
    const t = this.current();
    return !!t && rules.isInfoOnly(t);
  });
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
    return !!t && rules.followsRule(t);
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
  protected readonly condition = computed<RuleCondition | null>(() => this.with((t, d) => rules.conditionOf(t, d), null));
  protected readonly hasCondition = computed(() => rules.hasCondition(this.condition()));
  protected readonly conditionError = computed(() => this.with((t, d) => rules.conditionError(t, d), null));
  protected readonly ruleTitle = computed(() => this.with((t, d) => rules.ruleTitle(t, d), null));
  protected readonly ruleProblem = computed(() => this.with((t, d) => rules.ruleProblem(t, d), null));
  protected readonly dirty = computed(() => this.with((t, d) => rules.isDirty(t, d), false));
  protected readonly saveLabel = computed(() => {
    const label = this.with((t, d) => rules.saveLabel(t, d), 'Nada mudou');
    // so a previa mudou (manuais adotadas, "por acima de"): salva a regra como esta
    return label === 'Nada mudou' && (this.adopt().size > 0 || this.above() !== null) ? 'Salvar regra' : label;
  });
  protected readonly canSave = computed(
    () => (this.dirty() || this.adopt().size > 0 || this.above() !== null) && !this.ruleProblem() && !this.saving(),
  );
  /** O que pedir a previa; null em "So esta" ou com a regra invalida. */
  protected readonly previewRequest = computed(() => this.with((t, d) => rules.previewRequest(t, d), null));
  /** Algo na previa pede atencao: tira de outra regra, e escondida, ou casa com manuais. */
  protected readonly attention = computed(() => {
    const p = this.preview();
    return !!p && (p.takenFrom.length > 0 || p.shadowedBy.length > 0 || p.manual.length > 0);
  });

  /** A transacao segue uma regra com condicao e nao pode ficar sem nenhuma. */
  protected readonly keepsCondition = computed(() => !!this.current()?.matchedRule);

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

  /** Aplica uma regra de correction.ts a transacao aberta e ao rascunho. */
  private with<T>(fn: (t: Transaction, d: Draft) => T, otherwise: T): T {
    const t = this.current();
    const d = this.draft();
    return t && d ? fn(t, d) : otherwise;
  }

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
      // a sugestao vinda da revisao ja chega aceita; senao, pergunta se ha alguma
      const given = untracked(() => this.drawer.suggestion());
      const asking =
        !given && t.counterpartyKey && t.categorySource !== 'AUTO' && t.categorySource !== 'RULE'
          ? this.ruleApi.suggestions(t.id).subscribe((list) => this.suggestions.set(list))
          : null;
      if (given) {
        untracked(() => this.applySuggestion(given));
      }
      onCleanup(() => {
        sub.unsubscribe();
        asking?.unsubscribe();
      });
    });
    // a previa acompanha o rascunho (condicao, nome, categoria) e o "por acima de"
    effect((onCleanup) => {
      const t = this.current();
      const request = this.previewRequest();
      const above = this.above();
      this.preview.set(null);
      if (!t || !request) {
        return;
      }
      const sub = this.api.previewRule(t.id, { ...request, aboveRuleId: above }).subscribe({
        next: (p) => {
          this.preview.set(p);
          // so ficam adotadas as manuais que a regra ainda casa
          const still = new Set(p.manual.map((m) => m.transactionId));
          this.adopt.update((ids) => new Set([...ids].filter((id) => still.has(id))));
        },
        error: () => this.preview.set(null),
      });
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

  /** Rascunho novo (modo e condicoes vem da regra que a transacao segue). */
  private startDraft(t: Transaction): void {
    this.draft.set(rules.startDraft(t));
    this.error.set(null);
    this.preview.set(null);
    this.adopt.set(new Set());
    this.above.set(null);
    this.suggestions.set([]);
    this.entries.set(null);
    this.tab.set('main');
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

  /** Pode tirar uma condicao? A regra que a transacao segue nao fica sem nenhuma alem do favorecido. */
  protected canRemove(): boolean {
    const d = this.draft();
    return !d || !this.keepsCondition() || rules.extraConditions(d) > 1;
  }

  /** "Favorecido é / contém / começa com / qualquer um". */
  protected setPayeeOp(op: Draft['payeeOp']): void {
    const d = this.draft();
    if (!d) {
      return;
    }
    // voltar para "e o favorecido" tira uma condicao
    const removes = op === 'payee' && d.payeeOp !== 'payee';
    if (!removes || this.canRemove()) {
      this.patch({ payeeOp: op });
    }
  }

  protected opLabel(op: AmountOp): string {
    return AMOUNT_OPS.find((o) => o.op === op)?.label ?? '';
  }

  protected countText(): string {
    const p = this.preview();
    if (!p) {
      return 'Calculando…';
    }
    const n = p.changes.length + this.adopt().size;
    if (n === 0) {
      // a regra pega transacoes que ja estao como ela diz
      if (p.matchCount === 0) {
        return 'Não muda nenhuma transação';
      }
      return p.matchCount === 1
        ? 'Nada muda: a transação que ela pega já está assim'
        : `Nada muda: as ${p.matchCount} que ela pega já estão assim`;
    }
    return n === 1 ? 'Muda 1 transação' : `Muda ${n} transações`;
  }

  /** "Mercado → Lazer", "volta para a revisão", "nome: Futebol", "extraordinária" */
  protected previewChange(c: PreviewChange): string[] {
    const out: string[] = [];
    if (c.categoryBefore !== c.categoryAfter) {
      const after = c.pendingAfter ? 'volta para a revisão' : this.categories.label(c.categoryAfter);
      out.push(`${this.categories.label(c.categoryBefore)} → ${after}`);
    }
    if (c.nameBefore !== c.nameAfter) {
      out.push(`nome: ${c.nameBefore} → ${c.nameAfter}`);
    }
    if (c.extraordinaryBefore !== c.extraordinaryAfter) {
      out.push(c.extraordinaryAfter ? 'passa a ser extraordinária' : 'deixa de ser extraordinária');
    }
    return out;
  }

  /** Aceitar a sugestao: o rascunho vira a regra dela, com as manuais adotadas; falta salvar. */
  protected applySuggestion(s: RuleSuggestion): void {
    const t = this.current();
    const d = this.draft();
    if (!t || !d) {
      return;
    }
    this.draft.set(rules.draftFromSuggestion(t, d, s.proposal));
    this.adopt.set(new Set(s.adopt));
    this.suggestions.set([]);
  }

  protected dismissSuggestion(s: RuleSuggestion): void {
    this.suggestions.update((list) => list.filter((x) => x.signature !== s.signature));
    this.ruleApi.dismiss(s.signature).subscribe();
  }

  protected toggleAdopt(id: number): void {
    this.adopt.update((ids) => {
      const next = new Set(ids);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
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
    const plan = rules.planSave(t, d);
    this.saving.set(true);
    const request =
      plan.kind === 'rule'
        ? this.api.addRule(t.id, { ...plan.rule, adopt: [...this.adopt()], aboveRuleId: this.above() })
        : this.api.correct(t.id, plan.correction);
    request.subscribe({
      next: (r) => this.done(this.toast(t, plan), plan.kind === 'only' ? 'Só esta transação.' : this.changedText(r.changed), r.batchId),
      error: (e: HttpErrorResponse) => this.fail(e),
    });
  }

  /** O que o aviso diz depois de salvar. */
  private toast(t: Transaction, plan: SavePlan): string {
    if (plan.kind === 'rule') {
      const what = [plan.rule.title, plan.rule.categoryId === null ? null : this.categories.label(plan.rule.categoryId)]
        .filter(Boolean)
        .join(' · ');
      return `Regra: ${t.payeeName} ${rules.describeCondition(plan.condition)} → ${what}`;
    }
    const categoryId = plan.correction.categoryId;
    if (plan.kind === 'payee') {
      return categoryId === null ? `Apelido salvo: ${plan.shownName}` : `Sempre: ${plan.shownName} → ${this.categories.label(categoryId)}`;
    }
    return categoryId === null ? `Nome salvo: ${plan.shownName}` : `${plan.shownName} → ${this.categories.label(categoryId)}`;
  }

  private changedText(changed: number): string {
    return changed === 1 ? '1 transação atualizada.' : `${changed} transações atualizadas.`;
  }

  /** Fecha a sidebar e avisa, com "Desfazer" para o lote da acao (ADR-0010). */
  private done(text: string, detail: string, batchId: number | null): void {
    this.undoService.offer(text, detail, batchId);
    this.drawer.saved.update((n) => n + 1);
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
