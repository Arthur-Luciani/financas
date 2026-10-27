import { Component, ElementRef, Injectable, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription, catchError, forkJoin, map, of, switchMap } from 'rxjs';

import { AccountStore } from '../account/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { LedgerApi } from '../api/ledger-api';
import { SourcesApi } from '../api/sources-api';
import { Batch, Correction, Entry, Preview, PreviewChange, RuleSuggestion, SourceRecord } from '../api/types';
import { causeLabel } from '../history/history';
import { UndoService } from '../history/undo';
import { channelLabel, facts, statusPending } from '../ledger/transactions';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDateTime, formatDayMonth, formatMoneyRaw, maskAmounts } from '../shared/format';
import { valuesHidden } from '../shared/privacy';
import { Money } from '../shared/ui/money';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Skeleton } from '../shared/ui/skeleton';
import { Tip } from '../shared/ui/tip';
import { CategoryPicker } from './category-picker';
import * as rules from './correction';
import { AMOUNT_OPS, AmountOp, DESCRIPTION_OPS, MAX_TITLE_LENGTH, PAYEE_OPS, normalize } from '../rule/rule-form';
import { Draft, SavePlan, Subject } from './correction';
import { saveNotice } from './learned';
import { formatPayload } from './source-record';

/** Abre o painel de correção de qualquer tela (Mês, Transações, Revisão, Recorrentes). */
@Injectable({ providedIn: 'root' })
export class TransactionDrawerStore {
  readonly transactionId = signal<number | null>(null);
  /** as transações da lista de onde o painel foi aberto, na ordem dela (para o ↑ e o ↓); vazio = sem navegação */
  readonly ids = signal<readonly number[]>([]);
  /** a sugestão de regra com que o painel abre já preenchida (vinda da revisão) */
  readonly suggestion = signal<RuleSuggestion | null>(null);
  /** o painel abre já em "Regra" ("Definir uma regra…" da revisão) */
  readonly asRule = signal(false);
  /** conta os salvamentos, para quem abriu o painel recarregar (a revisão) */
  readonly saved = signal(0);
  /** o painel tem alteração não salva? (quem responde é o painel aberto) */
  hasUnsaved: () => boolean = () => false;
  /** a troca de transação que espera o usuário salvar ou descartar a alteração */
  readonly switchTo = signal<{ id: number; ids: readonly number[]; suggestion: RuleSuggestion | null; asRule: boolean } | null>(null);
  /** de onde o painel foi aberto, para devolver o foco ao fechar */
  private origin: HTMLElement | null = null;

  open(transactionId: number, ids: readonly number[] = [], suggestion: RuleSuggestion | null = null, asRule = false): void {
    const current = this.transactionId();
    if (current !== null && current !== transactionId && this.hasUnsaved()) {
      this.switchTo.set({ id: transactionId, ids, suggestion, asRule });
      return;
    }
    this.go(transactionId, ids, suggestion, asRule);
  }

  private go(transactionId: number, ids: readonly number[], suggestion: RuleSuggestion | null, asRule: boolean): void {
    if (this.transactionId() === null && typeof document !== 'undefined') {
      this.origin = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    }
    this.switchTo.set(null);
    this.ids.set(ids);
    this.suggestion.set(suggestion);
    this.asRule.set(asRule);
    this.transactionId.set(transactionId);
  }

  /** Vai para a transação que esperava (depois de salvar ou de descartar). */
  confirmSwitch(): void {
    const next = this.switchTo();
    if (next) {
      this.go(next.id, next.ids, next.suggestion, next.asRule);
    }
  }

  close(): void {
    this.transactionId.set(null);
    this.ids.set([]);
    this.suggestion.set(null);
    this.asRule.set(false);
    this.switchTo.set(null);
    const origin = this.origin;
    this.origin = null;
    if (origin?.isConnected) {
      origin.focus();
    }
  }
}

/** Os registros de origem de um lançamento de fato, para a aba "Como veio do banco". */
interface FactRecords {
  entry: Entry;
  records: SourceRecord[];
}

