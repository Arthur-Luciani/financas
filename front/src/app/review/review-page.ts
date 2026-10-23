import { Component, ElementRef, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { Router } from '@angular/router';

import { AccountStore } from '../account/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { LedgerApi } from '../api/ledger-api';
import { Account, CorrectionScope, JoinSuggestion, ReviewItem, ReviewResult, RuleSuggestion } from '../api/types';
import { AccountNode, CATEGORY_KEYS, pickerGroups } from '../ledger/accounts';
import { amountOf, channelLabel, channelOf, facts } from '../ledger/transactions';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, formatMoney, monthName } from '../shared/format';
import { PrivacyToggle } from '../shared/privacy';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { MAX_TITLE_LENGTH, normalize } from '../transaction/correction';
import { reviewNotice } from '../transaction/learned';
import { TransactionDrawerStore } from '../transaction/transaction-drawer';
import { joinQuestion, suggestionsIn } from './join';

/** Lembrar o item: não; para o favorecido; quando for o mesmo valor. */
type RememberMode = 'off' | 'payee' | 'amount';

interface Feedback {
  title: string;
  detail: string;
}

/** Uma decisão feita nesta revisão, para o "Desfazer" (Z). */
interface Done {
  batchId: number | null;
  /** quantas saíram da fila com ela (a escolhida e as iguais) */
  count: number;
}

/**
 * A revisão de um mês ("Revisar agosto"), em tela cheia, sobre a fila do Livro (as pendentes em "A
 * classificar", R3). Um item por vez; em cima, as sugestões de junção do mês.
 *
 * Atalhos: 1..9, 0, - escolhem a categoria do grupo principal (despesas na saída, receitas na
 * entrada); se ela tiver subcategorias, abre o 2º passo (1..9 = subcategoria, 0 ou Enter = só a
 * categoria, Esc = voltar). N = nova categoria, E = fora da rotina, L = lembrar (alterna: não / para
 * o favorecido / quando for o mesmo valor), T = dar um nome, Z = desfazer, Esc (no 1º passo) =
 * voltar para o mês.
 */
