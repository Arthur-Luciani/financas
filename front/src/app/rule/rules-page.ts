import { Component, computed, inject, signal } from '@angular/core';
import { toObservable } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { BehaviorSubject, combineLatest, switchMap } from 'rxjs';

import { ClassificationApi } from '../api/classification-api';
import { RuleEntry, RulePage } from '../api/types';
import { UndoService } from '../shared/undo';
import { OverviewStore } from '../shared/overview-store';
import { ChipOption, Chips } from '../shared/ui/chips';
import { EmptyState } from '../shared/ui/empty-state';
import { PAGE_SIZE, clampPage, pageCount, resetPageOnChange, urlPage } from '../shared/pagination';
import { debouncedSearch } from '../shared/search-debounce';
import { PageHeader } from '../shared/ui/page-header';
import { Pagination } from '../shared/ui/pagination';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { RuleSaved } from '../shared/rule-form';
import { emptyForm } from '../shared/rule-form';
import { RuleList } from '../shared/ui/rule-list';

type Filter = 'all' | 'on' | 'off' | 'idle';

const SERVER_FILTER = { all: 'ALL', on: 'ON', off: 'OFF', idle: 'IDLE' } as const;

/**
 * Todas as regras, na ordem em que valem (ADR-0012, item 6; ADR-0027, item 4): a visão de dentro de O
 * que o Cofre aprendeu para a ordem global, que é onde se reordena entre favorecidos diferentes. Cada
 * regra em prosa, com quantas transações a seguem e o último mês; reordenar, ligar e desligar, editar
 * (com a prévia do que muda) e excluir (a prévia diz o que volta para a revisão). As ligadas que ninguém
 * seguiu nos últimos meses ficam marcadas "sem uso", com um filtro, para achar as quebradas sem procurar.
 * A página, a busca e o filtro são do servidor (#558, etapa 7): a tela só guarda a página aberta.
 */
@Component({
  selector: 'app-rules-page',
  imports: [RouterLink, PageHeader, Pagination, SearchField, Chips, EmptyState, Skeleton, RuleList],
  templateUrl: './rules-page.html',
  styleUrl: './rules-page.css',
})
export class RulesPage {
  private readonly api = inject(ClassificationApi);
  private readonly undoService = inject(UndoService);
  private readonly overview = inject(OverviewStore);
  private readonly ruleDialog = inject(RuleDialogStore);

  protected readonly data = signal<RulePage | null>(null);
  protected readonly loading = signal(true);
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('all');
  /** conta as leituras pedidas à mão (gravou, desfez): a mesma página de novo */
  private readonly reloads = new BehaviorSubject(0);

  protected readonly entries = computed<RuleEntry[]>(() => this.data()?.items ?? []);
  protected readonly total = computed(() => this.data()?.total ?? 0);

  protected readonly filters = computed<ChipOption<Filter>[]>(() => {
    const counts = this.data()?.counts;
    return [
      { id: 'all', label: 'Todas', count: counts?.all },
      { id: 'on', label: 'Ligadas' },
      { id: 'off', label: 'Desligadas', count: counts?.off },
      { id: 'idle', label: 'Sem uso', count: counts?.idle },
    ];
  });

  private readonly url = urlPage();
  /** A página aberta (`?pagina=`), limitada ao que existe. */
  protected readonly page = computed(() => clampPage(this.url.page(), pageCount(this.total())));

  /** Reordenar só na lista inteira (filtro ou busca mudariam o sentido de "subir"). */
  protected readonly reorderable = computed(() => this.filter() === 'all' && this.query().trim() === '');

  /** Quantas regras há no total, para saber qual é a última da ordem. */
  protected readonly allCount = computed(() => this.data()?.counts.all ?? 0);

  constructor() {
    resetPageOnChange(this.url, () => this.filter() + '|' + this.query());
    // a busca espera a pessoa parar de digitar; o resto pede na hora
    combineLatest([toObservable(this.filter), debouncedSearch(this.query), toObservable(this.url.page), this.reloads])
      .pipe(
        switchMap(([filter, q, page]) =>
          this.api.rulesPage({ q: q.trim(), filter: SERVER_FILTER[filter], limit: PAGE_SIZE, offset: (page - 1) * PAGE_SIZE }),
        ),
      )
      .subscribe((page) => {
        this.data.set(page);
        this.loading.set(false);
        // a página pedida passou do fim (apagou regras, ou a URL antiga): vai para a última
        const last = pageCount(page.total);
        if (this.url.page() > last) this.url.go(last);
      });
  }

  protected goTo(page: number): void {
    this.url.go(page);
    window.scrollTo?.({ top: 0 });
  }

  protected openNew(): void {
    this.ruleDialog.openRule({ form: emptyForm(), reload: () => this.load() });
  }

  protected edit(entry: RuleEntry): void {
    this.ruleDialog.openRule({ entry, reload: () => this.load() });
  }

  protected finish(saved: RuleSaved): void {
    this.undoService.offer(saved.text, saved.detail, saved.changeSetId, () => this.load());
    this.overview.refresh();
    this.load();
  }

  private load(): void {
    this.reloads.next(this.reloads.value + 1);
  }
}
