import { Component, DestroyRef, ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { toObservable } from '@angular/core/rxjs-interop';
import { BehaviorSubject, Observable, combineLatest, distinctUntilChanged, map, of, switchMap } from 'rxjs';

import { AccountStore } from '../ledger/account-store';
import { ClassificationApi, PayeeChange } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import {
  MergeSuggestion,
  PayeeEntry,
  PayeeIdentifier,
  PayeeIdentifierCount,
  PayeePage,
  RuleEntry,
  StandardizeProposal,
} from '../api/types';
import { UndoService } from '../shared/undo';
import { OverviewStore } from '../shared/overview-store';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { RuleSaved } from '../shared/rule-form';
import { formatCnpj, formatMoneyRaw } from '../shared/format';
import { RuleForm, emptyForm, stampText } from '../shared/rule-form';
import { RuleList } from '../shared/ui/rule-list';
import { afterEachStep, neighbor, panelKey, positionOf, revealActive } from '../shared/list-panel';
import { PanelOwner, SidePanels } from '../shared/side-panels';
import { UnsavedChoice } from '../shared/ui/unsaved-choice';
import { clampPage, pageCount, resetPageOnChange, urlPage, PAGE_SIZE } from '../shared/pagination';
import { ChipOption, Chips } from '../shared/ui/chips';
import { Column, ColumnHead } from '../shared/ui/column-head';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { Popover } from '../shared/ui/popover';
import { debouncedSearch } from '../shared/search-debounce';
import { PageHeader } from '../shared/ui/page-header';
import { Pagination } from '../shared/ui/pagination';
import { SearchField } from '../shared/ui/search-field';
import { PanelPosition } from '../shared/ui/panel-position';
import { SidePanel } from '../shared/ui/side-panel';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { MAX_TITLE_LENGTH } from '../shared/rule-text';
import { LearnedFilter, PayeeTag, destinationIds, ownCnpj, payeeTags, periodText } from './learned';
import { Viewport } from '../shared/viewport';

const SERVER_FILTER = { all: 'ALL', withRule: 'WITH_RULE', noRule: 'NO_RULE', merge: 'MERGE' } as const;

interface Draft {
  nickname: string;
}

/** O que a linha de um favorecido mostra, calculado uma vez por mudança nos dados. */
interface PayeeRow {
  rules: RuleEntry[];
  tags: PayeeTag[];
  /** para onde as regras dele levam, como a linha mostra */
  label: string;
}

/** A linha aberta: um favorecido (pelo id ou, sem cadastro, pelo nome) ou as regras gerais. */
type OpenKey = string | null;

const GENERAL = 'general';

const IDENTIFIER_LABELS: Record<PayeeIdentifier['kind'], string> = {
  DOCUMENT: 'Documento',
  ACCOUNT: 'Conta',
  NAME: 'Nome',
};

/**
 * O que o Cofre aprendeu (ADR-0027, item 4): Favorecidos e Regras numa tela, por favorecido. Cada linha
 * abre no painel lateral (ADR-0027, item 2) o que o Cofre sabe dele: o nome, como aparece no banco (com
 * juntar e separar) e as regras que dependem dele, na ordem em que valem, com o editor e a prévia. As
 * regras sem favorecido ficam em "Regras gerais", no topo. A ordem global continua a do motor
 * (ADR-0012): reordenar dentro de um favorecido troca a regra com a vizinha dele, e a ordem entre
 * favorecidos diferentes fica em Todas as regras (`/aprendido/regras`). O caminho normal de ensinar
 * continua sendo a transação; aqui é para conferir e consertar.
 */
@Component({
  selector: 'app-learned-page',
  imports: [
    UnsavedChoice,
    RouterLink,
    ColumnHead,
    PageHeader,
    Pagination,
    SearchField,
    SidePanel,
    PanelPosition,
    Chips,
    EmptyState,
    Tag,
    Money,
    Skeleton,
    RuleList,
    Popover,
  ],
  host: { '(document:keydown)': 'onKey($event)' },
  templateUrl: './learned-page.html',
  styleUrl: './learned-page.css',
})
export class LearnedPage {
  private readonly api = inject(ClassificationApi);
  /** no celular, o que a lista estreita esconde volta na linha de baixo (.phone-line) */
  protected readonly phone = inject(Viewport).phone;
  private readonly undoService = inject(UndoService);
  private readonly overview = inject(OverviewStore);
  private readonly route = inject(ActivatedRoute);
  protected readonly accounts = inject(AccountStore);
  /** o painel lateral comum (#476): um por vez, a transição, o foco de volta e o fechar ao mudar de tela */
  protected readonly panels = inject(SidePanels);
  /** o dono do painel: com o apelido alterado, trocar de favorecido ou abrir outro painel pergunta antes (#488) */
  private readonly owner: PanelOwner = { hide: () => this.reset(), unsaved: () => this.unsaved() };
  private readonly ruleDialog = inject(RuleDialogStore);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly panel = viewChild(SidePanel, { read: ElementRef<HTMLElement> });

  protected readonly columns: Column[] = [
    { label: 'Favorecido' },
    { label: 'Vai para', hide: 'narrow' },
    { label: 'Transações', end: true, hide: 'medium' },
    { label: 'Total', end: true },
  ];
  /** a página que o servidor devolveu (a busca, o filtro e a página são dele, #558 etapa 7) */
  protected readonly data = signal<PayeePage | null>(null);
  protected readonly entries = computed<PayeeEntry[]>(() => this.data()?.items ?? []);
  private readonly reloads = new BehaviorSubject(0);
  protected readonly loading = signal(true);
  /** os apelidos que o "Padronizar nomes" gravaria (a prévia) */
  protected readonly proposals = signal<StandardizeProposal[]>([]);
  /** A faixa do Padronizar. */
  protected readonly standardizeText = computed(() => {
    const n = this.proposals().length;
    return `${n} ${n === 1 ? 'favorecido está' : 'favorecidos estão'} com o nome em maiúsculas, como o banco manda. Posso dar a cada um o nome escrito direito (um apelido); quem já tem apelido não muda.`;
  });
  protected readonly previewOpen = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** a falha do "Padronizar", mostrada no próprio aviso (o `error` é do favorecido aberto) */
  protected readonly standardizeError = signal<string | null>(null);
  protected readonly query = signal('');
  protected readonly filter = signal<LearnedFilter>('all');
  protected readonly openKey = signal<OpenKey>(null);
  protected readonly draft = signal<Draft | null>(null);
  /** o favorecido pedido na URL (`?favorecido=`), aberto quando a lista chega */
  private readonly wanted = signal<number | null>(null);

  protected readonly generalKey = GENERAL;
  protected readonly maxNickname = MAX_TITLE_LENGTH;
  protected readonly identifierLabel = (i: PayeeIdentifierCount) => IDENTIFIER_LABELS[i.kind];
  /** o documento de 14 dígitos com máscara; CPF e o que a fonte mascarou, como vêm */
  protected readonly identifierText = (i: PayeeIdentifierCount) => (i.kind === 'DOCUMENT' ? formatCnpj(i.value) : i.value);
  protected readonly cnpj = formatCnpj;
  protected readonly period = periodText;
  protected readonly ownCnpjOf = ownCnpj;
  protected readonly cnpjOrDash = (value: string | null | undefined) => (value ? formatCnpj(value) : '—');
  /** o identificador com o menu ⋯ aberto, e o que espera a confirmação do "Não é este favorecido" */
  protected readonly menuFor = signal<string | null>(null);
  protected readonly separating = signal<string | null>(null);
  protected readonly idKey = (i: PayeeIdentifierCount): string => i.kind + ':' + i.value;
  /** de onde vem o nome mostrado: sem linha quando é o apelido */
  protected readonly nameOrigin = (e: PayeeEntry): string =>
    e.nameSource === 'COMPANY'
      ? 'Hoje: o nome fantasia do CNPJ. Escreva para dar outro.'
      : e.nameSource === 'REPORTED'
        ? 'Hoje: o nome que o banco manda.'
        : '';
  /** desde quando o cadastro vale: "Cadastro desde 01/10/26 · mudou em 05/10/26." (ADR-0033, item 3) */
  protected readonly stamp = (e: PayeeEntry): string => {
    const text = stampText(e);
    return text && `Cadastro ${text}.`;
  };
  private readonly today = new Date();

  protected readonly filters = computed<ChipOption<LearnedFilter>[]>(() => [
    { id: 'all', label: 'Todos' },
    { id: 'withRule', label: 'Com regra' },
    { id: 'noRule', label: 'Sem regra' },
    { id: 'merge', label: 'Juntar?', count: this.data()?.mergeCount },
  ]);

  /** O favorecido aberto no painel (null com nada aberto ou com as regras gerais). */
  protected readonly openEntry = computed(() => {
    const key = this.openKey();
    return key === null || key === GENERAL ? null : (this.entries().find((e) => this.keyOf(e) === key) ?? null);
  });

  /** as regras sem favorecido: as primeiras que o servidor mandou, e quantas há */
  protected readonly general = computed(() => this.data()?.general ?? { items: [], total: 0 });

  private readonly views = computed(() => {
    return new Map<string, PayeeRow>(
      this.entries().map((e) => {
        const rules = e.rules;
        return [this.keyOf(e), { rules, tags: payeeTags(e, rules, this.today), label: this.destinationLabel(rules) }];
      }),
    );
  });

  private readonly url = urlPage();
  /** quantos favorecidos há com o filtro e a busca */
  protected readonly total = computed(() => this.data()?.total ?? 0);
  /** A página aberta (`?pagina=`), limitada ao que existe. */
  protected readonly page = computed(() => clampPage(this.url.page(), pageCount(this.total())));

  /** As regras gerais aparecem quando o servidor as manda (com Todos e Com regra, e na busca quando alguma bate). */
  protected readonly showGeneral = computed(() => this.general().items.length > 0);

  /** As regras gerais ficam no topo, só na primeira página. */
  protected readonly generalShown = computed(() => this.showGeneral() && this.page() === 1);

  /** A lista que o ↑ e o ↓ percorrem: a página aberta, com as regras gerais como a primeira linha. */
  private readonly keys = computed(() => [...(this.generalShown() ? [GENERAL] : []), ...this.entries().map((e) => this.keyOf(e))]);
  /** "2 de 5": a posição do aberto nessa lista */
  protected readonly position = computed(() => positionOf(this.keys(), this.openKey()));
  /** conta as trocas com ↑/↓, para a lista rolar até a linha aberta */
  private readonly stepped = signal(0);
  /** o sentido da última troca (1 = para baixo) */
  private stepDirection: 1 | -1 = 1;

  constructor() {
    this.listen();
    // o painel sai junto com a página
    inject(DestroyRef).onDestroy(() => this.panels.forget(this.owner));
    resetPageOnChange(this.url, () => this.filter() + '|' + this.query());
    // trocar o filtro ou a busca tira da página o favorecido aberto: o painel fecha com ela
    effect(() => {
      this.filter();
      this.query();
      untracked(() => {
        if (this.openKey() !== null) this.close();
      });
    });
    // só quando o favorecido da URL muda: trocar de página mantém o parâmetro e não pode reabrir quem veio pelo link
    this.route.queryParamMap
      .pipe(
        map((params) => params.get('favorecido')),
        distinctUntilChanged(),
      )
      .subscribe((id) => this.wanted.set(id === null ? null : Number(id)));
    // o favorecido da URL abre quando a página que o tem chega, uma vez (o servidor acha a página dele: `focus`)
    effect(() => {
      const id = this.wanted();
      const e = this.entries().find((x) => x.id !== null && x.id === id);
      if (!e) return;
      untracked(() => {
        this.wanted.set(null);
        // cai na página onde o favorecido está
        const onPage = Math.floor((this.data()?.offset ?? 0) / PAGE_SIZE) + 1;
        if (onPage !== this.page()) this.url.go(onPage);
        // a abertura vinda da URL não é de quem clicou: sem a transição, para a rolagem seguinte já achar o layout final
        if (this.openKey() !== this.keyOf(e)) this.toggle(e, false);
        setTimeout(() => document.getElementById(this.anchorOf(e))?.scrollIntoView?.({ block: 'start' }));
      });
    });
    // ↑/↓: a lista segue o aberto
    afterEachStep(this.stepped, () => revealActive(this.host.nativeElement, '.list-row', this.stepDirection, 'app-pagination'));
  }

  /** Pede ao servidor a página, a cada mudança de busca, filtro ou página, e quando a tela recarrega. */
  private listen(): void {
    // a busca espera a pessoa parar de digitar; o resto pede na hora
    combineLatest([toObservable(this.filter), debouncedSearch(this.query), toObservable(this.url.page), this.reloads])
      .pipe(
        switchMap(([filter, q, page]) => {
          const focus = this.wanted();
          return this.api.payeesPage({
            q: q.trim(),
            filter: SERVER_FILTER[filter],
            limit: PAGE_SIZE,
            offset: (page - 1) * PAGE_SIZE,
            focus,
          });
        }),
      )
      .subscribe((page) => {
        // o nome aberto que acabou de ser cadastrado continua aberto (com o erro, se o passo seguinte falhou)
        const open = this.openKey();
        if (open?.startsWith('name:') && !page.items.some((e) => this.keyOf(e) === open)) {
          const registered = page.items.find((e) => e.id !== null && 'name:' + e.name === open);
          if (registered) this.openKey.set(this.keyOf(registered));
        }
        this.data.set(page);
        this.loading.set(false);
        // o favorecido pedido pela URL que o filtro ou a busca deixam de fora não fica pedido para sempre
        if (this.wanted() !== null && !page.items.some((e) => e.id === this.wanted())) this.wanted.set(null);
        const last = pageCount(page.total);
        if (this.url.page() > last && this.wanted() === null) this.url.go(last);
      });
    this.api.standardizePreview().subscribe((list) => this.proposals.set(list));
  }

  protected goTo(page: number): void {
    // o favorecido aberto é da página que sai: o painel fecha com ela
    if (this.openKey() !== null) this.close();
    this.url.go(page);
    window.scrollTo?.({ top: 0 });
  }

  protected keyOf(e: PayeeEntry): string {
    return e.id === null ? 'name:' + e.name : 'id:' + e.id;
  }

  protected anchorOf(e: PayeeEntry): string {
    return e.id === null ? '' : 'favorecido-' + e.id;
  }

  protected view(e: PayeeEntry): PayeeRow {
    return this.views().get(this.keyOf(e))!;
  }

  /** Os nomes das contas para onde as regras dele levam, para a busca. */
  private destinations(rules: RuleEntry[]): string {
    return destinationIds(rules)
      .map((id) => this.accounts.label(id))
      .join(' ');
  }

  private destinationLabel(rules: RuleEntry[]): string {
    if (rules.length === 0) return 'Sem regra';
    const ids = destinationIds(rules);
    return ids.length === 0 ? '' : ids.length === 1 ? this.accounts.label(ids[0]) : 'Várias contas';
  }

  /**
   * Abre o favorecido no painel (ou fecha, se já é o aberto). Com o apelido do aberto alterado, a troca espera a
   * pessoa salvar ou descartar (`SidePanels`); `then` roda só quando a troca acontece.
   */
  protected toggle(e: PayeeEntry, animate = true, then?: () => void): void {
    this.panels.settle();
    const key = this.keyOf(e);
    if (this.openKey() === key) {
      this.close();
      return;
    }
    const show = (): void => {
      this.openKey.set(key);
      this.error.set(null);
      this.menuFor.set(null);
      this.separating.set(null);
      this.draft.set({ nickname: e.nickname ?? '' });
      then?.();
    };
    this.panels.open(this.owner, show, { animate });
  }

  protected toggleGeneral(then?: () => void): void {
    this.panels.settle();
    if (this.openKey() === GENERAL) {
      this.close();
      return;
    }
    this.panels.open(this.owner, () => {
      this.reset();
      this.openKey.set(GENERAL);
      then?.();
    });
  }

  /** O favorecido aberto tem o apelido alterado e não salvo? */
  private unsaved(): boolean {
    const e = this.openEntry();
    const d = this.draft();
    return e !== null && d !== null && this.changed(e, d);
  }

  /** Fecha o painel; o foco volta à linha de onde ele foi aberto (`SidePanels`). */
  protected close(): void {
    this.panels.close(this.owner);
  }

  /** Esc fecha o painel; ↑ e ↓ trocam de favorecido, pela regra das listas com painel (`shared/list-panel.ts`). */
  protected onKey(e: KeyboardEvent): void {
    if (this.openKey() === null) return;
    const key = panelKey(e, this.panel()?.nativeElement);
    if (key === 'close') {
      this.close();
    } else if (key && this.position()) {
      e.preventDefault();
      this.step(key === 'previous' ? -1 : 1);
    }
  }

  /** Abre o de cima (-1) ou o de baixo (1) na página aberta; nas pontas, nada. */
  protected step(delta: -1 | 1): void {
    const key = neighbor(this.keys(), this.openKey(), delta);
    if (key === undefined) return;
    const entry = key === GENERAL ? null : this.entries().find((e) => this.keyOf(e) === key);
    if (entry === undefined) return;
    // a lista segue o aberto só quando a troca acontece (com o apelido alterado, ela espera a pergunta)
    const follow = (): void => {
      this.stepDirection = delta;
      this.stepped.update((n) => n + 1);
    };
    if (entry === null) this.toggleGeneral(follow);
    else this.toggle(entry, true, follow);
  }

  private reset(): void {
    this.openKey.set(null);
    this.draft.set(null);
    this.error.set(null);
    this.menuFor.set(null);
    this.separating.set(null);
  }

  protected patch(change: Partial<Draft>): void {
    const d = this.draft();
    if (d) this.draft.set({ ...d, ...change });
  }

  protected changed(e: PayeeEntry, d: Draft): boolean {
    return d.nickname.trim() !== (e.nickname ?? '');
  }

  /**
   * Uma regra nova, já com o favorecido na condição (ou, nas gerais, sem). O nome sem cadastro entra como "nome
   * informado é" ele, porque a regra não cria o favorecido.
   */
  protected newRule(e: PayeeEntry | null): void {
    this.openRuleDialog(this.seedFor(e));
  }

  private seedFor(e: PayeeEntry | null): RuleForm {
    const form = emptyForm();
    if (e?.id != null) {
      form.payeeOp = 'payee';
      form.payeeId = e.id;
    } else if (e) {
      form.payeeOp = 'IS';
      form.payeeText = e.name;
    }
    return form;
  }

  /** Abre o diálogo de regra sem transação (ADR-0046, item 6); ao gravar ou desfazer, a lista recarrega. */
  private openRuleDialog(form: RuleForm): void {
    this.ruleDialog.openRule({ form, reload: () => this.load() });
  }

  /** Clicou numa regra da lista: edita no diálogo. */
  protected editRule(entry: RuleEntry): void {
    this.ruleDialog.openRule({ entry, reload: () => this.load() });
  }

  /** "Criar regra" do pede regra: a regra nova já com a proposta (sentido, faixa de valor, categoria e nome). */
  protected newRuleFromHint(e: PayeeEntry, hint: NonNullable<PayeeEntry['ruleHint']>): void {
    const form = this.seedFor(e);
    const { amountMin: min, amountMax: max } = hint;
    this.openRuleDialog({
      ...form,
      direction: hint.direction ?? '',
      ...(min != null && max != null
        ? { amountOp: min === max ? 'eq' : 'between', amountA: formatMoneyRaw(min), amountB: formatMoneyRaw(max) }
        : {}),
      counterAccountId: hint.accountId ?? null,
      title: hint.title ?? '',
    });
  }

  protected save(e: PayeeEntry): void {
    const d = this.draft();
    if (!d || this.busy() || !this.changed(e, d)) return;
    const changes = { nickname: d.nickname.trim() || null };
    this.run(
      this.idFor(e).pipe(switchMap((id) => this.api.updatePayee(id, changes))),
      `Favorecido salvo: ${changes.nickname ?? e.name}`,
      true,
    );
  }

  /** Junta nesta linha o outro favorecido (ou o nome sem cadastro). */
  protected merge(e: PayeeEntry, other: { payeeId?: number | null; name: string }): void {
    const what = other.payeeId == null ? { name: other.name } : { otherId: other.payeeId };
    this.run(this.idFor(e).pipe(switchMap((id) => this.api.mergePayee(id, what))), `Juntei ${other.name} em ${e.name}`);
  }

  /** "Não sugerir" do pede regra: a assinatura fica dispensada e a lista recarrega. */
  protected dismissHint(signature: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.dismissRuleSuggestion(signature).subscribe({
      next: () => {
        this.busy.set(false);
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
      },
    });
  }

  protected toggleMenu(i: PayeeIdentifierCount): void {
    this.menuFor.set(this.menuFor() === this.idKey(i) ? null : this.idKey(i));
  }

  /** "Não é este favorecido…" do menu: a confirmação abre no lugar, sem gravar. */
  protected askSeparate(i: PayeeIdentifierCount): void {
    this.menuFor.set(null);
    this.separating.set(this.idKey(i));
  }

  /** "São diferentes": o par deixa de ser sugerido, e a lista recarrega com o painel aberto. */
  protected notTheSame(s: MergeSuggestion): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.dismissMergeSuggestion(s.signature).subscribe({
      next: () => {
        this.busy.set(false);
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
      },
    });
  }

  protected separate(e: PayeeEntry, identifier: PayeeIdentifierCount): void {
    if (e.id === null) return;
    this.separating.set(null);
    this.run(this.api.separatePayee(e.id, { kind: identifier.kind, value: identifier.value }), `Separei ${identifier.value} de ${e.name}`);
  }

  /** Grava os apelidos da prévia numa alteração só; o aviso oferece desfazer. */
  protected standardize(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.standardizeError.set(null);
    this.api.standardizeApply().subscribe({
      next: (r) => {
        const text = r.count === 1 ? 'Padronizei o nome de 1 favorecido' : `Padronizei o nome de ${r.count} favorecidos`;
        this.undoService.offer(text, '', r.changeSetId, () => this.load());
        this.busy.set(false);
        this.previewOpen.set(false);
        this.overview.refresh();
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.standardizeError.set(apiMessage(err));
      },
    });
  }

  /** Uma regra mudou (pela lista do favorecido ou das gerais): o favorecido continua aberto. */
  protected ruleSaved(saved: RuleSaved): void {
    this.undoService.offer(saved.text, saved.detail, saved.changeSetId, () => this.load());
    this.overview.refresh();
    this.load();
  }

  /** O id do cadastro; um nome sem cadastro é cadastrado agora. */
  private idFor(e: PayeeEntry): Observable<number> {
    return e.id !== null ? of(e.id) : this.api.createPayee({ name: e.name }).pipe(map((r) => r.payee.id));
  }

  /** Grava e fecha o painel; `andGo` é o "Salvar e ir": salvo o apelido, segue para a troca que esperava. */
  private run(action: Observable<PayeeChange>, text: string, andGo = false): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.undoService.offer(text, '', r.changeSetId, () => this.load());
        this.busy.set(false);
        // só o salvar do apelido segue a troca; as outras ações (juntar, separar) fecham, e fechar desiste dela
        if (andGo && this.panels.waiting()) this.panels.proceed();
        else this.close();
        this.overview.refresh();
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
        // o cadastro pode ter sido criado antes do passo que falhou: a lista traz o id novo
        this.load();
      },
    });
  }

  private load(): void {
    this.reloads.next(this.reloads.value + 1);
    this.api.standardizePreview().subscribe((list) => {
      this.proposals.set(list);
      if (list.length === 0) this.previewOpen.set(false);
    });
  }
}