@Component({
  selector: 'app-review-page',
  imports: [EmptyState, Money, Tag, PrivacyToggle, Skeleton],
  templateUrl: './review-page.html',
  styleUrl: './review-page.css',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class ReviewPage {
  private readonly api = inject(ClassificationApi);
  private readonly ledger = inject(LedgerApi);
  private readonly historyApi = inject(HistoryApi);
  private readonly router = inject(Router);
  private readonly overview = inject(OverviewStore);
  private readonly drawer = inject(TransactionDrawerStore);
  protected readonly accounts = inject(AccountStore);

  /** Parâmetro de rota `:period`; sem ele, o primeiro mês com pendentes. */
  readonly period = input<string>();

  protected readonly current = computed(() => this.queue()[0] ?? null);
  protected readonly month = computed(() => this.period() ?? null);
  protected readonly monthLabel = computed(() => {
    const m = this.month();
    return m ? monthName(m) : '';
  });

  protected readonly queue = signal<ReviewItem[]>([]);
  protected readonly joins = signal<JoinSuggestion[]>([]);
  /** sugestão de regra para o item da vez (ADR-0012, item 7); null se nenhuma */
  protected readonly suggestion = signal<RuleSuggestion | null>(null);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly reviewedCount = signal(0);
  protected readonly feedback = signal<Feedback | null>(null);
  private readonly history = signal<Done[]>([]);
  /** a última carga da fila: resposta de uma carga mais velha é descartada */
  private loadSeq = 0;

  protected readonly extraordinary = signal(false);
  /** `null` = usar o padrão do item atual (`remember`). */
  private readonly rememberOverride = signal<RememberMode | null>(null);
  /** 2º passo: categoria escolhida que tem subcategorias. */
  protected readonly parent = signal<AccountNode | null>(null);
  /** Formulário de nova categoria (no 2º passo, cria subcategoria de `parent`). */
  protected readonly creating = signal(false);
  protected readonly createError = signal<string | null>(null);
  private readonly newNameInput = viewChild<ElementRef<HTMLInputElement>>('newName');
  private readonly titleInput = viewChild<ElementRef<HTMLInputElement>>('titleInput');
  /** O que o usuário digitou no nome do item atual; `null` = não mexeu. */
  protected readonly titleDraft = signal<string | null>(null);
  /** O que o campo de nome mostra: o digitado ou o nome atual do item. */
  protected readonly shownName = computed(() => this.titleDraft() ?? this.current()?.name ?? '');

  protected readonly upcoming = computed(() => this.queue().slice(1));

  /** Na saída, as despesas com os atalhos; na entrada, as receitas. Depois o resto. */
  protected readonly groups = computed(() => {
    const item = this.current();
    const direction = item && amountOf(item.transaction) > 0 ? 'IN' : 'OUT';
    const exclude = item ? facts(item.transaction).map((e) => e.accountId) : [];
    return pickerGroups(this.accounts.options(), direction, exclude);
  });
  protected readonly primary = computed(() => this.groups()[0].nodes.map((node, i) => ({ node, key: CATEGORY_KEYS[i] ?? null })));

  /** O nome informado pelo banco, normalizado (para achar as iguais na fila). */
  private keyOf(item: ReviewItem): string {
    return normalize(facts(item.transaction)[0]?.counterparty?.name);
  }

  /** Como dá para lembrar o item: para o favorecido (conta padrão) e quando for o mesmo valor. */
  private readonly rememberModes = computed<RememberMode[]>(() => {
    const item = this.current();
    return item && this.keyOf(item) ? ['off', 'payee', 'amount'] : ['off'];
  });
  protected readonly canRemember = computed(() => this.rememberModes().length > 1);
  protected readonly rememberMode = computed<RememberMode>(() => {
    const override = this.rememberOverride();
    if (override !== null && this.rememberModes().includes(override)) {
      return override;
    }
    return this.current()?.remember && this.rememberModes().includes('payee') ? 'payee' : 'off';
  });
  protected readonly remember = computed(() => this.rememberMode() !== 'off');
  /** O nome do item foi editado? */
  protected readonly titleEdited = computed(() => {
    const draft = this.titleDraft();
    return draft !== null && draft.trim() !== (this.current()?.name ?? '');
  });
  /** Outras pendentes que o "lembrar" alcança (saem juntas). */
  protected readonly sameCount = computed(() => this.upcoming().filter((i) => this.isSameAsCurrent(i, true)).length);
  protected readonly total = computed(() => this.reviewedCount() + this.queue().length);
  protected readonly progress = computed(() => (this.total() === 0 ? 100 : Math.round((this.reviewedCount() / this.total()) * 100)));
  protected readonly canUndo = computed(() => this.history().some((d) => d.batchId !== null));

  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly amountOf = amountOf;
  protected readonly joinQuestion = joinQuestion;

  constructor() {
    this.accounts.ensureLoaded();
    // a sugestão acompanha o item da vez
    effect((onCleanup) => {
      const item = this.current();
      this.suggestion.set(null);
      if (!item || !this.keyOf(item)) {
        return;
      }
      const sub = this.api.ruleSuggestions(item.transaction.id).subscribe((list) => this.suggestion.set(list[0] ?? null));
      onCleanup(() => sub.unsubscribe());
    });
    // a regra criada pela sidebar tira itens da fila: recarrega sem zerar o progresso
    const savedAtStart = this.drawer.saved();
    effect(() => {
      if (this.drawer.saved() > savedAtStart) {
        const month = untracked(() => this.month());
        if (month) {
          // o que a regra tirou da fila conta como revisado
          untracked(() => this.load(month, false, true));
        }
      }
    });
    if (!this.overview.loaded()) {
      this.overview.refresh();
    }
    // (re)carrega a fila quando o mês muda. Sem :period, fixa o primeiro mês pendente na URL uma
    // vez (senão, ao terminar o mês, a tela pularia sozinha para o próximo). Só lê a visão geral
    // quando não há mês: com mês, o refresh a cada decisão não pode disparar este efeito (zeraria
    // o progresso).
    effect(() => {
      const month = this.month();
      if (month) {
        untracked(() => this.load(month));
        return;
      }
      const overview = this.overview.overview();
      if (overview) {
        const first = overview.toReview[0]?.period;
        untracked(() => void this.router.navigate(first ? ['/revisar', first] : ['/mes'], { replaceUrl: true }));
      }
    });
  }

  protected channel(item: ReviewItem): string {
    return channelLabel(channelOf(item.transaction));
  }

  protected reported(item: ReviewItem): string {
    const f = facts(item.transaction)[0];
    return f?.counterparty?.name ?? f?.description ?? '';
  }

  /** Aceitar: abre a sidebar com a regra da sugestão preenchida e a prévia. */
  protected openSuggestion(): void {
    const item = this.current();
    const s = this.suggestion();
    if (item && s) {
      this.drawer.open(item.transaction.id, s);
    }
  }

  protected dismissSuggestion(): void {
    const s = this.suggestion();
    if (s) {
      this.suggestion.set(null);
      this.api.dismissRuleSuggestion(s.signature).subscribe();
    }
  }

  /** Juntar as duas (a primeira fica); as duas saem da fila. */
  protected join(s: JoinSuggestion): void {
    const month = this.month();
    if (this.busy() || !month) {
      return;
    }
    this.busy.set(true);
    const leaving = this.queue().filter((i) => i.transaction.id === s.first.id || i.transaction.id === s.second.id).length;
    this.ledger.join(s.first.id, s.second.id).subscribe({
      next: (r) => {
        this.reviewedCount.update((n) => n + leaving);
        this.history.update((h) => [...h, { batchId: r.batchId, count: leaving }]);
        this.feedback.set({ title: 'Juntadas', detail: 'Ficam fora do gasto. Para separar, abra a transação.' });
        this.overview.refresh();
        this.load(month, false);
      },
      error: (e) => {
        this.busy.set(false);
        this.feedback.set({ title: 'Não deu para juntar', detail: apiMessage(e) });
      },
    });
  }

  protected dismissJoin(s: JoinSuggestion): void {
    this.joins.update((list) => list.filter((x) => x.signature !== s.signature));
    this.api.dismissJoinSuggestion(s.signature).subscribe();
  }

  protected back(): void {
    const m = this.month();
    void this.router.navigate(m ? ['/mes', m] : ['/mes']);
  }

  /**
   * O item sai junto com o atual? Mesmo nome informado e, no "quando for", mesmo valor.
   * Aproximado (a tela só vê o nome do banco), o back decide de verdade.
   */
  protected isSameAsCurrent(item: ReviewItem, ignoreMode = false): boolean {
    const current = this.current();
    const mode = this.rememberMode();
    if (!current || (!ignoreMode && mode === 'off') || !this.keyOf(item)) {
      return false;
    }
    if (this.keyOf(item) !== this.keyOf(current)) {
      return false;
    }
    return mode !== 'amount' || amountOf(item.transaction) === amountOf(current.transaction);
  }

  /** L: não lembrar -> lembrar para o favorecido -> lembrar quando for o mesmo valor. */
  protected toggleRemember(): void {
    const modes = this.rememberModes();
    if (modes.length > 1) {
      this.rememberOverride.set(modes[(modes.indexOf(this.rememberMode()) + 1) % modes.length]);
    }
  }

  /** 1º passo: categoria de topo. Com subcategorias, abre o 2º passo. */
  protected pick(node: AccountNode): void {
    if (node.children.length > 0) {
      this.parent.set(node);
      this.creating.set(false);
    } else {
      this.choose(node.account);
    }
  }

  protected focusTitle(): void {
    const field = this.titleInput()?.nativeElement;
    field?.focus();
    field?.select();
  }

  protected openCreate(): void {
    this.creating.set(true);
    this.createError.set(null);
    setTimeout(() => this.newNameInput()?.nativeElement.focus());
  }

  protected cancelCreate(): void {
    this.creating.set(false);
    this.createError.set(null);
  }

  /** Cria a categoria (ou subcategoria, no 2º passo) e já classifica o item com ela. */
  protected submitCreate(name: string): void {
    const trimmed = name.trim();
    if (!trimmed || this.busy()) {
      return;
    }
    const parent = this.parent()?.account;
    const request = parent
      ? { name: trimmed, type: 'CATEGORY' as const, parentId: parent.id }
      : { name: trimmed, type: 'CATEGORY' as const, klass: this.groups()[0].klass ?? 'EXPENSE' };
    this.busy.set(true);
    this.accounts.create(request).subscribe({
      next: (r) => {
        this.creating.set(false);
        this.busy.set(false);
        this.choose(r.account);
      },
      error: (e) => {
        this.createError.set(apiMessage(e));
        this.busy.set(false);
      },
    });
  }

  protected choose(account: Account): void {
    const item = this.current();
    if (!item || this.busy()) {
      return;
    }
    const mode = this.rememberMode();
    const scope: CorrectionScope = mode === 'payee' ? 'PAYEE' : mode === 'amount' ? 'AMOUNT' : 'ONLY_THIS';
    const title = this.titleEdited() ? (this.titleDraft() ?? '').trim() : undefined;
    const name = title === undefined ? item.name : title || (item.payeeName ?? item.name);
    const extraordinary = this.extraordinary();
    this.busy.set(true);
    this.api.classify(item.transaction.id, { scope, accountId: account.id, extraordinary, title }).subscribe({
      next: (result) => {
        const done = new Set([item.transaction.id, ...result.leftTheQueue]);
        this.queue.update((q) => q.filter((i) => !done.has(i.transaction.id)));
        this.reviewedCount.update((n) => n + done.size);
        this.history.update((h) => [...h, { batchId: result.batchId, count: done.size }]);
        this.feedback.set(this.describe(item, name, title, account, scope, extraordinary, result));
        this.resetOptions();
        this.busy.set(false);
        this.overview.refresh();
      },
      error: (e) => {
        this.busy.set(false);
        this.feedback.set({ title: 'Não deu para classificar', detail: apiMessage(e) });
      },
    });
  }

  /** Z: desfaz a última decisão pelo histórico (ADR-0016) e devolve os itens à fila. */
  protected undo(): void {
    const last = this.history().at(-1);
    const month = this.month();
    if (!last || !month || this.busy() || last.batchId === null) {
      return;
    }
    this.busy.set(true);
    this.historyApi.undo(last.batchId).subscribe({
      next: () => {
        this.history.update((h) => h.slice(0, -1));
        this.reviewedCount.update((n) => Math.max(0, n - last.count));
        this.feedback.set(null);
        this.resetOptions();
        this.overview.refresh();
        this.load(month, false);
      },
      error: (e) => {
        this.busy.set(false);
        this.feedback.set({ title: 'Não deu para desfazer', detail: apiMessage(e) });
      },
    });
  }

  protected onKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement | null;
    if (
      event.ctrlKey ||
      event.metaKey ||
      event.altKey ||
      target?.closest('input, textarea, select') ||
      this.drawer.transactionId() !== null
    ) {
      return;
    }
    const key = event.key.toLowerCase();
    const parent = this.parent();

    if (key === 'escape') {
      event.preventDefault();
      if (this.creating()) {
        this.cancelCreate();
      } else if (parent) {
        this.parent.set(null);
      } else {
        this.back();
      }
      return;
    }

    if (parent) {
      const index = Number(key) - 1;
      if (key === 'enter' || key === '0') {
        event.preventDefault();
        this.choose(parent.account);
      } else if (/^[1-9]$/.test(key) && parent.children[index]) {
        event.preventDefault();
        this.choose(parent.children[index]);
      } else if (key === 'n') {
        event.preventDefault();
        this.openCreate();
      }
      return;
    }

    const hit = this.primary().find((p) => p.key === key);
    if (hit) {
      event.preventDefault();
      this.pick(hit.node);
    } else if (key === 'n') {
      event.preventDefault();
      this.openCreate();
    } else if (key === 'e') {
      event.preventDefault();
      this.extraordinary.update((v) => !v);
    } else if (key === 'l') {
      event.preventDefault();
      this.toggleRemember();
    } else if (key === 't') {
      event.preventDefault();
      this.focusTitle();
    } else if (key === 'z') {
      event.preventDefault();
      this.undo();
    }
  }

  /**
   * @param fresh     true ao entrar no mês (zera o progresso); false ao recarregar depois de desfazer
   * @param countLeft as que saíram da fila desde a carga anterior contam como revisadas
   */
  private load(month: string, fresh = true, countLeft = false): void {
    if (fresh) {
      this.loading.set(true);
      this.reviewedCount.set(0);
      this.history.set([]);
      this.feedback.set(null);
      this.resetOptions();
    }
    const seq = ++this.loadSeq;
    const before = this.queue().map((i) => i.transaction.id);
    this.api.review(month).subscribe({
      next: (items) => {
        if (seq !== this.loadSeq) {
          return;
        }
        if (countLeft) {
          const now = new Set(items.map((i) => i.transaction.id));
          this.reviewedCount.update((n) => n + before.filter((id) => !now.has(id)).length);
        }
        this.queue.set(items);
        this.loading.set(false);
        this.busy.set(false);
      },
      error: (e) => {
        if (seq !== this.loadSeq) {
          return;
        }
        this.loading.set(false);
        this.busy.set(false);
        this.feedback.set({ title: 'Não deu para carregar a fila', detail: apiMessage(e) });
      },
    });
    this.api.joinSuggestions().subscribe((list) => this.joins.set(suggestionsIn(list, month)));
  }

  private resetOptions(): void {
    this.extraordinary.set(false);
    this.rememberOverride.set(null);
    this.parent.set(null);
    this.creating.set(false);
    this.titleDraft.set(null);
  }

  /** @param name o nome com que o item ficou */
  /** O aviso depois de responder: o que o Cofre aprendeu, ou "só desta vez" e o porquê (ADR-0027, item 1). */
  private describe(
    item: ReviewItem,
    name: string,
    title: string | undefined,
    account: Account,
    scope: CorrectionScope,
    extraordinary: boolean,
    result: ReviewResult,
  ): Feedback {
    return reviewNotice({
      scope,
      payee: item.payeeName ?? item.name,
      name,
      account: this.accounts.label(account.id) || account.name,
      title: title ?? null,
      amount: amountOf(item.transaction),
      reported: facts(item.transaction)[0]?.counterparty?.name ?? null,
      generic: !item.remember && this.canRemember(),
      extraordinary,
      others: result.leftTheQueue.length,
    });
  }
}
