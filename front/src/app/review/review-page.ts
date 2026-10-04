import { Component, ElementRef, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';

import { Category, CategoryNode, CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, formatMoney, monthName } from '../shared/format';
import { KIND_LABELS, MAX_TITLE_LENGTH, payee, renamedFrom } from '../transaction/transaction-api';
import { HistoryApi } from '../history/history-api';
import { PendingItem, ReviewApi, ReviewResult } from './review-api';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { Tag } from '../shared/ui/tag';
import { PrivacyToggle } from '../shared/privacy';
import { Skeleton } from '../shared/ui/skeleton';
import { RuleApi, RuleSuggestion } from '../rule/rule-api';
import { TransactionDrawerStore } from '../transaction/transaction-drawer';

/** Lembrar o item: nao; para o favorecido; quando for o mesmo valor. */
type RememberMode = 'off' | 'payee' | 'amount';

interface Feedback {
  title: string;
  detail: string;
}

/**
 * A revisao de um mes ("Revisar agosto"), em tela cheia. Um item por vez.
 *
 * Atalhos: 1..9, 0, - escolhem a categoria; se ela tiver subcategorias, abre o 2o passo
 * (1..9 = subcategoria, 0 ou Enter = so a categoria, Esc = voltar). N = nova categoria,
 * E = extraordinario, L = lembrar (alterna: nao / para o favorecido / quando for o mesmo
 * valor), T = dar um nome (Enter volta aos atalhos, Esc desiste),
 * Z = desfazer, Esc (no 1o passo) = voltar para o mes. O nome vai junto com a categoria e
 * vale so para o item.
 */
@Component({
  selector: 'app-review-page',
  imports: [EmptyState, Money, Tag, PrivacyToggle, Skeleton],
  templateUrl: './review-page.html',
  styleUrl: './review-page.css',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class ReviewPage {
  private readonly api = inject(ReviewApi);
  private readonly historyApi = inject(HistoryApi);
  private readonly router = inject(Router);
  private readonly overview = inject(OverviewStore);
  protected readonly store = inject(CategoryStore);

  /** Parametro de rota `:period`; sem ele, o primeiro mes com pendentes. */
  readonly period = input<string>();

  protected readonly current = computed(() => this.queue()[0] ?? null);
  protected readonly month = computed(() => this.period() ?? null);
  protected readonly monthLabel = computed(() => {
    const m = this.month();
    return m ? monthName(m) : '';
  });

  protected readonly queue = signal<PendingItem[]>([]);
  /** sugestao de regra para o item da vez (ADR-0012, item 7); null se nenhuma */
  protected readonly suggestion = signal<RuleSuggestion | null>(null);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly reviewedCount = signal(0);
  protected readonly feedback = signal<Feedback | null>(null);
  private readonly history = signal<ReviewResult[]>([]);

  protected readonly extraordinary = signal(false);
  /** `null` = usar o padrao do item atual (`rememberByDefault`). */
  private readonly rememberOverride = signal<RememberMode | null>(null);
  /** 2o passo: categoria escolhida que tem subcategorias. */
  protected readonly parent = signal<CategoryNode | null>(null);
  /** Formulario de nova categoria (no 2o passo, cria subcategoria de `parent`). */
  protected readonly creating = signal(false);
  protected readonly createError = signal<string | null>(null);
  private readonly newNameInput = viewChild<ElementRef<HTMLInputElement>>('newName');
  private readonly titleInput = viewChild<ElementRef<HTMLInputElement>>('titleInput');
  /** O que o usuario digitou no nome do item atual; `null` = nao mexeu. */
  protected readonly titleDraft = signal<string | null>(null);
  /** O que o campo de nome mostra: o digitado ou o nome atual do item. */
  protected readonly shownName = computed(() => this.titleDraft() ?? this.current()?.transaction.name ?? '');

  protected readonly upcoming = computed(() => this.queue().slice(1));
  /**
   * Como da para lembrar o item: para o favorecido (categoria padrao; nao para generico,
   * que agrega compras diferentes) e quando for o mesmo valor (regra com condicao).
   */
  private readonly rememberModes = computed<RememberMode[]>(() => {
    const item = this.current();
    if (!item?.counterpartyKey) {
      return ['off'];
    }
    return item.transaction.genericPayee ? ['off', 'amount'] : ['off', 'payee', 'amount'];
  });
  protected readonly canRemember = computed(() => this.rememberModes().length > 1);
  protected readonly rememberMode = computed<RememberMode>(() => {
    const override = this.rememberOverride();
    if (override !== null && this.rememberModes().includes(override)) {
      return override;
    }
    return this.current()?.rememberByDefault && this.rememberModes().includes('payee') ? 'payee' : 'off';
  });
  protected readonly remember = computed(() => this.rememberMode() !== 'off');
  /** O nome do item foi editado? */
  protected readonly titleEdited = computed(() => {
    const draft = this.titleDraft();
    return draft !== null && draft.trim() !== (this.current()?.transaction.name ?? '');
  });
  /** Outras pendentes que o "lembrar" alcanca (saem juntas). */
  protected readonly sameCount = computed(() => this.upcoming().filter((i) => this.isSameAsCurrent(i, true)).length);
  protected readonly total = computed(() => this.reviewedCount() + this.queue().length);
  protected readonly progress = computed(() =>
    this.total() === 0 ? 100 : Math.round((this.reviewedCount() / this.total()) * 100),
  );
  protected readonly canUndo = computed(() => this.history().length > 0);

  protected readonly kindLabels = KIND_LABELS;
  protected readonly payee = payee;
  protected readonly renamedFrom = renamedFrom;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;

  private readonly ruleApi = inject(RuleApi);
  private readonly drawer = inject(TransactionDrawerStore);

  constructor() {
    this.store.ensureLoaded();
    // a sugestao acompanha o item da vez
    effect((onCleanup) => {
      const item = this.current();
      this.suggestion.set(null);
      if (!item || !item.counterpartyKey) {
        return;
      }
      const sub = this.ruleApi.suggestions(item.transaction.id).subscribe((list) => this.suggestion.set(list[0] ?? null));
      onCleanup(() => sub.unsubscribe());
    });
    // a regra criada pela sidebar tira itens da fila: recarrega sem zerar o progresso
    const savedAtStart = this.drawer.saved();
    effect(() => {
      if (this.drawer.saved() > savedAtStart) {
        const month = untracked(() => this.month());
        if (month) {
          untracked(() => this.load(month, false));
        }
      }
    });
    if (!this.overview.loaded()) {
      this.overview.refresh();
    }
    // (re)carrega a fila quando o mes muda. Sem :period, fixa o primeiro mes pendente na
    // URL uma vez (senao, ao terminar o mes, a tela pularia sozinha para o proximo).
    // So le a visao geral quando nao ha mes: com mes, o refresh a cada decisao nao pode
    // disparar este efeito (zeraria o progresso).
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

  /** Aceitar: abre a sidebar com a regra da sugestao preenchida e a previa. */
  protected openSuggestion(): void {
    const item = this.current();
    const s = this.suggestion();
    if (item && s) {
      this.drawer.open(item.transaction, s);
    }
  }

  protected dismissSuggestion(): void {
    const s = this.suggestion();
    if (s) {
      this.suggestion.set(null);
      this.ruleApi.dismiss(s.signature).subscribe();
    }
  }

  protected back(): void {
    const m = this.month();
    void this.router.navigate(m ? ['/mes', m] : ['/mes']);
  }

  /**
   * O item sai junto com o atual? Mesmo favorecido e, no "quando for", mesmo valor e
   * direcao. Aproximado (a tela so ve a chave do extrato), o backend decide de verdade.
   */
  protected isSameAsCurrent(item: PendingItem, ignoreMode = false): boolean {
    const current = this.current();
    const mode = this.rememberMode();
    if (!current || (!ignoreMode && mode === 'off') || !item.counterpartyKey) {
      return false;
    }
    if (item.counterpartyKey !== current.counterpartyKey) {
      return false;
    }
    return mode !== 'amount' || item.transaction.amount === current.transaction.amount;
  }

  /** L: nao lembrar -> lembrar para o favorecido -> lembrar quando for o mesmo valor. */
  protected toggleRemember(): void {
    const modes = this.rememberModes();
    if (modes.length > 1) {
      this.rememberOverride.set(modes[(modes.indexOf(this.rememberMode()) + 1) % modes.length]);
    }
  }

  /** 1o passo: categoria de topo. Com subcategorias, abre o 2o passo. */
  protected pick(node: CategoryNode): void {
    if (node.children.length > 0) {
      this.parent.set(node);
      this.creating.set(false);
    } else {
      this.choose(node.category);
    }
  }

  protected focusTitle(): void {
    const input = this.titleInput()?.nativeElement;
    input?.focus();
    input?.select();
  }

  /**
   * O nome a enviar com a decisao: `undefined` se nao mudou. Sem "lembrar", vale so para o
   * item; com "lembrar", vira o apelido do favorecido. Vazio tira.
   */
  private titleToSend(item: PendingItem): string | undefined {
    return this.titleEdited() ? (this.titleDraft() ?? '').trim() : undefined;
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

  /** Cria a categoria (ou subcategoria, no 2o passo) e ja categoriza o item com ela. */
  protected submitCreate(name: string): void {
    const trimmed = name.trim();
    if (!trimmed || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.store.create(trimmed, this.parent()?.category.id ?? null).subscribe({
      next: (created) => {
        this.creating.set(false);
        this.busy.set(false);
        this.choose(created);
      },
      error: (e: HttpErrorResponse) => {
        this.createError.set(e.error?.message ?? 'Não foi possível criar a categoria.');
        this.busy.set(false);
      },
    });
  }

  protected choose(category: Category): void {
    const item = this.current();
    if (!item || this.busy()) {
      return;
    }
    const mode = this.rememberMode();
    const scope = mode === 'payee' ? 'PAYEE' : mode === 'amount' ? 'AMOUNT' : 'ONLY_THIS';
    const title = this.titleToSend(item);
    const name = title === undefined ? item.transaction.name : title || item.transaction.payeeName;
    this.busy.set(true);
    this.api
      .categorize(item.transaction.id, { categoryId: category.id, extraordinary: this.extraordinary(), scope, title })
      .subscribe({
        next: (result) => {
          const done = new Set(result.transactionIds);
          this.queue.update((q) => q.filter((i) => !done.has(i.transaction.id)));
          this.reviewedCount.update((n) => n + done.size);
          this.history.update((h) => [...h, result]);
          this.feedback.set(this.describe(item, name, category, result));
          this.resetOptions();
          this.busy.set(false);
          this.overview.refresh();
        },
        error: () => this.busy.set(false),
      });
  }

  /** Z: desfaz a ultima decisao pelo historico (ADR-0010) e devolve os itens a fila. */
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
        this.reviewedCount.update((n) => Math.max(0, n - last.transactionIds.length));
        this.feedback.set(null);
        this.resetOptions();
        this.overview.refresh();
        this.load(month, false);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.feedback.set({ title: 'Não deu para desfazer', detail: e.error?.message ?? '' });
      },
    });
  }

  protected onKey(event: KeyboardEvent): void {
    const target = event.target as HTMLElement | null;
    if (event.ctrlKey || event.metaKey || event.altKey || target?.closest('input, textarea, select')) {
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
        this.choose(parent.category);
      } else if (/^[1-9]$/.test(key) && parent.children[index]) {
        event.preventDefault();
        this.choose(parent.children[index]);
      } else if (key === 'n') {
        event.preventDefault();
        this.openCreate();
      }
      return;
    }

    const node = this.store.tree().find((n) => n.key === key);
    if (node) {
      event.preventDefault();
      this.pick(node);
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

  /** @param fresh true ao entrar no mes (zera o progresso); false ao recarregar apos desfazer */
  private load(month: string, fresh = true): void {
    if (fresh) {
      this.loading.set(true);
      this.reviewedCount.set(0);
      this.history.set([]);
      this.feedback.set(null);
      this.resetOptions();
    }
    this.api.pending(month).subscribe((items) => {
      this.queue.set(items);
      this.loading.set(false);
      this.busy.set(false);
    });
  }

  private resetOptions(): void {
    this.extraordinary.set(false);
    this.rememberOverride.set(null);
    this.parent.set(null);
    this.creating.set(false);
    this.titleDraft.set(null);
  }

  /** @param name o nome com que o item ficou */
  private describe(item: PendingItem, name: string, category: Category, result: ReviewResult): Feedback {
    const label = this.store.label(category.id);
    const others = result.transactionIds.length - 1;
    if (result.remembered || others > 0) {
      return {
        title: `Aprendi: ${name} → ${label}`,
        detail: others > 0 ? `${others} iguais saíram da fila juntas.` : 'Nos próximos meses já vem categorizado.',
      };
    }
    return { title: `${name} → ${label}`, detail: 'Só este item, sem regra.' };
  }
}
