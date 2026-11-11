import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AccountStore } from '../ledger/account-store';
import { ClassificationApi } from '../api/classification-api';
import { RuleEntry } from '../api/types';
import { UndoService } from '../shared/undo';
import { OverviewStore } from '../shared/overview-store';
import { ChipOption, Chips } from '../shared/ui/chips';
import { EmptyState } from '../shared/ui/empty-state';
import { clampPage, pageCount, pageSlice, resetPageOnChange, urlPage } from '../shared/pagination';
import { PageHeader } from '../shared/ui/page-header';
import { Pagination } from '../shared/ui/pagination';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { RuleSaved } from '../shared/rule-form';
import { emptyForm, isIdle } from '../shared/rule-form';
import { RuleList } from '../shared/ui/rule-list';

type Filter = 'all' | 'on' | 'off' | 'idle';

/**
 * Todas as regras, na ordem em que valem (ADR-0012, item 6; ADR-0027, item 4): a visão de dentro de O
 * que o Cofre aprendeu para a ordem global, que é onde se reordena entre favorecidos diferentes. Cada
 * regra em prosa, com quantas transações a seguem e o último mês; reordenar, ligar e desligar, editar
 * (com a prévia do que muda) e excluir (a prévia diz o que volta para a revisão). As ligadas que ninguém
 * seguiu nos últimos meses ficam marcadas "sem uso", com um filtro, para achar as quebradas sem procurar.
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
  private readonly accounts = inject(AccountStore);
  private readonly ruleDialog = inject(RuleDialogStore);

  protected readonly entries = signal<RuleEntry[]>([]);
  protected readonly loading = signal(true);
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('all');
  private readonly today = new Date();
  private readonly idle = (e: RuleEntry): boolean => isIdle(e, this.today);

  protected readonly filters = computed<ChipOption<Filter>[]>(() => [
    { id: 'all', label: 'Todas', count: this.entries().length },
    { id: 'on', label: 'Ligadas' },
    { id: 'off', label: 'Desligadas', count: this.entries().filter((e) => e.rule.enabled === false).length },
    { id: 'idle', label: 'Sem uso', count: this.entries().filter(this.idle).length },
  ]);

  protected readonly order = computed(() => this.entries().map((e) => e.rule.id));

  protected readonly rows = computed(() => {
    const q = this.query().trim().toLowerCase();
    const f = this.filter();
    return this.entries().filter((e) => {
      if (f === 'on' && e.rule.enabled === false) return false;
      if (f === 'off' && e.rule.enabled !== false) return false;
      if (f === 'idle' && !this.idle(e)) return false;
      if (!q) return true;
      const category = e.rule.counterAccountId === null ? '' : this.accounts.label(e.rule.counterAccountId);
      return e.label.toLowerCase().includes(q) || category.toLowerCase().includes(q);
    });
  });

  private readonly url = urlPage();
  /** A página aberta (`?pagina=`), limitada ao que existe. */
  protected readonly page = computed(() => clampPage(this.url.page(), pageCount(this.rows().length)));
  protected readonly pageRows = computed(() => pageSlice(this.rows(), this.page()));

  /** Reordenar so com a lista inteira na tela (filtro mudaria o sentido de "subir"). */
  protected readonly reorderable = computed(() => this.rows().length === this.entries().length);

  constructor() {
    this.accounts.ensureLoaded();
    resetPageOnChange(this.url, () => this.filter() + '|' + this.query());
    this.load();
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
    this.api.rules().subscribe((list) => {
      this.entries.set(list);
      this.loading.set(false);
    });
  }
}
