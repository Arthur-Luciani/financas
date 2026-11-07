import { Component, ElementRef, Injectable, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Subscription, forkJoin } from 'rxjs';

import { AccountStore } from '../ledger/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { LedgerApi } from '../api/ledger-api';
import { SourcesApi } from '../api/sources-api';
import { Batch, Entry, OrderResult, RuleSuggestion, SourceRecord } from '../api/types';
import { causeLabel } from '../history/history';
import { UndoService } from '../history/undo';
import { channelLabel, facts, statusPending } from '../ledger/transactions';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDateTime, formatDayMonth, maskAmounts } from '../shared/format';
import { PanelTransition } from '../shared/panel-transition';
import { valuesHidden } from '../shared/privacy';
import { Money } from '../shared/ui/money';
import { SidePanel } from '../shared/ui/side-panel';
import { Skeleton } from '../shared/ui/skeleton';
import { Tip } from '../shared/ui/tip';
import { RuleDialogStore } from '../rule/rule-dialog';
import { CategoryPicker } from '../shared/ui/category-picker';
import * as rules from './correction';
import { MAX_TITLE_LENGTH, describeCondition, normalize } from '../shared/rule-text';
import { Draft } from './correction';
import * as payee from '../shared/payee';
import { Subject } from '../shared/payee';
import { SavePlan, saveNotice } from '../shared/learned';
import { formatPayload } from './source-record';

/** Abre o painel de correção de qualquer tela (Mês, Transações, Revisão, Recorrentes). */
@Injectable({ providedIn: 'root' })
export class TransactionDrawerStore {
  readonly transactionId = signal<number | null>(null);
  /** as transações da lista de onde o painel foi aberto, na ordem dela (para o ↑ e o ↓); vazio = sem navegação */
  readonly ids = signal<readonly number[]>([]);
  /** conta os salvamentos, para quem abriu o painel recarregar (a revisão) */
  readonly saved = signal(0);
  /** conta as trocas feitas com ↑/↓ (não o clique nem o Esc): a lista ao lado rola para manter a linha aberta à vista */
  readonly reveal = signal(0);
  /** o sentido da última troca com ↑/↓ (1 = para baixo), para a lista deixar a folga do lado certo */
  revealDirection: 1 | -1 = 1;
  /** o painel tem alteração não salva? (quem responde é o painel aberto) */
  hasUnsaved: () => boolean = () => false;
  /** a troca de transação que espera o usuário salvar ou descartar a alteração */
  readonly switchTo = signal<{ id: number; ids: readonly number[] } | null>(null);
  /** ao abrir, o foco vai para o painel? (a lista que navega com as setas, como o Mês, fica com ele) */
  focusPanel = true;
  /** de onde o painel foi aberto, para devolver o foco ao fechar */
  private origin: HTMLElement | null = null;
  private readonly panelTransition = inject(PanelTransition);

  /** a troca pendente ou em curso veio de ↑/↓? */
  private revealNext = false;

  open(transactionId: number, ids: readonly number[] = [], byKey = false, focusPanel = true): void {
    this.panelTransition.settle();
    this.revealNext = byKey;
    this.focusPanel = focusPanel;
    const current = this.transactionId();
    if (current !== null && current !== transactionId && this.hasUnsaved()) {
      this.switchTo.set({ id: transactionId, ids });
      return;
    }
    this.go(transactionId, ids);
  }

  private go(transactionId: number, ids: readonly number[]): void {
    this.panelTransition.settle();
    if (this.transactionId() === null && typeof document !== 'undefined') {
      this.origin = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    }
    this.switchTo.set(null);
    if (this.revealNext) {
      const from = this.ids().indexOf(this.transactionId() ?? -1);
      this.revealDirection = ids.indexOf(transactionId) < from ? -1 : 1;
    }
    const show = (): void => {
      this.ids.set(ids);
      this.transactionId.set(transactionId);
    };
    // o painel abrindo faz o conteúdo recuar: a mudança passa pela transição (#458); a troca entre transações, não
    this.panelTransition.change(this.transactionId() !== null, true, show);
    if (this.revealNext) {
      this.revealNext = false;
      this.reveal.update((n) => n + 1);
    }
  }

