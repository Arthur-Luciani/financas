import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { Router } from '@angular/router';

import { AccountStore } from '../ledger/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { InsightsApi } from '../api/insights-api';
import { LedgerApi } from '../api/ledger-api';
import { JoinSuggestion, Month, ReviewEditPreview, ReviewGuess, ReviewItem, ReviewedItem, RuleSuggestion, Transaction } from '../api/types';
import { hasOwnName, ownNameOf } from '../ledger/names';
import { amountOf, channelLabel, channelOf, counterAccountId, facts } from '../ledger/transactions';
import { OverviewStore } from '../shared/overview-store';
import { capitalize, formatDayMonth, monthName } from '../shared/format';
import { PrivacyToggle } from '../shared/privacy';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { CategoryPicker } from '../shared/ui/category-picker';
import { MAX_TITLE_LENGTH, normalize } from '../shared/rule-text';
import { Notice, outcomeNotice } from '../shared/learned';
import { cardKey } from '../shared/keys';
import { PAGE_SIZE, clampPage, pageCount, pageSlice } from '../shared/pagination';
import { Pagination } from '../shared/ui/pagination';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { Dialog } from '../shared/ui/dialog';
import { Viewport } from '../shared/viewport';
import { categoryColors, colorOf } from '../shared/category-colors';
import { editChanged, editLines, editTitle } from './edit';
import { guessReason } from '../shared/guess';
import { joinQuestion, suggestionsIn } from './join';
import { howText, nextPending } from './month-list';

interface Feedback {
  title: string;
  detail: string;
}

/**
 * De onde a folha "Outra categoria" foi aberta no celular: a pendente (escolher grava) ou a revisada (troca a
 * categoria), e a transação aberta naquela hora.
 */
interface Picking {
  kind: 'pending' | 'reviewed';
  transactionId: number;
}

