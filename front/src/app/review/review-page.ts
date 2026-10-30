import { Component, ElementRef, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { Router } from '@angular/router';

import { AccountStore } from '../account/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { LedgerApi } from '../api/ledger-api';
import {
  JoinSuggestion,
  ReviewEditPreview,
  ReviewGuess,
  ReviewItem,
  ReviewResult,
  ReviewedItem,
  RuleSuggestion,
  Transaction,
} from '../api/types';
import { amountOf, channelLabel, channelOf, counterAccountId, facts } from '../ledger/transactions';
import { OverviewStore } from '../overview/overview-store';
import { capitalize, formatDayMonth, monthName } from '../shared/format';
import { PrivacyToggle } from '../shared/privacy';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { CategoryPicker } from '../transaction/category-picker';
import { MAX_TITLE_LENGTH, normalize } from '../rule/rule-form';
import { reviewNotice } from '../transaction/learned';
import { RuleDialogStore } from '../rule/rule-dialog';
import { editChanged, editLines, editNotice, editTitle } from './edit';
import { effectLines, effectTitle, elsewhere, elsewhereText } from './effect';
import { guessReason } from './guess';
import { joinQuestion, suggestionsIn } from './join';
import { howText, nextPending } from './month-list';

/** Lembrar a categoria (ADR-0033, item 2): só esta; sempre para o favorecido. */
type RememberMode = 'only' | 'payee';

interface Feedback {
  title: string;
  detail: string;
}

/** Uma decisão feita nesta revisão, para o "Desfazer" (Z). */
interface Done {
  batchId: number | null;
  /** a escolhida, que volta a ser a da vez ao desfazer; `null` numa junção */
  transactionId: number | null;
}

/**
 * A revisão de um mês ("Revisar agosto"), em tela cheia, sobre a fila do Livro (as pendentes em "A
 * classificar", R3), como no desenho aprovado (#280). Um item por vez no cartão, com as sugestões de junção
 * do mês em cima; ao lado, o mês em dois blocos, "A revisar" e "Revisadas" (#262, item 8): clicar em
 * qualquer uma leva a ela, e escolher (ou "Pular") leva à próxima pendente depois da atual. Em tela
 * estreita, a lista desce para baixo do cartão. O aviso depois de decidir é um toast embaixo, com o Desfazer.
 *
 * A categoria se escolhe num passo só (#262): o palpite do Cofre (↵), com o motivo, e duas alternativas
 * (1, 2), quando há base; embaixo, a busca, com a lista suspensa ao focar ou digitar, que acha pelo caminho
 * ("farm" → Saúde › Farmácia), anda pelas setas, escolhe com o ↵ e cria categoria ou subcategoria ali mesmo.
 *
 * Clicar numa revisada abre o mesmo cartão para mudar a decisão (ADR-0033, item 5): a categoria atual, a
 * busca e o Lembrar como estava; "Ao salvar" diz o que muda (a prévia do back) e "Salvar alteração" (↵)
 * grava num lote novo.
 *
 * O nome digitado é desta transação; "Lembrar a categoria" começa em "Sempre para" o favorecido, que cria ou
 * edita a regra dele (ADR-0036). Regra com condição (valor, descrição) é no diálogo de regra.
 *
 * Atalhos: ↵ = o palpite, 1 e 2 = as alternativas, / = buscar, E = fora da rotina, L = lembrar (alterna: só esta / sempre para),
 * T = o nome (o foco no título), R = definir uma regra (o diálogo de regra), S = pular, Z = desfazer, Esc = voltar para o mês.
 */
@Component({
  selector: 'app-review-page',
  imports: [CategoryPicker, EmptyState, Money, Segmented, Tag, PrivacyToggle, Skeleton],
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
  private readonly ruleDialog = inject(RuleDialogStore);
  protected readonly accounts = inject(AccountStore);

  /** Parâmetro de rota `:period`; sem ele, o primeiro mês com pendentes. */
  readonly period = input<string>();

  /** A transação aberta (pendente ou revisada); `null` = a primeira pendente. */
  protected readonly selectedId = signal<number | null>(null);
  /** A revisada aberta: o cartão dela muda a decisão (ADR-0033, item 5). */
  protected readonly shownReviewed = computed(() => {
    const id = this.selectedId();
    return id === null ? null : (this.reviewed().find((r) => r.transaction.id === id) ?? null);
  });
  /** A pendente da vez: a escolhida na lista ou, sem escolha, a primeira. */
  protected readonly current = computed(() => {
    if (this.shownReviewed()) {
      return null;
    }
    const id = this.selectedId();
    return this.queue().find((i) => i.transaction.id === id) ?? this.queue()[0] ?? null;
  });
  protected readonly month = computed(() => this.period() ?? null);
  protected readonly monthLabel = computed(() => {
    const m = this.month();
    return m ? monthName(m) : '';
  });
  /** "← Agosto" na barra do topo. */
  protected readonly backLabel = computed(() => capitalize(this.monthLabel()) || 'Mês');

  protected readonly queue = signal<ReviewItem[]>([]);
  /** As revisadas do mês, pela marca de revisão (o back as diz). */
  protected readonly reviewed = signal<ReviewedItem[]>([]);
  protected readonly joins = signal<JoinSuggestion[]>([]);
  /** sugestão de regra para o item da vez (ADR-0012, item 7); null se nenhuma */
  protected readonly suggestion = signal<RuleSuggestion | null>(null);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly reviewedCount = computed(() => this.reviewed().length);
  protected readonly feedback = signal<Feedback | null>(null);
  private readonly history = signal<Done[]>([]);
  /** a última carga da fila: resposta de uma carga mais velha é descartada */
  private loadSeq = 0;

  protected readonly extraordinary = signal(false);
  /** `null` = usar o padrão do item atual (`remember`). */
  protected readonly rememberOverride = signal<RememberMode | null>(null);
  private readonly picker = viewChild(CategoryPicker);
  private readonly titleInput = viewChild<ElementRef<HTMLInputElement>>('titleInput');
  /** O que o usuário digitou no nome do item atual; `null` = não mexeu. */
  protected readonly titleDraft = signal<string | null>(null);
  /** O que o campo de nome mostra: o digitado ou o nome atual do item. */
  protected readonly shownName = computed(() => this.titleDraft() ?? this.current()?.name ?? '');

  /** A transação aberta no cartão: a pendente da vez ou a revisada. */
  private readonly open = computed(() => this.current()?.transaction ?? this.shownReviewed()?.transaction ?? null);
  /** Na saída, as despesas primeiro; na entrada, as receitas (o seletor ordena os grupos). */
  protected readonly direction = computed<'IN' | 'OUT'>(() => {
    const tx = this.open();
    return tx && amountOf(tx) > 0 ? 'IN' : 'OUT';
  });
  /** As contas da própria transação, que não são contrapartida. */
  protected readonly own = computed(() => {
    const tx = this.open();
    return tx ? facts(tx).map((e) => e.accountId) : [];
  });

  /** O nome informado pelo banco, normalizado. */
  private keyOf(item: ReviewItem): string {
    return normalize(facts(item.transaction)[0]?.counterparty?.name);
  }

  /** Dá para lembrar a categoria do item: ele tem um favorecido (o back diz em `remember`). */
  protected readonly canRemember = computed(() => {
    const item = this.current();
    return !!item && item.remember && !!this.keyOf(item);
  });
  /** Começa em "Sempre para" sempre que dá para lembrar (#262). */
  protected readonly rememberMode = computed<RememberMode>(() => (this.canRemember() ? (this.rememberOverride() ?? 'payee') : 'only'));
  protected readonly remember = computed(() => this.rememberMode() === 'payee');
  protected readonly rememberOptions = computed<SegmentOption<RememberMode>[]>(() => {
    const item = this.current();
    return [
      { id: 'only', label: 'Só esta' },
      { id: 'payee', label: `Sempre para ${item ? this.payeeOf(item) : ''}` },
    ];
  });
  /** O nome do item foi editado? */
  protected readonly titleEdited = computed(() => {
    const draft = this.titleDraft();
    return draft !== null && draft.trim() !== (this.current()?.name ?? '');
  });
  /** A conta sob o mouse ou marcada no seletor: o "Ao escolher" fala dela. */
  protected readonly target = signal<number | null>(null);
  /** O palpite e as alternativas da atual (#262): o primeiro com ↵, os outros com 1 e 2. */
  protected readonly guesses = computed(() => this.current()?.guesses ?? []);
  /** O palpite sob o mouse ou com o foco; não apaga a marcada no seletor ao sair dele. */
  protected readonly guessTarget = signal<number | null>(null);
  /** A conta de que o "Ao escolher" fala (e que o ↵ fora da busca grava): o palpite apontado, a sob o mouse ou marcada no seletor; sem nenhuma, o palpite. */
  private readonly aimed = computed(() => this.guessTarget() ?? this.target() ?? this.guesses()[0]?.accountId ?? null);
  /** As pendentes que saem junto com a atual (o back as diz: `alike`), só com "Sempre para". */
  private readonly goingAlong = computed(() => new Set(this.remember() ? (this.current()?.alike ?? []).map((a) => a.id) : []));
  /** As pendentes iguais de outros meses, por mês. */
  private readonly alikeElsewhere = computed(() =>
    elsewhere(
      (this.current()?.alike ?? []).map((a) => a.date),
      this.month(),
    ),
  );
  protected readonly effectTitle = computed(() => effectTitle(this.aimed() === null ? null : this.accounts.label(this.aimed())));
  protected readonly effects = computed(() => {
    const item = this.current();
    const month = this.month();
    return effectLines({
      target: this.aimed() === null ? null : this.accounts.label(this.aimed()),
      payee: item ? this.payeeOf(item) : '',
      canRemember: this.canRemember(),
      remember: this.remember(),
      here: (item?.alike ?? []).filter((a) => month !== null && a.date.startsWith(month)).length,
      elsewhere: this.alikeElsewhere(),
      name: this.titleEdited() ? (this.titleDraft() ?? '').trim() || null : null,
      extraordinary: this.extraordinary(),
    });
  });
  /** "Saem junto também 1 de julho, fora deste mês." */
  protected readonly elsewhereNote = computed(() => {
    const text = this.remember() ? elsewhereText(this.alikeElsewhere()) : '';
    return text ? `Saem junto também ${text}, fora deste mês.` : '';
  });
  /** A categoria escolhida para a revisada aberta; `null` = a que ela tem. */
  protected readonly editAccount = signal<number | null>(null);
  /** O Lembrar da revisada; `null` = como estava. */
  protected readonly editRememberOverride = signal<RememberMode | null>(null);
  /** A revisada aberta, pelo id: recarregar a lista não pede a prévia de novo. */
  private readonly reviewedId = computed(() => this.shownReviewed()?.transaction.id ?? null);
  /** A categoria que a revisada tem hoje; `null` se dividida. */
  private readonly reviewedAccount = computed(() => {
    const rv = this.shownReviewed();
    return rv ? counterAccountId(rv.transaction) : null;
  });
  /** A decisão da revisada era "Sempre para" (a que saiu junto também). */
  private readonly wasRemembered = computed(() => {
    const rv = this.shownReviewed();
    return !!rv && rv.remember && rv.how !== 'ONLY_THIS';
  });
  protected readonly canRememberReviewed = computed(() => !!this.shownReviewed()?.remember);
  protected readonly editRememberMode = computed<RememberMode>(() =>
    this.canRememberReviewed() ? (this.editRememberOverride() ?? (this.wasRemembered() ? 'payee' : 'only')) : 'only',
  );
  protected readonly editRememberOptions = computed<SegmentOption<RememberMode>[]>(() => {
    const rv = this.shownReviewed();
    return [
      { id: 'only', label: 'Só esta' },
      { id: 'payee', label: `Sempre para ${rv ? (rv.payeeName ?? rv.name) : ''}` },
    ];
  });
  /** A categoria para onde a revisada vai ao salvar. */
  protected readonly editTo = computed(() => this.editAccount() ?? this.reviewedAccount());
  protected readonly editChanged = computed(
    () =>
      !!this.shownReviewed() &&
      editChanged({
        before: String(this.reviewedAccount()),
        after: String(this.editTo()),
        wasRemembered: this.wasRemembered(),
        remember: this.editRememberMode() === 'payee',
      }),
  );
  /** O que salvar faz, pela prévia do back; `null` enquanto ela não volta. */
  protected readonly editPreview = signal<ReviewEditPreview | null>(null);
  protected readonly editTitle = computed(() => editTitle(this.editChanged()));
  protected readonly editEffects = computed(() => {
    const rv = this.shownReviewed();
    const p = this.editPreview();
    const to = this.editTo();
    if (!rv || !p || !this.editChanged() || to === null) {
      return [];
    }
    const label = (id: number | null | undefined) => (id === null || id === undefined ? null : this.accounts.label(id));
    return editLines({
      before: this.categoryOf(rv),
      after: this.accounts.label(to),
      payee: rv.payeeName ?? rv.name,
      canRemember: rv.remember,
      wasRemembered: this.wasRemembered(),
      remember: this.editRememberMode() === 'payee',
      preview: {
        along: p.along.map((a) => a.date),
        staying: p.staying.map((a) => a.date),
        pending: p.pending.map((a) => a.date),
        ruleBefore: label(p.ruleBefore),
        ruleAfter: label(p.ruleAfter),
      },
    });
  });
  /** "era Mercado" quando a categoria mudou; "atual" antes. */
  protected readonly editToNote = computed(() => {
    const rv = this.shownReviewed();
    return rv && this.editTo() !== this.reviewedAccount() ? `era ${this.categoryOf(rv)}` : 'atual';
  });
  protected readonly canSave = computed(() => this.editChanged() && this.editTo() !== null && !!this.editPreview() && !this.busy());

  protected readonly total = computed(() => this.reviewedCount() + this.queue().length);
  protected readonly progress = computed(() => (this.total() === 0 ? 100 : Math.round((this.reviewedCount() / this.total()) * 100)));
  protected readonly canUndo = computed(() => this.history().some((d) => d.batchId !== null));

  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly howText = howText;
  protected readonly dayMonth = formatDayMonth;
  protected readonly capitalize = capitalize;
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
    // a regra criada pelo diálogo tira itens da fila: recarrega sem zerar o progresso
    const savedAtStart = this.ruleDialog.saved();
    effect(() => {
      if (this.ruleDialog.saved() > savedAtStart) {
        // o Z desfaz o lote do diálogo, como o de qualquer decisão da fila
        const last = untracked(() => this.ruleDialog.lastSaved);
        if (last?.batchId != null) {
          untracked(() => this.history.update((h) => [...h, { batchId: last.batchId, transactionId: last.transactionId }]));
        }
        const month = untracked(() => this.month());
        if (month) {
          untracked(() => this.load(month, false));
        }
      }
    });
    // a prévia do "Ao salvar" acompanha a categoria e o Lembrar da revisada aberta
    effect((onCleanup) => {
      const id = this.reviewedId();
      const accountId = this.editTo();
      const remember = this.editRememberMode() === 'payee';
      const changed = this.editChanged();
      this.editPreview.set(null);
      if (id === null || !changed || accountId === null) {
        return;
      }
      const sub = this.api.previewReviewEdit(id, { accountId, remember }).subscribe({
        next: (p) => this.editPreview.set(p),
        error: (e) => this.feedback.set({ title: 'Não deu para ver o que muda', detail: apiMessage(e) }),
      });
      onCleanup(() => sub.unsubscribe());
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

  protected channel(item: { transaction: Transaction }): string {
    return channelLabel(channelOf(item.transaction));
  }

  /** O motivo de um palpite da atual, em uma frase. */
  protected reasonOf(guess: ReviewGuess): string {
    const item = this.current();
    return item ? guessReason(guess, this.payeeOf(item), this.accounts.label(guess.accountId)) : '';
  }

  /** O favorecido do item (o back o diz, cadastrado ou não); sem contraparte, o nome. */
  protected payeeOf(item: ReviewItem): string {
    return item.payeeName ?? item.name;
  }

  protected reported(item: ReviewItem): string {
    const f = facts(item.transaction)[0];
    return f?.counterparty?.name ?? f?.description ?? '';
  }

  /** Aceitar: abre o diálogo de regra com a da sugestão preenchida e a prévia. */
  protected openSuggestion(): void {
    const item = this.current();
    const s = this.suggestion();
    if (item && s) {
      this.ruleDialog.open(item.transaction.id, { suggestion: s, accountId: s.command.accountId ?? null, review: true });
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
    this.ledger.join(s.first.id, s.second.id).subscribe({
      next: (r) => {
        this.history.update((h) => [...h, { batchId: r.batchId, transactionId: null }]);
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

  /** Abre uma transação da lista do mês (pendente ou revisada). */
  protected select(id: number): void {
    if (this.busy() || id === this.selectedId()) {
      return;
    }
    this.resetOptions();
    this.selectedId.set(id);
  }

  /** Pular, ou sair de uma revisada: a próxima pendente depois da aberta, sem decidir. */
  protected next(): void {
    const open = this.current()?.transaction ?? this.shownReviewed()?.transaction ?? null;
    const others = this.queue().filter((i) => i.transaction.id !== open?.id);
    const id = nextPending(others, open);
    if (id !== null) {
      this.select(id);
    }
  }

  /** A categoria de uma revisada; a dividida não tem uma só. */
  protected categoryOf(item: ReviewedItem): string {
    const id = counterAccountId(item.transaction);
    return id === null ? 'Dividida' : this.accounts.label(id);
  }

  /** O item sai junto com o atual ("Sempre para"): o back diz quais. */
  protected goesAlong(item: ReviewItem): boolean {
    return this.goingAlong().has(item.transaction.id);
  }

  /** L: só esta <-> sempre para o favorecido (na revisada aberta, o Lembrar dela). */
  protected toggleRemember(): void {
    if (this.shownReviewed()) {
      if (this.canRememberReviewed()) {
        this.editRememberOverride.set(this.editRememberMode() === 'payee' ? 'only' : 'payee');
      }
    } else if (this.canRemember()) {
      this.rememberOverride.set(this.remember() ? 'only' : 'payee');
    }
  }

  /**
   * R: o diálogo de regra desta transação; abre com a proposta do cartão, quando há, e senão com o favorecido, o
   * valor e o meio dela. O foco volta ao botão.
   */
  protected defineRule(): void {
    const item = this.current();
    if (item) {
      const s = this.suggestion();
      this.ruleDialog.open(item.transaction.id, {
        suggestion: s,
        accountId: s ? (s.command.accountId ?? null) : (this.guesses()[0]?.accountId ?? null),
        origin: document.querySelector<HTMLElement>('.define-rule'),
        review: true,
      });
    }
  }

  protected focusTitle(): void {
    const field = this.titleInput()?.nativeElement;
    field?.focus();
    field?.select();
  }

  /**
   * A escolha no seletor (achada, clicada ou criada ali): grava. Escolher grava, sem confirmar; o
   * Z desfaz.
   */
  protected choose(accountId: number): void {
    const item = this.current();
    if (!item || this.busy()) {
      return;
    }
    const scope = this.remember() ? 'PAYEE' : 'ONLY_THIS';
    const title = this.titleEdited() ? (this.titleDraft() ?? '').trim() : undefined;
    const name = title === undefined ? item.name : title || this.payeeOf(item);
    const extraordinary = this.extraordinary();
    this.busy.set(true);
    this.api.classify(item.transaction.id, { scope, accountId, extraordinary, title }).subscribe({
      next: (result) => {
        // a lista e o progresso esperam a fila voltar do back (senão o progresso recuaria até lá)
        const done = new Set([item.transaction.id, ...result.leftTheQueue]);
        this.history.update((h) => [...h, { batchId: result.batchId, transactionId: item.transaction.id }]);
        this.feedback.set(this.describe(item, name, accountId, scope, extraordinary, result));
        this.resetOptions();
        this.selectedId.set(
          nextPending(
            this.queue().filter((i) => !done.has(i.transaction.id)),
            item.transaction,
          ),
        );
        this.busy.set(false);
        this.overview.refresh();
        // as iguais (`alike`) das outras mudaram: a fila volta do back, sem zerar o progresso
        const month = this.month();
        if (month) {
          this.load(month, false);
        }
      },
      error: (e) => {
        this.busy.set(false);
        this.feedback.set({ title: 'Não deu para classificar', detail: apiMessage(e) });
      },
    });
  }

  /**
   * Salvar alteração (↵): muda a revisada aberta num lote novo (ADR-0033, item 5) e segue para a próxima
   * pendente; o Z desfaz.
   */
  protected saveEdit(): void {
    const rv = this.shownReviewed();
    const accountId = this.editTo();
    if (!rv || accountId === null || !this.canSave()) {
      return;
    }
    const remember = this.editRememberMode() === 'payee';
    const notice = {
      name: rv.name,
      before: this.categoryOf(rv),
      after: this.accounts.label(accountId),
      payee: rv.payeeName ?? rv.name,
      remember,
      droppedRule: !remember && this.editPreview()?.ruleBefore != null && this.editPreview()?.ruleAfter == null,
    };
    this.busy.set(true);
    this.api.editReview(rv.transaction.id, { accountId, remember }).subscribe({
      next: (result) => {
        this.history.update((h) => [...h, { batchId: result.batchId, transactionId: rv.transaction.id }]);
        this.feedback.set({
          title: 'Alterado',
          detail: editNotice({ ...notice, along: result.along.length, left: result.leftTheQueue.length }),
        });
        this.resetOptions();
        const left = new Set(result.leftTheQueue);
        this.selectedId.set(
          nextPending(
            this.queue().filter((i) => !left.has(i.transaction.id)),
            rv.transaction,
          ) ?? rv.transaction.id,
        );
        this.overview.refresh();
        const month = this.month();
        if (month) {
          this.load(month, false);
        } else {
          this.busy.set(false);
        }
      },
      error: (e) => {
        this.busy.set(false);
        this.feedback.set({ title: 'Não deu para salvar', detail: apiMessage(e) });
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
        this.feedback.set(null);
        this.resetOptions();
        this.overview.refresh();
        // a escolhida volta a ser a da vez quando a fila voltar (antes, ela ainda está em "Revisadas")
        this.load(month, false, last.transactionId);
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
      this.ruleDialog.request() !== null
    ) {
      return;
    }
    const key = event.key.toLowerCase();

    if (key === 'escape') {
      event.preventDefault();
      if (this.shownReviewed() && this.queue().length > 0) {
        this.next();
      } else {
        this.back();
      }
    } else if (key === '/') {
      event.preventDefault();
      this.picker()?.focus();
    } else if (key === 'enter' && this.shownReviewed() && !target?.closest('button, a')) {
      event.preventDefault();
      this.saveEdit();
    } else if (key === 'enter' && this.guesses().length > 0 && !target?.closest('button, a')) {
      // segurar a tecla não decide a próxima sem olhar
      event.preventDefault();
      if (!event.repeat) {
        this.choose(this.aimed() ?? this.guesses()[0].accountId);
      }
    } else if ((key === '1' || key === '2') && this.guesses().length > Number(key) && !event.repeat) {
      event.preventDefault();
      this.choose(this.guesses()[Number(key)].accountId);
    } else if (key === 'e') {
      event.preventDefault();
      this.extraordinary.update((v) => !v);
    } else if (key === 'l') {
      event.preventDefault();
      this.toggleRemember();
    } else if (key === 't') {
      event.preventDefault();
      this.focusTitle();
    } else if (key === 'r') {
      event.preventDefault();
      this.defineRule();
    } else if (key === 's' && this.current() && this.queue().length > 1) {
      event.preventDefault();
      this.next();
    } else if (key === 'z') {
      event.preventDefault();
      this.undo();
    }
  }

  /**
   * O progresso ("2 de 7 revisados") sai das revisadas do back, então fica salvo ao sair.
   *
   * @param fresh  true ao entrar no mês (zera o desfazer e a escolha); false ao recarregar depois de decidir
   * @param select a transação a abrir quando a fila voltar
   */
  private load(month: string, fresh = true, select: number | null = null): void {
    if (fresh) {
      this.loading.set(true);
      this.history.set([]);
      this.feedback.set(null);
      this.selectedId.set(null);
      this.resetOptions();
    }
    const seq = ++this.loadSeq;
    this.api.review(month).subscribe({
      next: (m) => {
        if (seq !== this.loadSeq) {
          return;
        }
        this.queue.set(m.pending);
        this.reviewed.set(m.reviewed);
        if (select !== null) {
          this.selectedId.set(select);
        }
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
    this.target.set(null);
    this.guessTarget.set(null);
    this.extraordinary.set(false);
    this.rememberOverride.set(null);
    this.titleDraft.set(null);
    this.editAccount.set(null);
    this.editRememberOverride.set(null);
  }

  /**
   * O aviso depois de responder: esta com o nome e a categoria e, com "Sempre para", o que muda daqui
   * para frente (ADR-0027, item 1; ADR-0033, item 2).
   *
   * @param name o nome com que o item ficou
   */
  private describe(
    item: ReviewItem,
    name: string,
    accountId: number,
    scope: 'ONLY_THIS' | 'PAYEE',
    extraordinary: boolean,
    result: ReviewResult,
  ): Feedback {
    return reviewNotice({
      scope,
      payee: this.payeeOf(item),
      name,
      account: this.accounts.label(accountId),
      extraordinary,
      others: result.leftTheQueue.length,
    });
  }
}