  /** Vai para a transação que esperava (depois de salvar ou de descartar). */
  confirmSwitch(): void {
    const next = this.switchTo();
    if (next) {
      this.go(next.id, next.ids);
    }
  }

  close(): void {
    this.panelTransition.settle();
    const hide = (): void => {
      this.transactionId.set(null);
      this.ids.set([]);
      this.switchTo.set(null);
    };
    this.panelTransition.change(this.transactionId() !== null, false, hide);
    const origin = this.origin;
    this.origin = null;
    if (origin?.isConnected) {
      origin.focus();
    }
  }
}

/** Quantas linhas depois (ou antes) da aberta ficam à vista ao andar com ↑/↓. */
export const REVEAL_MARGIN = 2;

/**
 * Rola, com animação, o mínimo para mostrar a linha aberta (`row` + `.active`) e a folga de
 * `REVEAL_MARGIN` linhas no sentido `direction`; passando da última linha, mostra o `end` (os controles
 * de página). Chamar depois que a lista renderizou.
 */
export function revealActive(host: HTMLElement, row: string, direction: 1 | -1 = 1, end?: string): void {
  const rows = [...host.querySelectorAll<HTMLElement>(row)];
  const at = rows.findIndex((r) => r.classList.contains('active'));
  if (at < 0) {
    return;
  }
  const wanted = at + REVEAL_MARGIN * direction;
  const target =
    (wanted >= rows.length && end ? host.querySelector<HTMLElement>(end) : null) ?? rows[Math.min(Math.max(wanted, 0), rows.length - 1)];
  const reduced = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  const options: ScrollIntoViewOptions = { block: 'nearest', behavior: reduced ? 'auto' : 'smooth' };
  target.scrollIntoView?.(options);
}

/** Os registros de origem de um lançamento de fato, para a aba "Como veio do banco". */
interface FactRecords {
  entry: Entry;
  records: SourceRecord[];
}

/**
 * Painel de correção (protótipo-3, v2 enxuta; não modal: a lista ao lado continua clicável e o ↑ e o
 * ↓ trocam de transação, ADR-0027), sobre o Livro (ADR-0014). Abas Transação, Como veio do banco e
 * Histórico. Na Transação: nome, categoria (a contrapartida: despesa, receita ou conta sua), anotação e
 * uma linha "Regra" que diz qual regra a transação segue e abre o diálogo de regra por cima do painel
 * (ADR-0038). Salvar vale só para esta transação. A transação juntada (transferência, estorno) e o saldo
 * de abertura só aceitam nome e anotação; a juntada se separa daqui. Montado uma vez na casca do app.
 */