/** Uma decisão feita nesta revisão, para o "Desfazer" (Z). */
interface Done {
  changeSetId: number | null;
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
 * Clicar numa revisada abre o mesmo cartão para mudar a decisão (ADR-0033, item 5): a categoria atual e a
 * busca, sem Lembrar (muda só ela); "Ao salvar" diz o que muda (a prévia do back) e "Salvar alteração" (↵)
 * grava numa alteração nova.
 *
 * Escolher a categoria grava só esta (ADR-0033, item 2, mudado pela #376); a regra nasce no diálogo de regra
 * (ADR-0038), onde a pessoa confere a prévia e confirma: o cartão de sugestão (uma por vez) e, sem sugestão, o
 * link "Criar regra…" abrem o diálogo. O nome digitado é desta transação.
 *
 * Atalhos: ↵ = o palpite, 1 e 2 = as alternativas, / = buscar, E = fora da rotina,
 * L = lembrar (só na revisada aberta: só esta / sempre para), T = o nome (o foco no título), R = criar regra (o diálogo), S = pular, Z = desfazer, Esc = voltar para o mês.
 *
 * No celular (`Viewport.phone`, #627), a mesma fila no toque: o cartão da vez com o progresso em cima, o palpite em
 * botão grande, as duas alternativas e "Outra categoria…", que abre a busca numa folha de tela cheia (o `app-dialog`,
 * que o voltar do Android fecha). Sem as teclas à vista; a lista do mês fica recolhida embaixo do cartão.
 */
@Component({
  selector: 'app-review-page',
  imports: [CategoryPicker, Dialog, NgTemplateOutlet, EmptyState, Money, Tag, PrivacyToggle, Skeleton, Pagination],
  templateUrl: './review-page.html',
  styleUrl: './review-page.css',
  host: { '(document:keydown)': 'onKey($event)', '[class.phone]': 'phone()' },
})
export class ReviewPage {
  private readonly api = inject(ClassificationApi);
  private readonly ledger = inject(LedgerApi);
  private readonly historyApi = inject(HistoryApi);
  private readonly insights = inject(InsightsApi);
  private readonly router = inject(Router);
  private readonly overview = inject(OverviewStore);
  private readonly ruleDialog = inject(RuleDialogStore);
  protected readonly accounts = inject(AccountStore);
  /** No celular, o cartão no toque (#627). */
  protected readonly phone = inject(Viewport).phone;
  /** A folha "Outra categoria" aberta no celular, e para quem; `null` = fechada. Só vale no celular. */
  private readonly pickingFor = signal<Picking | null>(null);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly picking = computed(() => (this.phone() ? this.pickingFor() : null));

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
  /** O resumo do mês, só no celular: dele sai a cor de cada categoria, a mesma do Mês (#646). */
  private readonly monthSummary = signal<Month | null>(null);
  private readonly colors = computed(() => categoryColors(this.monthSummary()));
  protected readonly monthLabel = computed(() => {
    const m = this.month();
    return m ? monthName(m) : '';
  });
  /** "← Agosto" na barra do topo. */
  protected readonly backLabel = computed(() => capitalize(this.monthLabel()) || 'Mês');

  protected readonly queue = signal<ReviewItem[]>([]);
  /** A página de "A revisar" escolhida na paginação; `null` = a da pendente aberta (abrir outra volta a seguir). */
  protected readonly listPage = signal<number | null>(null);
  /** A página de "A revisar": a escolhida ou a que tem a pendente aberta (decidir a última da página leva à próxima). */
  protected readonly queuePage = computed(() => {
    const pages = pageCount(this.queue().length);
    const chosen = this.listPage();
    if (chosen !== null) {
      return clampPage(chosen, pages);
    }
    const id = this.current()?.transaction.id;
    const index = this.queue().findIndex((i) => i.transaction.id === id);
    return index < 0 ? 1 : Math.floor(index / PAGE_SIZE) + 1;
  });
  /** As pendentes da página aberta, na ordem da fila. */
  protected readonly queueRows = computed(() => pageSlice(this.queue(), this.queuePage()));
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
  private readonly picker = viewChild(CategoryPicker);
  private readonly titleInput = viewChild<ElementRef<HTMLInputElement>>('titleInput');
  /** O que o usuário digitou no nome do item atual; `null` = não mexeu. */
  protected readonly titleDraft = signal<string | null>(null);
  /**
   * O que o campo de nome mostra: o digitado ou o nome próprio do item (ADR-0046). Sem nome próprio o campo fica vazio,
   * e o favorecido aparece na linha dele; sem favorecido (sem contraparte) o nome é a única identificação e fica.
   */
  protected readonly shownName = computed(() => this.titleDraft() ?? ownNameOf(this.current()));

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

  /** O nome do item foi editado? */
  protected readonly titleEdited = computed(() => {
    const draft = this.titleDraft();
    return draft !== null && draft.trim() !== ownNameOf(this.current());
  });
  /** A conta sob o mouse ou marcada no seletor: o ↵ fora da busca grava a apontada. */
  protected readonly target = signal<number | null>(null);
  /** O palpite e as alternativas da atual (#262): o primeiro com ↵, os outros com 1 e 2. */
  protected readonly guesses = computed(() => this.current()?.guesses ?? []);
  /** O palpite sob o mouse ou com o foco; não apaga a marcada no seletor ao sair dele. */
  protected readonly guessTarget = signal<number | null>(null);
  /** A conta que o ↵ fora da busca grava: o palpite apontado, a sob o mouse ou marcada no seletor; sem nenhuma, o palpite. */
  private readonly aimed = computed(() => this.guessTarget() ?? this.target() ?? this.guesses()[0]?.accountId ?? null);
  /** A categoria escolhida para a revisada aberta; `null` = a que ela tem. */
  protected readonly editAccount = signal<number | null>(null);
  /** A revisada aberta, pelo id: recarregar a lista não pede a prévia de novo. */
  private readonly reviewedId = computed(() => this.shownReviewed()?.transaction.id ?? null);
  /** A categoria que a revisada tem hoje; `null` se dividida. */
  private readonly reviewedAccount = computed(() => {
    const rv = this.shownReviewed();
    return rv ? counterAccountId(rv.transaction) : null;
  });
  /** A categoria para onde a revisada vai ao salvar. */
  protected readonly editTo = computed(() => this.editAccount() ?? this.reviewedAccount());
  protected readonly editChanged = computed(
    () =>
      !!this.shownReviewed() &&
      editChanged({
        before: String(this.reviewedAccount()),
        after: String(this.editTo()),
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
      hasPayee: rv.payeeName !== null,
      preview: {
        staying: p.staying.map((a) => a.date),
        ruleBefore: label(p.ruleBefore),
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
  protected readonly canUndo = computed(() => this.history().some((d) => d.changeSetId !== null));

  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly howText = howText;
  protected readonly dayMonth = formatDayMonth;
  protected readonly capitalize = capitalize;
  protected readonly amountOf = amountOf;
  protected readonly joinQuestion = joinQuestion;

  constructor() {
    // a janela que passa de 760 px fecha a folha: no computador, a busca é a do cartão
    effect(() => {
      if (!this.phone()) {
        untracked(() => this.pickingFor.set(null));
      }
    });
    // abrir outra pendente (escolher, pular, decidir) volta a lista para a página dela
    const openId = computed(() => this.current()?.transaction.id ?? null);
    effect(() => {
      openId();
      untracked(() => this.listPage.set(null));
    });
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
        // o Z desfaz a alteração do diálogo, como o de qualquer decisão da fila
        const last = untracked(() => this.ruleDialog.lastSaved);
        if (last?.changeSetId != null) {
          untracked(() => this.history.update((h) => [...h, { changeSetId: last.changeSetId, transactionId: last.transactionId }]));
        }
        const month = untracked(() => this.month());
        if (month) {
          untracked(() => this.load(month, false));
        }
      }
    });
    // a prévia do "Ao salvar" acompanha a categoria da revisada aberta
    effect((onCleanup) => {
      const id = this.reviewedId();
      const accountId = this.editTo();
      const changed = this.editChanged();
      this.editPreview.set(null);
      if (id === null || !changed || accountId === null) {
        return;
      }
      const sub = this.api.previewReviewEdit(id, { accountId }).subscribe({
        next: (p) => this.editPreview.set(p),
        error: (e) => this.feedback.set({ title: 'Não deu para ver o que muda', detail: apiMessage(e) }),
      });
      onCleanup(() => sub.unsubscribe());
    });
    if (!this.overview.loaded()) {
      this.overview.refresh();
    }
    // no celular, o quadrado dos palpites tem a cor da categoria no Mês (#646): o resumo do mês, uma vez por mês
    effect((onCleanup) => {
      const month = this.month();
      // o mês que mudou não fica com as cores do anterior, nem se o resumo novo falhar
      this.monthSummary.set(null);
      if (!this.phone() || !month) {
        return;
      }
      const sub = this.insights.month(month).subscribe({
        next: (m) => this.monthSummary.set(m),
        // sem o resumo, os quadrados ficam com a última cor
        error: () => undefined,
      });
      onCleanup(() => sub.unsubscribe());
    });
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

  /** A cor de uma categoria no Mês deste mês (o quadrado do palpite no celular, #646). */
  protected colorOfCategory(accountId: number): string {
    return colorOf(this.colors(), accountId, this.accounts.get(accountId)?.parentId);
  }

  /** O motivo de um palpite da atual, em uma frase. */
  protected reasonOf(guess: ReviewGuess): string {
    const item = this.current();
    return item ? guessReason(guess, this.accounts.label(guess.accountId)) : '';
  }

  /** O favorecido do item (o back o diz, cadastrado ou não); sem contraparte, o nome. */
  protected payeeOf(item: ReviewItem): string {
    return item.payeeName ?? item.name;
  }

  /** A transação tem nome próprio (dado à mão, do email ou de regra), não só o do favorecido? */
  protected hasOwnName(item: { nameSource: string }): boolean {
    return hasOwnName(item);
  }

  /** O nome mostrado de uma transação da pergunta de juntar: o da resolução, nunca o texto do banco. */
  protected nameOfJoin(j: JoinSuggestion, t: JoinSuggestion['first']): string {
    return t.id === j.first.id ? j.firstName : j.secondName;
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
        this.history.update((h) => [...h, { changeSetId: r.changeSetId, transactionId: null }]);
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
    // no celular, a lista fica embaixo do cartão: a tela volta ao topo, com o progresso e o cartão novo (a barra do topo
    // é fixa e cobriria o começo do cartão)
    if (this.phone()) {
      this.host.nativeElement.ownerDocument.scrollingElement?.scrollTo?.({ top: 0 });
    }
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

  /**
   * R, o botão da sugestão e o link: o diálogo de regra (ADR-0038). Com sugestão, abre com ela; sem, a partir da
   * transação, com a categoria do primeiro palpite. O foco volta ao controle que abriu.
   */
  protected createRule(): void {
    const item = this.current();
    if (item) {
      const s = this.suggestion();
      this.ruleDialog.open(item.transaction.id, {
        suggestion: s,
        accountId: s ? (s.command.accountId ?? null) : (this.guesses()[0]?.accountId ?? null),
        origin: document.querySelector<HTMLElement>('.create-rule'),
        review: true,
      });
    }
  }

  /** A escolha na folha "Outra categoria" do celular: na pendente grava, na revisada troca a categoria (Salvar grava). */
  protected pickOther(accountId: number): void {
    const from = this.picking();
    this.pickingFor.set(null);
    // a fila pode ter voltado do back com a folha aberta: só vale para a transação de quando ela abriu
    if (from?.kind === 'reviewed' && from.transactionId === this.shownReviewed()?.transaction.id) {
      this.editAccount.set(accountId);
    } else if (from?.kind === 'pending' && from.transactionId === this.current()?.transaction.id) {
      this.choose(accountId);
    }
  }

  /** Abre a folha "Outra categoria" para a transação aberta. */
  protected pickFor(kind: Picking['kind'], transactionId: number): void {
    this.pickingFor.set({ kind, transactionId });
  }

  /** Fecha a folha "Outra categoria" sem escolher. */
  protected closePicking(): void {
    this.pickingFor.set(null);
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
    const title = this.titleEdited() ? (this.titleDraft() ?? '').trim() : undefined;
    const extraordinary = this.extraordinary();
    this.busy.set(true);
    this.api.classify(item.transaction.id, { scope: 'ONLY_THIS', accountId, extraordinary, title }).subscribe({
      next: (result) => {
        // a lista e o progresso esperam a fila voltar do back (senão o progresso recuaria até lá)
        const done = new Set([item.transaction.id, ...result.leftTheQueue]);
        this.history.update((h) => [...h, { changeSetId: result.changeSetId, transactionId: item.transaction.id }]);
        this.feedback.set(this.describe(outcomeNotice(result.outcome, result.resolution.name, (id) => this.accounts.label(id))));
        this.resetOptions();
        this.selectedId.set(
          nextPending(
            this.queue().filter((i) => !done.has(i.transaction.id)),
            item.transaction,
          ),
        );
        this.busy.set(false);
        this.overview.refresh();
        // a fila volta do back, sem zerar o progresso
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
   * Salvar alteração (↵): muda a revisada aberta numa alteração nova (ADR-0033, item 5) e segue para a próxima
   * pendente; o Z desfaz.
   */
  protected saveEdit(): void {
    const rv = this.shownReviewed();
    const accountId = this.editTo();
    if (!rv || accountId === null || !this.canSave()) {
      return;
    }
    this.busy.set(true);
    this.api.editReview(rv.transaction.id, { accountId }).subscribe({
      next: (result) => {
        this.history.update((h) => [...h, { changeSetId: result.changeSetId, transactionId: rv.transaction.id }]);
        this.feedback.set(this.describe(outcomeNotice(result.outcome, result.resolution.name, (id) => this.accounts.label(id))));
        this.resetOptions();
        this.selectedId.set(nextPending(this.queue(), rv.transaction) ?? rv.transaction.id);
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
    if (!last || !month || this.busy() || last.changeSetId === null) {
      return;
    }
    this.busy.set(true);
    this.historyApi.undo(last.changeSetId).subscribe({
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
    const key = cardKey(event);
    // com a folha da categoria aberta, as teclas são dela (o Esc a fecha, não volta para o mês)
    if (key === null || this.ruleDialog.request() !== null || this.picking() !== null) {
      return;
    }

    if (key === 'dismiss') {
      event.preventDefault();
      if (this.shownReviewed() && this.queue().length > 0) {
        this.next();
      } else {
        this.back();
      }
    } else if (key === '/') {
      event.preventDefault();
      this.picker()?.focus();
    } else if (key === 'accept' && this.shownReviewed() && !target?.closest('button, a')) {
      event.preventDefault();
      this.saveEdit();
    } else if (key === 'accept' && this.guesses().length > 0 && !target?.closest('button, a')) {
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
    } else if (key === 't') {
      event.preventDefault();
      this.focusTitle();
    } else if (key === 'r') {
      event.preventDefault();
      this.createRule();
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
    this.pickingFor.set(null);
    this.target.set(null);
    this.guessTarget.set(null);
    this.extraordinary.set(false);
    this.titleDraft.set(null);
    this.editAccount.set(null);
  }

  /**
   * O aviso depois de responder ou de mudar uma revisada: o mesmo do painel da transação, escrito com o que o back
   * gravou (`outcomeNotice`, #476; ADR-0033, item 2).
   */
  private describe(notice: Notice): Feedback {
    return { title: notice.text, detail: notice.detail };
  }
}