/**
 * Painel de correção (protótipo-3, v2 enxuta; não modal: a lista ao lado continua clicável e o ↑ e o
 * ↓ trocam de transação, ADR-0027), sobre o Livro (ADR-0014). Abas Transação, Como
 * veio do banco e Histórico. Na Transação: nome, categoria (a contrapartida: despesa, receita ou
 * conta sua), anotação e a regra: "Só esta" ou "Regra". Sem condição além de "favorecido é X", a
 * regra vale para todas as transações do favorecido (e ensina o apelido); com outra condição (nome contém, valor,
 * descrição, meio, dia) vira uma regra (ADR-0012) — se a transação já segue uma, edita a mesma. A
 * transação juntada (transferência, estorno) e o saldo de abertura só aceitam nome e anotação; a
 * juntada se separa daqui. Montado uma vez na casca do app.
 */
@Component({
  selector: 'app-transaction-drawer',
  imports: [CategoryPicker, RouterLink, Segmented, Tip, Money, Skeleton],
  templateUrl: './transaction-drawer.html',
  styleUrl: './transaction-drawer.css',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class TransactionDrawer {
  private readonly classification = inject(ClassificationApi);
  private readonly ledger = inject(LedgerApi);
  private readonly sources = inject(SourcesApi);
  private readonly history = inject(HistoryApi);
  private readonly overview = inject(OverviewStore);
  private readonly undoService = inject(UndoService);
  protected readonly drawer = inject(TransactionDrawerStore);
  protected readonly accounts = inject(AccountStore);

  private readonly picker = viewChild(CategoryPicker);
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');

  /** A transação aberta, a resolução e a regra seguida (null enquanto carrega). */
  protected readonly subject = signal<Subject | null>(null);
  protected readonly draft = signal<Draft | null>(null);
  /** o que salvar a regra mudaria, com a condição atual (null enquanto carrega) */
  protected readonly preview = signal<Preview | null>(null);
  /** o back recusou a regra na prévia (conta arquivada, por exemplo) */
  protected readonly previewError = signal<string | null>(null);
  /** "aplicar também": manuais e já classificadas que a regra casa e o usuário quer que passem a segui-la */
  protected readonly adopt = signal<ReadonlySet<number>>(new Set());
  /** "pôr acima de": a regra logo abaixo da qual a nova entra; null = no topo / onde estava */
  protected readonly above = signal<number | null>(null);
  /** sugestões de regra para esta transação (ADR-0012, item 7) */
  protected readonly suggestions = signal<RuleSuggestion[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly tab = signal<'main' | 'raw' | 'hist' | 'preview'>('main');
  /** A linha do tempo (null enquanto carrega). */
  protected readonly entries = signal<Batch[] | null>(null);
  /** Como veio do banco (null enquanto carrega). */
  protected readonly records = signal<FactRecords[] | null>(null);

  protected readonly open = computed(() => this.drawer.transactionId() !== null);
  /** "2 de 5": a posição na lista de onde o painel foi aberto; null sem lista */
  protected readonly position = computed(() => {
    const ids = this.drawer.ids();
    const id = this.drawer.transactionId();
    const index = id === null ? -1 : ids.indexOf(id);
    return index < 0 ? null : { index, total: ids.length };
  });
  protected readonly amountOps = AMOUNT_OPS;
  protected readonly payeeOps = PAYEE_OPS;
  protected readonly descriptionOps = DESCRIPTION_OPS;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly brl = formatBrl;
  protected readonly dayMonth = formatDayMonth;
  protected readonly causeLabel = causeLabel;
  protected readonly when = formatDateTime;
  protected readonly mask = maskAmounts;
  protected readonly channelLabel = channelLabel;

  /** O lançamento de fato (o primeiro, na juntada). */
  protected readonly fact = computed(() => {
    const s = this.subject();
    return s ? facts(s.transaction)[0] : null;
  });
  protected readonly allFacts = computed(() => {
    const s = this.subject();
    return s ? facts(s.transaction) : [];
  });
  protected readonly direction = computed<'IN' | 'OUT'>(() => ((this.fact()?.amount ?? 0) < 0 ? 'OUT' : 'IN'));
  protected readonly factAccounts = computed(() => this.allFacts().map((e) => e.accountId));
  protected readonly statusPending = computed(() => {
    const s = this.subject();
    return !!s && statusPending(s.transaction);
  });

  /** Por que não se classifica aqui (juntada, abertura); null se se classifica. */
  protected readonly fixed = computed(() => this.with((s) => rules.fixedReason(s), null));
  protected readonly joined = computed(() => this.allFacts().length > 1);
  protected readonly hasCounterparty = computed(() => this.with((s) => normalize(rules.reportedName(s)) !== '', false));
  protected readonly reportedName = computed(() => this.with((s) => rules.reportedName(s), null));
  protected readonly payeeName = computed(() => this.with((s) => rules.payeeName(s), ''));

  /** A transação segue uma regra. */
  protected readonly followsRule = computed(() => this.with((s) => rules.followsRule(s), false));

  /** "Lembrar: Só esta | Sempre para Fulano" (ADR-0027, item 5). */
  protected readonly modeOptions = computed<SegmentOption<'only' | 'rule'>[]>(() => [
    { id: 'only', label: 'Só esta' },
    { id: 'rule', label: `Sempre para ${this.payeeName()}` },
  ]);

  /** A condição da regra, já entendida; null fora do modo regra. */
  protected readonly condition = computed<rules.Condition | null>(() => this.withDraft((s, d) => rules.conditionOf(s, d), null));
  protected readonly hasCondition = computed(() => rules.hasCondition(this.condition()));
  protected readonly ruleTitle = computed(() => this.withDraft((s, d) => rules.ruleTitle(s, d), null));
  protected readonly ruleProblem = computed(() => this.withDraft((s, d) => rules.ruleProblem(s, d), null) ?? this.previewError());
  protected readonly dirty = computed(() => this.withDraft((s, d) => rules.isDirty(s, d), false));
  protected readonly saveLabel = computed(() => {
    const label = this.withDraft((s, d) => rules.saveLabel(s, d), 'Nada mudou');
    // só a prévia mudou (manuais adotadas, "pôr acima de"): salva a regra como está
    return label === 'Nada mudou' && (this.adopt().size > 0 || this.above() !== null) ? 'Salvar regra' : label;
  });
  protected readonly canSave = computed(
    () => (this.dirty() || this.adopt().size > 0 || this.above() !== null) && !this.ruleProblem() && !this.saving(),
  );
  /** Há o que perder ao trocar de transação. */
  private readonly unsaved = computed(() => this.dirty() || this.adopt().size > 0 || this.above() !== null);
  /** O que pedir à prévia; null em "Só esta" ou com a regra inválida. */
  protected readonly previewRequest = computed(() => this.withDraft((s, d) => rules.previewRequest(s, d), null));
  /** Algo na prévia pede atenção: tira de outra regra, é escondida, casa com manuais ou mudaria já classificadas. */
  protected readonly attention = computed(() => {
    const p = this.preview();
    return !!p && (p.takenFrom.length > 0 || p.shadowedBy.length > 0 || p.manual.length > 0 || p.classified.length > 0);
  });
  /** Todas as já classificadas da prévia estão marcadas para mudar junto. */
  protected readonly allClassifiedAdopted = computed(() => {
    const p = this.preview();
    const ids = this.adopt();
    return !!p && p.classified.length > 0 && p.classified.every((c) => ids.has(c.transactionId));
  });

  /** Ficou numa categoria que o cadastro não dá mais (só na regra do favorecido sem outra condição). */
  protected readonly stale = computed(() => (this.hasCondition() ? null : this.with((s) => rules.staleRule(s), null)));

  /** A transação segue uma regra com condição e não pode ficar sem nenhuma. */
  protected readonly keepsCondition = computed(() => !!this.subject()?.rule);

  /** O cabeçalho da caixa da regra. */
  protected readonly ruleHeading = computed(() => {
    if (!this.hasCondition()) {
      return 'Regra do favorecido — vale para todas as transações dele';
    }
    return this.subject()?.rule ? 'A regra que esta transação segue' : 'Nova regra — vale para esta e para as próximas';
  });

  /** Aplica uma regra de correction.ts à transação aberta. */
  private with<T>(fn: (s: Subject) => T, otherwise: T): T {
    const s = this.subject();
    return s ? fn(s) : otherwise;
  }

  /** Aplica uma regra de correction.ts à transação aberta e ao rascunho. */
  private withDraft<T>(fn: (s: Subject, d: Draft) => T, otherwise: T): T {
    const s = this.subject();
    const d = this.draft();
    return s && d ? fn(s, d) : otherwise;
  }

  constructor() {
    this.accounts.ensureLoaded();
    // a lista ao lado encolhe para o painel não cobri-la, e o foco vai para ele ao abrir
    effect((onCleanup) => {
      if (!this.open()) {
        return;
      }
      document.body.classList.add('painel-aberto');
      onCleanup(() => document.body.classList.remove('painel-aberto'));
      untracked(() => queueMicrotask(() => this.panel()?.nativeElement.focus()));
    });
    this.drawer.hasUnsaved = () => this.unsaved();
    // cada transação aberta carrega a transação, a resolução e a regra seguida, e começa um
    // rascunho novo; o histórico e os registros de origem vêm junto (o número da aba)
    effect((onCleanup) => {
      const id = this.drawer.transactionId();
      untracked(() => this.reset());
      if (id === null) {
        return;
      }
      const given = untracked(() => this.drawer.suggestion());
      const asRule = untracked(() => this.drawer.asRule());
      // tudo o que a transação aberta pede fica aqui: trocar de transação cancela o que ainda não voltou
      const subs = new Subscription();
      const load = forkJoin({
        transaction: this.ledger.transaction(id),
        resolution: this.classification.resolution(id),
        rules: this.classification.rules(),
      }).subscribe({
        next: ({ transaction, resolution, rules: list }) => {
          const rule = list.find((r) => r.rule.id === resolution.followedRuleId)?.rule ?? null;
          const s: Subject = { transaction, resolution, rule, asRule };
          this.subject.set(s);
          this.draft.set(rules.startDraft(s));
          if (given) {
            this.applySuggestion(given);
          } else if (normalize(rules.reportedName(s)) && !rules.fixedReason(s) && transaction.source !== 'RULE') {
            subs.add(this.classification.ruleSuggestions(id).subscribe((found) => this.suggestions.set(found)));
          }
          subs.add(this.loadRecords(s));
        },
        error: (e) => this.error.set(apiMessage(e)),
      });
      subs.add(load);
      subs.add(
        this.history.transactionHistory(id).subscribe({
          next: (list) => this.entries.set(list),
          error: () => this.entries.set([]),
        }),
      );
      onCleanup(() => subs.unsubscribe());
    });
    // a prévia acompanha o rascunho (condição, nome, conta) e o "pôr acima de"
    effect((onCleanup) => {
      const id = this.drawer.transactionId();
      const request = this.previewRequest();
      const above = this.above();
      this.preview.set(null);
      this.previewError.set(null);
      if (id === null || !request) {
        return;
      }
      const sub = this.classification.previewCorrection(id, { ...request, aboveRuleId: above }).subscribe({
        next: (p) => {
          this.preview.set(p);
          // só ficam adotadas as manuais e as já classificadas que a regra ainda casa
          const still = new Set([...p.manual.map((m) => m.transactionId), ...p.classified.map((c) => c.transactionId)]);
          this.adopt.update((ids) => new Set([...ids].filter((x) => still.has(x))));
        },
        error: (e) => this.previewError.set(apiMessage(e)),
      });
      onCleanup(() => sub.unsubscribe());
    });
  }

  private reset(): void {
    this.subject.set(null);
    this.draft.set(null);
    this.error.set(null);
    this.preview.set(null);
    this.previewError.set(null);
    this.adopt.set(new Set());
    this.above.set(null);
    this.suggestions.set([]);
    this.entries.set(null);
    this.records.set(null);
    this.saving.set(false);
    this.tab.set('main');
  }

  private loadRecords(s: Subject): Subscription {
    const list = facts(s.transaction);
    if (list.length === 0) {
      this.records.set([]);
      return Subscription.EMPTY;
    }
    return forkJoin(list.map((entry) => this.sources.sourceRecords(entry.id))).subscribe({
      next: (found) => this.records.set(list.map((entry, i) => ({ entry, records: found[i] }))),
      error: () => this.records.set(list.map((entry) => ({ entry, records: [] }))),
    });
  }

  /** O JSON da fonte, legível (com os valores escondidos quando o olho está fechado). */
  protected payload(r: SourceRecord): string {
    return formatPayload(r.payload, valuesHidden());
  }

  /** Esc fecha a lista de categorias antes do painel; ↑ e ↓ trocam de transação; `/` abre a lista; 1–9, 0, - escolhem. */
  protected onKey(e: KeyboardEvent): void {
    if (!this.open()) {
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
    const plain = !e.ctrlKey && !e.metaKey && !e.altKey;
    // ↑ e ↓ só valem com o foco no painel ou solto na página: nos outros controles da lista, seguem com eles
    const free = !(target instanceof HTMLElement) || target === document.body || !!this.panel()?.nativeElement.contains(target);
    if ((e.key === 'ArrowUp' || e.key === 'ArrowDown') && !typing && plain && free && !picker?.opened() && this.position()) {
      e.preventDefault();
      this.step(e.key === 'ArrowUp' ? -1 : 1);
      return;
    }
    if (typing || e.ctrlKey || e.metaKey || e.altKey || this.tab() !== 'main' || this.fixed() || !picker) {
      return;
    }
    if (e.key === '/') {
      e.preventDefault();
      picker.open();
      return;
    }
    if (!picker.opened() && picker.shortcut(e.key)) {
      e.preventDefault();
    }
  }

  /** Troca para a anterior (-1) ou a próxima (1) da lista; nas pontas não faz nada. */
  protected step(delta: -1 | 1): void {
    const at = this.position();
    const next = at ? this.drawer.ids()[at.index + delta] : undefined;
    if (next !== undefined) {
      this.drawer.open(next, this.drawer.ids());
    }
  }

  protected close(): void {
    if (this.open()) {
      this.drawer.close();
    }
  }

  protected patch(change: Partial<Draft>): void {
    const d = this.draft();
    if (d) {
      this.draft.set({ ...d, ...change });
    }
  }

  /** Acrescenta a condição de valor (começa em "é igual a" o valor desta transação). */
  protected addAmount(): void {
    const value = formatMoneyRaw(this.fact()?.amount ?? 0);
    this.patch({ amountOp: 'eq', amountA: value, amountB: value });
  }

  /** Pode tirar uma condição? A regra que a transação segue não fica sem nenhuma além do favorecido. */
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
    // voltar para "é o favorecido" tira uma condição
    const removes = op === 'payee' && d.payeeOp !== 'payee';
    if (!removes || this.canRemove()) {
      this.patch({ payeeOp: op });
    }
  }

  protected opLabel(op: AmountOp): string {
    return AMOUNT_OPS.find((o) => o.op === op)?.label ?? '';
  }

  /** O título da prévia: quantas mudam ao todo, contando esta. */
  protected countText(): string {
    const p = this.preview();
    const n = p ? p.changes.length + this.adopt().size : 0;
    if (n === 0) {
      return this.effectText();
    }
    return n === 1 ? 'Muda 1 transação' : `Muda ${n} transações`;
  }

  /** A linha de efeito embaixo da regra: "Muda também N já importadas · 2 já classificadas ficam como estão". */
  protected effectText(): string {
    return rules.effectText(this.preview(), this.drawer.transactionId() ?? 0, this.adopt());
  }

  /** "Mercado → Lazer", "volta para a revisão", "nome: Futebol", "passa a ser fora da rotina" */
  protected previewChange(c: PreviewChange): string[] {
    const out: string[] = [];
    if (c.accountBefore !== c.accountAfter) {
      const after = c.pendingAfter ? 'volta para a revisão' : this.accounts.categoryLabel(c.accountAfter);
      out.push(`${this.accounts.categoryLabel(c.accountBefore)} → ${after}`);
    }
    if (c.nameBefore !== c.nameAfter) {
      out.push(`nome: ${c.nameBefore} → ${c.nameAfter}`);
    }
    if (c.extraordinaryBefore !== c.extraordinaryAfter) {
      out.push(c.extraordinaryAfter ? 'passa a ser fora da rotina' : 'deixa de ser fora da rotina');
    }
    return out;
  }

  /** Aceitar a sugestão: o rascunho vira a regra dela, com as manuais adotadas; falta salvar. */
  protected applySuggestion(suggestion: RuleSuggestion): void {
    const s = this.subject();
    const d = this.draft();
    if (!s || !d) {
      return;
    }
    this.draft.set(rules.draftFromSuggestion(s, d, suggestion.command));
    this.adopt.set(new Set(suggestion.command.adopt ?? []));
    this.suggestions.set([]);
  }

  protected dismissSuggestion(suggestion: RuleSuggestion): void {
    this.suggestions.update((list) => list.filter((x) => x.signature !== suggestion.signature));
    this.classification.dismissRuleSuggestion(suggestion.signature).subscribe();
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

  /** "Aplicar também a estas N": marca todas as já classificadas da prévia, ou desmarca todas. */
  protected toggleAllClassified(): void {
    const p = this.preview();
    if (!p) {
      return;
    }
    const ids = p.classified.map((c) => c.transactionId);
    const all = this.allClassifiedAdopted();
    this.adopt.update((current) => {
      const next = new Set(current);
      ids.forEach((id) => (all ? next.delete(id) : next.add(id)));
      return next;
    });
  }

  /** Salva; com uma troca esperando ("Salvar e ir"), salvo abre a transação que esperava. */
  protected save(): void {
    const s = this.subject();
    const d = this.draft();
    if (!s || !d || !this.canSave()) {
      return;
    }
    const plan = rules.planSave(s, d);
    const correction: Correction =
      plan.kind === 'only' ? plan.correction : { ...plan.correction, adopt: [...this.adopt()], aboveRuleId: this.above() };
    const id = s.transaction.id;
    // as outras que mudam junto, como a linha de efeito conta ("Mudei também 3 que já estavam aqui")
    const others = new Set([...(this.preview()?.changes.map((c) => c.transactionId) ?? []), ...this.adopt()]);
    others.delete(id);
    const changed = this.preview() ? others.size : 0;
    this.saving.set(true);
    // a anotação fora de "Só esta" vai à parte, depois da correção; se só ela falhar, a correção já
    // está salva: o aviso diz e oferece o desfazer da correção
    const note$ =
      plan.note !== null
        ? this.ledger.edit(id, { note: plan.note }).pipe(
            map(() => null),
            catchError((e) => of(apiMessage(e))),
          )
        : of(null);
    this.classification
      .correct(id, correction)
      .pipe(switchMap((r) => note$.pipe(map((noteError) => ({ r, noteError })))))
      .subscribe({
        next: ({ r, noteError }) => {
          const notice = this.notice(s, plan, changed);
          const detail = noteError ? `${notice.detail} A anotação não foi salva: ${noteError}`.trim() : notice.detail;
          this.done(notice.text, detail, r.batchId);
        },
        error: (e) => this.fail(e),
      });
  }

  /** Separa a transação juntada nas duas de antes (cada uma volta a ser classificada). */
  protected separate(): void {
    const s = this.subject();
    if (!s || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.ledger.separate(s.transaction.id).subscribe({
      next: (r) => this.done('Separadas', `${r.transactions.length} transações de novo.`, r.batchId),
      error: (e) => this.fail(e),
    });
  }

  /** O que o aviso diz depois de salvar: o que o Cofre aprendeu, ou "só desta vez" (ADR-0027, item 1). */
  private notice(s: Subject, plan: SavePlan, changed: number): { text: string; detail: string } {
    const c = plan.correction;
    const account = c.accountId === undefined || c.accountId === null ? null : this.accounts.label(c.accountId);
    return saveNotice(plan, rules.payeeName(s), rules.reportedName(s), account, changed);
  }

  /** Fecha o painel (ou vai para a transação que esperava) e avisa, com "Desfazer" para o lote da ação (ADR-0016). */
  private done(text: string, detail: string, batchId: number | null): void {
    this.undoService.offer(text, detail, batchId);
    this.drawer.saved.update((n) => n + 1);
    this.saving.set(false);
    if (this.drawer.switchTo()) {
      this.drawer.confirmSwitch();
    } else {
      this.close();
    }
    this.overview.refresh();
  }

  private fail(e: unknown): void {
    this.saving.set(false);
    this.error.set(apiMessage(e));
  }
}