@Component({
  selector: 'app-transaction-drawer',
  imports: [CategoryPicker, RouterLink, SidePanel, Tip, Money, Skeleton],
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
  private readonly ruleDialog = inject(RuleDialogStore);
  protected readonly drawer = inject(TransactionDrawerStore);
  protected readonly accounts = inject(AccountStore);

  /** conta as regras gravadas pelo diálogo, para recarregar a transação aberta */
  private readonly reload = signal(0);
  private readonly picker = viewChild(CategoryPicker);
  private readonly panel = viewChild('panel', { read: ElementRef<HTMLElement> });

  /** A transação aberta, a resolução e a regra seguida (null enquanto carrega). */
  protected readonly subject = signal<Subject | null>(null);
  protected readonly draft = signal<Draft | null>(null);
  /** sugestões de regra para esta transação (ADR-0012, item 7) */
  protected readonly suggestions = signal<RuleSuggestion[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly tab = signal<'main' | 'raw' | 'hist'>('main');
  /** A linha do tempo (null enquanto carrega). */
  protected readonly entries = signal<Batch[] | null>(null);
  /** Como veio do banco (null enquanto carrega). */
  protected readonly records = signal<FactRecords[] | null>(null);
  /** O resultado da busca do pedido no email (null sem busca ainda). */
  protected readonly order = signal<OrderResult | null>(null);
  /** O "buscar de novo" está em curso. */
  protected readonly ordering = signal(false);
  /** O motivo de o "buscar de novo" não ter dado certo (o Gmail fora, por exemplo). */
  protected readonly orderError = signal<string | null>(null);
  /** O "buscar de novo" só vale para "sem email" e "ambíguo", com o email configurado (o "achou" já deu o nome). */
  protected readonly canSearchAgain = computed(() => {
    const o = this.order();
    return !!o && o.configured && (o.status === 'NOTHING' || o.status === 'AMBIGUOUS');
  });

  protected readonly open = computed(() => this.drawer.transactionId() !== null);
  /** "2 de 5": a posição na lista de onde o painel foi aberto; null sem lista */
  protected readonly position = computed(() => {
    const ids = this.drawer.ids();
    const id = this.drawer.transactionId();
    const index = id === null ? -1 : ids.indexOf(id);
    return index < 0 ? null : { index, total: ids.length };
  });
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly brl = formatBrl;
  protected readonly dayMonth = formatDayMonth;
  protected readonly causeLabel = causeLabel;
  protected readonly when = formatDateTime;
  protected readonly mask = maskAmounts;
  protected readonly ruleText = describeCondition;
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
  protected readonly hasCounterparty = computed(() => this.with((s) => rules.hasCounterparty(s), false));
  protected readonly reportedName = computed(() => this.with((s) => payee.reportedName(s), null));
  protected readonly payeeName = computed(() => this.with((s) => payee.payeeName(s), ''));

  /** A transação segue uma regra. */
  protected readonly followsRule = computed(() => this.with((s) => rules.followsRule(s), false));

  /** A regra que a transação segue (null se nenhuma). */
  protected readonly rule = computed(() => this.subject()?.rule ?? null);

  /** A transação pode ter regra: tem contraparte e se classifica aqui. */
  protected readonly ruleable = computed(() => this.hasCounterparty() && !this.fixed());

  /** Salvar tira a transação da regra que ela segue: muda o nome ou a categoria (a anotação não). */
  protected readonly leavesRule = computed(() =>
    this.withDraft((s, d) => {
      const c = rules.planSave(s, d).correction;
      return this.dirty() && rules.followsRule(s) && (c.title !== undefined || c.accountId !== undefined);
    }, false),
  );
  protected readonly problem = computed(() => this.withDraft((s, d) => rules.problem(s, d), null));
  protected readonly dirty = computed(() => this.withDraft((s, d) => rules.isDirty(s, d), false));
  protected readonly saveLabel = computed(() => this.withDraft((s, d) => rules.saveLabel(s, d), 'Nada mudou'));
  protected readonly canSave = computed(() => this.dirty() && !this.problem() && !this.saving());

  /** Ficou numa categoria que o cadastro não dá mais (a regra mudou depois; ADR-0033). */
  protected readonly stale = computed(() => this.with((s) => rules.staleRule(s), null));

  /** Abrir a regra com alteração não salva: espera o usuário salvar ou descartar antes. */
  protected readonly askRule = signal<{ suggestion: RuleSuggestion | null } | null>(null);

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
    this.drawer.hasUnsaved = () => this.dirty();
    // cada transação aberta carrega a transação, a resolução e a regra seguida, e começa um
    // rascunho novo; o histórico e os registros de origem vêm junto (o número da aba)
    effect((onCleanup) => {
      const id = this.drawer.transactionId();
      this.reload();
      untracked(() => this.reset());
      if (id === null) {
        return;
      }
      // tudo o que a transação aberta pede fica aqui: trocar de transação cancela o que ainda não voltou
      const subs = new Subscription();
      const load = forkJoin({
        transaction: this.ledger.transaction(id),
        resolution: this.classification.resolution(id),
        rules: this.classification.rules(),
      }).subscribe({
        next: ({ transaction, resolution, rules: list }) => {
          const rule = list.find((r) => r.rule.id === resolution.followedRuleId)?.rule ?? null;
          const s: Subject = { transaction, resolution, rule };
          this.subject.set(s);
          this.draft.set(rules.startDraft(s));
          if (normalize(payee.reportedName(s)) && !rules.fixedReason(s) && transaction.source !== 'RULE') {
            subs.add(
              this.classification
                .ruleSuggestions(id)
                .subscribe((found) => this.suggestions.set(found.filter((x) => x.kind !== 'NEEDS_RULE'))),
            );
          }
          subs.add(this.loadRecords(s));
        },
        error: (e) => this.error.set(apiMessage(e)),
      });
      subs.add(load);
      subs.add(
        this.classification.orderResult(id).subscribe({
          next: (result) => this.order.set(result),
          error: () => this.order.set(null),
        }),
      );
      subs.add(
        this.history.transactionHistory(id).subscribe({
          next: (list) => this.entries.set(list),
          error: () => this.entries.set([]),
        }),
      );
      onCleanup(() => subs.unsubscribe());
    });
    // a regra gravada pelo diálogo muda a transação: recarrega o painel e avisa as listas
    let seen = untracked(() => this.ruleDialog.saved());
    effect(() => {
      const n = this.ruleDialog.saved();
      if (n !== seen) {
        seen = n;
        untracked(() => {
          if (!this.open()) {
            return;
          }
          this.drawer.saved.update((v) => v + 1);
          this.reload.update((v) => v + 1);
        });
      }
    });
  }

  /** O "buscar de novo" do pedido no email (ADR-0045): síncrono; o resultado ou o motivo aparecem na hora. */
  protected searchOrderAgain(): void {
    const id = this.drawer.transactionId();
    if (id === null || this.ordering()) {
      return;
    }
    this.ordering.set(true);
    this.orderError.set(null);
    this.classification.searchOrderAgain(id).subscribe({
      next: (result) => {
        if (this.drawer.transactionId() !== id) {
          return;
        }
        this.ordering.set(false);
        this.order.set(result);
        if (result.status === 'FOUND') {
          // o nome entra pelo evento, logo depois do commit: relê o painel (sem perder o que está sendo editado)
          setTimeout(() => {
            if (this.drawer.transactionId() === id && !this.dirty()) {
              this.drawer.saved.update((v) => v + 1);
              this.reload.update((v) => v + 1);
            }
          }, 800);
        }
      },
      error: (e) => {
        if (this.drawer.transactionId() === id) {
          this.ordering.set(false);
          this.orderError.set(apiMessage(e));
        }
      },
    });
  }

  private reset(): void {
    this.subject.set(null);
    this.draft.set(null);
    this.error.set(null);
    this.askRule.set(null);
    this.suggestions.set([]);
    this.entries.set(null);
    this.records.set(null);
    this.order.set(null);
    this.ordering.set(false);
    this.orderError.set(null);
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

  /** Esc fecha a lista de categorias antes do painel; ↑ e ↓ trocam de transação; `/` abre a lista; 1–9, 0, - escolhem; R abre a regra. */
  protected onKey(e: KeyboardEvent): void {
    // com o diálogo de regra aberto (ou o Esc que acabou de fechá-lo), as teclas são dele
    if (!this.open() || this.ruleDialog.request() !== null || e.defaultPrevented) {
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
    if ((e.key === 'r' || e.key === 'R') && !picker.opened() && this.ruleable() && !this.saving() && !this.askRule()) {
      e.preventDefault();
      this.openRule();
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
      this.drawer.open(next, this.drawer.ids(), true);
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

  /**
   * Abre o diálogo de regra por cima do painel: com a regra seguida, edita-a; sem ela, parte da transação
   * (ou da sugestão aceita). Com alteração não salva, pergunta antes (salvar ou descartar).
   */
  protected openRule(suggestion: RuleSuggestion | null = null): void {
    const s = this.subject();
    if (!s || !this.ruleable() || this.saving()) {
      return;
    }
    if (this.dirty()) {
      this.askRule.set({ suggestion });
      return;
    }
    this.launchRule(suggestion);
  }

  /** O foco volta ao painel (não ao botão, que o recarregar troca) quando o diálogo fecha. */
  private launchRule(suggestion: RuleSuggestion | null): void {
    const s = this.subject();
    if (s) {
      this.askRule.set(null);
      this.ruleDialog.open(s.transaction.id, { suggestion, origin: this.panel()?.nativeElement ?? null });
    }
  }

  /** "Descartar e abrir a regra": volta o rascunho ao que está gravado e abre o diálogo. */
  protected discardAndOpenRule(): void {
    const ask = this.askRule();
    const s = this.subject();
    if (ask && s) {
      this.draft.set(rules.startDraft(s));
      this.launchRule(ask.suggestion);
    }
  }

  protected dismissSuggestion(suggestion: RuleSuggestion): void {
    this.suggestions.update((list) => list.filter((x) => x.signature !== suggestion.signature));
    this.classification.dismissRuleSuggestion(suggestion.signature).subscribe();
  }

  /** Salva; com uma troca esperando ("Salvar e ir"), salvo abre a transação que esperava. */
  protected save(): void {
    const s = this.subject();
    const d = this.draft();
    if (!s || !d || !this.canSave()) {
      return;
    }
    const plan = rules.planSave(s, d);
    const id = s.transaction.id;
    this.saving.set(true);
    this.classification.correct(id, plan.correction).subscribe({
      next: (r) => {
        const notice = this.notice(s, plan);
        this.done(notice.text, notice.detail, r.batchId);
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

  /** O que o aviso diz depois de salvar: "só desta vez" (ADR-0027, item 1). */
  private notice(s: Subject, plan: SavePlan): { text: string; detail: string } {
    const c = plan.correction;
    const account = c.accountId === undefined || c.accountId === null ? null : this.accounts.label(c.accountId);
    return saveNotice(plan, payee.payeeName(s), payee.reportedName(s), account, 0);
  }

  /** Fecha o painel (ou vai para a transação que esperava) e avisa, com "Desfazer" para o lote da ação (ADR-0016). */
  private done(text: string, detail: string, batchId: number | null): void {
    this.undoService.offer(text, detail, batchId);
    this.drawer.saved.update((n) => n + 1);
    this.saving.set(false);
    const ask = this.askRule();
    if (ask) {
      // "Salvar e abrir a regra": o painel fica, recarregado, com o diálogo por cima
      this.drawer.switchTo.set(null);
      this.reload.update((n) => n + 1);
      this.launchRuleAfterSave(ask.suggestion);
    } else if (this.drawer.switchTo()) {
      this.drawer.confirmSwitch();
    } else {
      this.close();
    }
    this.overview.refresh();
  }

  /** Abre o diálogo da transação que acabou de ser salva (o recarregar ainda não terminou: vale o id). */
  private launchRuleAfterSave(suggestion: RuleSuggestion | null): void {
    const id = this.drawer.transactionId();
    this.askRule.set(null);
    if (id !== null) {
      this.ruleDialog.open(id, { suggestion, origin: this.panel()?.nativeElement ?? null });
    }
  }

  private fail(e: unknown): void {
    this.saving.set(false);
    this.error.set(apiMessage(e));
  }
}
