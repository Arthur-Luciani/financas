import { Component, DestroyRef, ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { Subscription, catchError, forkJoin, map, of, switchMap } from 'rxjs';

import { AccountStore } from '../ledger/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { LedgerApi } from '../api/ledger-api';
import { SourcesApi } from '../api/sources-api';
import { ChangeSet, Entry, OrderResult, ReviewGuess, RuleSuggestion, SourceRecord } from '../api/types';
import { causeLabel } from '../shared/history';
import { UndoService } from '../shared/undo';
import { channelLabel, counters, facts, statusPending } from '../ledger/transactions';
import { OverviewStore } from '../shared/overview-store';
import { formatBrl, formatDateTime, formatDayMonth, maskAmounts } from '../shared/format';
import { SidePanels } from '../shared/side-panels';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { valuesHidden } from '../shared/privacy';
import { Money } from '../shared/ui/money';
import { SidePanel } from '../shared/ui/side-panel';
import { Skeleton } from '../shared/ui/skeleton';
import { Tip } from '../shared/ui/tip';
import { UnsavedChoice } from '../shared/ui/unsaved-choice';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { CategoryPicker } from '../shared/ui/category-picker';
import { SplitDialog } from './split-dialog';
import { SplitBillResult } from '../api/types';
import * as rules from './correction';
import { MAX_TITLE_LENGTH, describeCondition, normalize } from '../shared/rule-text';
import { Draft } from './correction';
import * as payee from '../shared/payee';
import { Subject } from '../shared/payee';
import { outcomeNotice } from '../shared/learned';
import { formatPayload } from './source-record';
import { neighbor, panelKey, positionOf, typingIn } from '../shared/list-panel';
import { PanelPosition } from '../shared/ui/panel-position';
import { Viewport } from '../shared/viewport';
import { BackCloses } from '../shared/back-closes';
import { SheetDrag } from '../shared/sheet-drag';
import { guessReason } from '../shared/guess';
import { Dialog } from '../shared/ui/dialog';

/** Quantos palpites a folha do celular mostra em "Para onde foi?" (#627, "Em aberto" 1: só os com base). */
const MAX_GUESSES = 3;

/** Os resultados em que a pessoa pode buscar o pedido (o "achou" já deu o nome). */
const SEARCHABLE: readonly OrderResult['status'][] = ['NOTHING', 'AMBIGUOUS', 'NOT_SEARCHED', 'WAITING'];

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
 *
 * No celular (`Viewport.phone`, #627) o mesmo painel é uma folha que sobe: "Para onde foi?" no topo, com os palpites
 * de categoria em botões grandes (tocar num salva na hora, com o aviso e o Desfazer) e "Outra categoria…" (o seletor
 * numa folha própria); depois o resto da correção, rolando, com "Como veio do banco" e o Histórico recolhidos no lugar
 * das abas, e o Salvar parado no pé. O voltar do Android fecha a folha de cima.
 */
@Component({
  selector: 'app-transaction-drawer',
  imports: [
    CategoryPicker,
    SplitDialog,
    RouterLink,
    NgTemplateOutlet,
    SidePanel,
    PanelPosition,
    Tip,
    Money,
    Skeleton,
    UnsavedChoice,
    Dialog,
    SheetDrag,
  ],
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
  /** o painel lateral comum: a troca que espera a alteração não salva */
  protected readonly panels = inject(SidePanels);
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
  protected readonly entries = signal<ChangeSet[] | null>(null);
  /** Como veio do banco (null enquanto carrega). */
  protected readonly records = signal<FactRecords[] | null>(null);
  /** O resultado da busca do pedido no email (null quando a transação não tem busca: não é gasto, por exemplo). */
  protected readonly order = signal<OrderResult | null>(null);
  /** O "buscar de novo" está em curso. */
  protected readonly ordering = signal(false);
  /** O motivo de o "buscar de novo" não ter dado certo (o Gmail fora, por exemplo). */
  protected readonly orderError = signal<string | null>(null);
  /**
   * A busca pela pessoa vale para "sem email", "ambíguo", "ainda não buscado" e "esperando a fonte", com o email
   * configurado (o "achou" já deu o nome).
   */
  protected readonly canSearch = computed(() => {
    const o = this.order();
    return !!o && o.configured && SEARCHABLE.includes(o.status);
  });
  /** O gasto ainda sem resultado guardado: o botão é "Buscar agora", e não "Buscar de novo". */
  protected readonly neverSearched = computed(() => {
    const status = this.order()?.status;
    return status === 'NOT_SEARCHED' || status === 'WAITING';
  });
  /** O que a linha "Pedido" diz. */
  protected readonly orderText = computed(() => {
    const o = this.order();
    switch (o?.status) {
      case 'AMBIGUOUS':
        return 'Pedido no email: mais de um pedido serve';
      case 'NOT_SEARCHED':
        return 'Pedido no email: ainda não buscado';
      case 'WAITING':
        return o.reason ? `Pedido no email: esperando (${o.reason})` : 'Pedido no email: esperando o Gmail ou o Ollama';
      default:
        return 'Pedido no email: não achado';
    }
  });

  protected readonly open = computed(() => this.drawer.transactionId() !== null);
  /** "2 de 5": a posição na lista de onde o painel foi aberto; null sem lista */
  protected readonly position = computed(() => positionOf(this.drawer.ids(), this.drawer.transactionId()));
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

  /** As partes de uma transação dividida (categoria e contas a receber); vazio se não é dividida. */
  protected readonly parts = computed(() => {
    const s = this.subject();
    const list = s ? counters(s.transaction) : [];
    return list.length > 1 ? list : [];
  });
  protected readonly divided = computed(() => this.parts().length > 0);
  /** "Dividir" só em saída com um fato, fora de abertura e de juntada. */
  protected readonly dividable = computed(
    () => !this.fixed() && !this.joined() && this.allFacts().length === 1 && this.direction() === 'OUT',
  );
  /** o diálogo de divisão está aberto */
  protected readonly splitting = signal(false);
  protected readonly phone = inject(Viewport).phone;
  /** Os palpites de categoria da transação aberta, na ordem da API (só no celular). */
  protected readonly guesses = signal<ReviewGuess[]>([]);
  /** A folha "Outra categoria…" está aberta (celular). */
  protected readonly picking = signal(false);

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

  /** "Para onde foi?": no celular, na transação que se classifica aqui (fora da abertura, da juntada e da dividida). */
  protected readonly showGuesses = computed(() => this.phone() && !!this.draft() && !this.fixed() && !this.divided());
  /** Os botões dos palpites: até 3, com o motivo em uma frase (o mesmo texto da revisão). */
  protected readonly guessRows = computed(() => {
    const chosen = this.draft()?.accountId ?? null;
    return this.guesses()
      .slice(0, MAX_GUESSES)
      .map((g) => {
        const label = this.accounts.label(g.accountId);
        return { accountId: g.accountId, label, reason: guessReason(g, label), current: g.accountId === chosen };
      });
  });
  /** A categoria de agora já é um dos palpites (o "Outra categoria…" não a repete). */
  protected readonly currentGuessed = computed(() => this.guessRows().some((g) => g.current));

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
    this.drawer.hasUnsaved = () => this.dirty();
    // no celular, o voltar do Android fecha o painel, como o × (#627); fechado pelo ×, a entrada do voltar sai
    const back = inject(BackCloses);
    let release: (() => void) | null = null;
    effect(() => {
      const open = this.open();
      untracked(() => {
        if (open && release === null) {
          release = back.push(() => {
            release = null;
            this.close();
          });
        } else if (!open && release !== null) {
          const done = release;
          release = null;
          done();
        }
      });
    });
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
      })
        .pipe(
          // a regra que ela seguiu, pelo id: a lista das regras é paginada
          switchMap((loaded) =>
            (loaded.resolution.followedRuleId === null
              ? of(null)
              : this.classification.rule(loaded.resolution.followedRuleId).pipe(catchError(() => of(null)))
            ).pipe(map((followed) => ({ ...loaded, followed }))),
          ),
        )
        .subscribe({
          next: ({ transaction, resolution, followed }) => {
            const rule = followed?.rule ?? null;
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
    // os palpites de "Para onde foi?": só no celular (também se a janela estreitar com o painel aberto), uma vez por
    // transação aberta, e só na que se classifica aqui
    let guessed: string | null = null;
    let guessing = Subscription.EMPTY;
    effect(() => {
      const want = this.showGuesses();
      const id = this.drawer.transactionId();
      // cada transação aberta (e cada recarga dela) pede de novo
      const key = `${id}:${this.reload()}`;
      untracked(() => {
        if (guessed !== null && guessed !== key) {
          guessing.unsubscribe();
          guessed = null;
        }
        if (!want || id === null || guessed === key) return;
        guessed = key;
        guessing = this.loadGuesses(id);
      });
    });
    inject(DestroyRef).onDestroy(() => guessing.unsubscribe());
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

  /** O "buscar de novo" (ou "agora") do pedido no email (ADR-0045): síncrono; o resultado ou o motivo aparecem na hora. */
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
    this.splitting.set(false);
    this.suggestions.set([]);
    this.guesses.set([]);
    this.picking.set(false);
    this.entries.set(null);
    this.records.set(null);
    this.order.set(null);
    this.ordering.set(false);
    this.orderError.set(null);
    this.saving.set(false);
    this.tab.set('main');
  }

  /** Os palpites, depois de as contas deles estarem no cache (o botão mostra o caminho da categoria). */
  private loadGuesses(id: number): Subscription {
    return this.classification
      .guesses(id)
      .pipe(
        switchMap((list) => {
          const shown = list.slice(0, MAX_GUESSES);
          return this.accounts.load(shown.map((g) => g.accountId)).pipe(map(() => shown));
        }),
        catchError(() => of([])),
      )
      .subscribe((list) => this.guesses.set(list));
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
    if (!this.open() || this.ruleDialog.request() !== null || this.splitting() || this.picking() || e.defaultPrevented) {
      return;
    }
    const picker = this.picker();
    // Esc, ↑ e ↓: a regra comum das listas com painel (shared/list-panel.ts)
    const key = panelKey(e, this.panel()?.nativeElement);
    if (key === 'close') {
      if (picker?.opened()) {
        picker.close();
      } else {
        this.close();
      }
      return;
    }
    if (key && !picker?.opened()) {
      if (this.position()) {
        e.preventDefault();
        this.step(key === 'previous' ? -1 : 1);
      }
      return;
    }
    if (typingIn(e.target) || e.ctrlKey || e.metaKey || e.altKey || this.tab() !== 'main' || this.fixed() || !picker) {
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
    const next = neighbor(this.drawer.ids(), this.drawer.transactionId(), delta);
    if (next !== undefined) {
      this.drawer.open(next, this.drawer.ids(), true);
    }
  }

  /** Puxar a folha fecha só sem alteração não salva (#643): com ela, a folha volta ao lugar; o × continua descartando. */
  protected readonly canDragClose = (): boolean => !this.dirty();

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

  /**
   * Um palpite (ou a "Outra categoria…") escolhido no celular: marca a categoria e salva na hora, com o aviso e o
   * Desfazer de sempre (o "dois toques" do desenho, #627). A mesma categoria, sem outra mudança, só fecha. Com outra
   * mudança por salvar (o nome, a anotação), ou se salvar tira a transação da regra que ela segue, só marca: o aviso da
   * regra aparece embaixo de "Para onde foi?", e quem decide é o Salvar do pé.
   */
  protected choose(accountId: number): void {
    const before = this.draft();
    if (this.saving() || !before) {
      return;
    }
    this.patch({ accountId });
    if (!this.dirty()) {
      this.close();
    } else if (this.canSave() && !this.otherDirty(before) && !this.leavesRule()) {
      this.save();
    }
  }

  /** Há mudança no rascunho além da categoria (o nome, a anotação, fora da rotina)? */
  private otherDirty(d: Draft): boolean {
    const s = this.subject();
    return !!s && rules.isDirty(s, { ...d, accountId: rules.startDraft(s).accountId });
  }

  /** A categoria escolhida na folha "Outra categoria…": fecha a folha e salva, como um palpite. */
  protected pickOther(accountId: number): void {
    this.picking.set(false);
    this.choose(accountId);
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
        const notice = outcomeNotice(r.outcome, r.resolution.name, (account) => this.accounts.label(account));
        this.done(notice.text, notice.detail, r.changeSetId);
      },
      error: (e) => this.fail(e),
    });
  }

  /** O racha gravado: avisa com Desfazer (a alteração do back) e fecha o diálogo e o painel. */
  protected splitSaved(done: { result: SplitBillResult; mine: number; debt: number; category: string }): void {
    this.splitting.set(false);
    this.done(
      'Dividida',
      `Sua parte ${formatBrl(done.mine)} em ${done.category}, ${formatBrl(done.debt)} a receber.`,
      done.result.changeSetId,
    );
  }

  /** Separa a transação juntada nas duas de antes (cada uma volta a ser classificada). */
  protected separate(): void {
    const s = this.subject();
    if (!s || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.ledger.separate(s.transaction.id).subscribe({
      next: (r) => this.done('Separadas', `${r.transactions.length} transações de novo.`, r.changeSetId),
      error: (e) => this.fail(e),
    });
  }

  /** Fecha o painel (ou vai para a transação que esperava) e avisa, com "Desfazer" para a alteração da ação (ADR-0016). */
  private done(text: string, detail: string, changeSetId: number | null): void {
    this.undoService.offer(text, detail, changeSetId);
    this.drawer.saved.update((n) => n + 1);
    this.saving.set(false);
    const ask = this.askRule();
    if (ask) {
      // "Salvar e abrir a regra": o painel fica, recarregado, com o diálogo por cima
      this.panels.stay();
      this.reload.update((n) => n + 1);
      this.launchRuleAfterSave(ask.suggestion);
    } else if (this.panels.waiting()) {
      this.panels.proceed();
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
