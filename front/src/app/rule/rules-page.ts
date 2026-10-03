import { Component, computed, effect, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { NgTemplateOutlet } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { Observable } from 'rxjs';

import { CategoryStore } from '../category/category-store';
import { UndoService } from '../history/undo';
import { OverviewStore } from '../overview/overview-store';
import { formatDayMonth, maskAmounts } from '../shared/format';
import { ChipOption, Chips } from '../shared/ui/chips';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { CategoryPicker } from '../transaction/category-picker';
import { AMOUNT_OPS } from '../transaction/correction';
import { MAX_TITLE_LENGTH, PreviewChange, RulePreview, TransactionKind } from '../transaction/transaction-api';
import { ChangeResult, PayeeOption, RuleApi, RuleEntry } from './rule-api';
import { FORM_KINDS, RuleForm, emptyForm, formOf, ruleOf } from './rule-form';

type Filter = 'all' | 'on' | 'off';

/** "nova" = o editor de uma regra nova; um numero = a regra aberta. */
type Open = 'new' | number | null;

const MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];

/**
 * Tela Regras (ADR-0012, item 6): todas as regras em ordem de prioridade (a primeira que
 * define um campo vale), cada uma em prosa, com quantas transacoes a seguem e o ultimo mes.
 * Da para reordenar, ligar e desligar, editar (com a previa do que muda) e excluir (a
 * previa diz o que volta para a revisao). O caminho normal de criar regra continua sendo a
 * sidebar da transacao; aqui e para ver tudo junto e consertar.
 */
@Component({
  selector: 'app-rules-page',
  imports: [NgTemplateOutlet, PageHeader, SearchField, Chips, EmptyState, Tag, Money, Skeleton, CategoryPicker],
  templateUrl: './rules-page.html',
  styleUrl: './rules-page.css',
})
export class RulesPage {
  private readonly api = inject(RuleApi);
  private readonly undoService = inject(UndoService);
  private readonly overview = inject(OverviewStore);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly categories = inject(CategoryStore);

  protected readonly entries = signal<RuleEntry[]>([]);
  protected readonly payees = signal<PayeeOption[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('all');
  /** so as regras deste favorecido (vindo da tela Favorecidos) */
  protected readonly payeeFilter = signal<number | null>(null);
  protected readonly open = signal<Open>(null);
  protected readonly form = signal<RuleForm | null>(null);
  protected readonly preview = signal<RulePreview | null>(null);
  /** a exclusao pedida e a previa dela, esperando confirmar */
  protected readonly deleting = signal<RulePreview | null>(null);

  protected readonly amountOps = AMOUNT_OPS;
  protected readonly kinds = FORM_KINDS;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly dayMonth = formatDayMonth;
  protected readonly mask = maskAmounts;
  protected readonly isPending = (c: PreviewChange): boolean => c.pendingAfter;

  protected readonly filters = computed<ChipOption<Filter>[]>(() => [
    { id: 'all', label: 'Todas', count: this.entries().length },
    { id: 'on', label: 'Ligadas' },
    { id: 'off', label: 'Desligadas', count: this.entries().filter((e) => e.rule.enabled === false).length },
  ]);

  protected readonly rows = computed(() => {
    const q = this.query().trim().toLowerCase();
    const f = this.filter();
    const payee = this.payeeFilter();
    return this.entries().filter((e) => {
      if (f === 'on' && e.rule.enabled === false) return false;
      if (f === 'off' && e.rule.enabled !== false) return false;
      if (payee !== null && e.rule.payeeId !== payee) return false;
      if (!q) return true;
      const category = e.rule.categoryId === null ? '' : this.categories.label(e.rule.categoryId);
      return e.label.toLowerCase().includes(q) || category.toLowerCase().includes(q);
    });
  });

  /** Reordenar so com a lista inteira na tela (filtro mudaria o sentido de "subir"). */
  protected readonly canReorder = computed(
    () => this.rows().length === this.entries().length && this.open() === null && !this.busy(),
  );

  protected readonly payeeFilterName = computed(() => {
    const id = this.payeeFilter();
    return id === null ? null : (this.payees().find((p) => p.id === id)?.name ?? `favorecido ${id}`);
  });

  /** A regra do formulario, ou o que impede salvar. */
  protected readonly parsed = computed(() => {
    const f = this.form();
    const open = this.open();
    return f ? ruleOf(f, typeof open === 'number' ? open : null) : null;
  });
  protected readonly formError = computed(() => {
    const p = this.parsed();
    return p && 'error' in p ? p.error : null;
  });

  constructor() {
    this.categories.ensureLoaded();
    this.route.queryParamMap.subscribe((params) => {
      const id = params.get('favorecido');
      this.payeeFilter.set(id === null ? null : Number(id));
    });
    this.api.payees().subscribe((list) => this.payees.set(list));
    this.load();
    // a previa acompanha o formulario (com uma pausa curta enquanto digita)
    effect((onCleanup) => {
      const p = this.parsed();
      this.preview.set(null);
      if (!p || !('rule' in p)) {
        return;
      }
      let sub: { unsubscribe(): void } | null = null;
      const timer = setTimeout(() => {
        sub = this.api.preview(p.rule).subscribe({
          next: (result) => this.preview.set(result),
          error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? null),
        });
      }, 250);
      onCleanup(() => {
        clearTimeout(timer);
        sub?.unsubscribe();
      });
    });
  }

  protected clearPayeeFilter(): void {
    this.router.navigate([], { queryParams: { favorecido: null }, queryParamsHandling: 'merge' });
  }

  protected position(e: RuleEntry): number {
    return this.entries().indexOf(e) + 1;
  }

  protected month(e: RuleEntry): string {
    if (!e.lastMonth) return '';
    const [year, month] = e.lastMonth.split('-').map(Number);
    return `${MONTHS[month - 1]}/${String(year).slice(2)}`;
  }

  protected toggleOpen(e: RuleEntry): void {
    if (this.open() === e.rule.id) {
      this.close();
      return;
    }
    this.start(e.rule.id!, formOf(e.rule));
  }

  protected openNew(): void {
    const form = emptyForm();
    const payee = this.payeeFilter();
    if (payee !== null) {
      form.payeeOp = 'payee';
      form.payeeId = payee;
    }
    this.start('new', form);
  }

  private start(open: Open, form: RuleForm): void {
    this.open.set(open);
    this.form.set(form);
    this.error.set(null);
    this.deleting.set(null);
  }

  protected close(): void {
    this.open.set(null);
    this.form.set(null);
    this.error.set(null);
    this.deleting.set(null);
  }

  protected patch(change: Partial<RuleForm>): void {
    const f = this.form();
    if (f) {
      this.form.set({ ...f, ...change });
      this.deleting.set(null);
    }
  }

  protected toggleKind(kind: TransactionKind): void {
    const f = this.form();
    if (f) {
      this.patch({ kinds: f.kinds.includes(kind) ? f.kinds.filter((k) => k !== kind) : [...f.kinds, kind] });
    }
  }

  protected countText(p: RulePreview): string {
    const n = p.changes.length;
    if (n === 0) {
      if (p.matchCount === 0) {
        return 'Não pega nenhuma transação hoje';
      }
      return p.matchCount === 1
        ? 'Nada muda: a transação que ela pega já está assim'
        : `Nada muda: as ${p.matchCount} que ela pega já estão assim`;
    }
    return n === 1 ? 'Muda 1 transação' : `Muda ${n} transações`;
  }

  /** "Mercado → Lazer", "volta para a revisão", "nome: Futebol", "extraordinária" */
  protected changeLines(c: PreviewChange): string[] {
    const out: string[] = [];
    if (c.categoryBefore !== c.categoryAfter) {
      const after = c.pendingAfter ? 'volta para a revisão' : this.categories.label(c.categoryAfter);
      out.push(`${this.categories.label(c.categoryBefore)} → ${after}`);
    }
    if (c.nameBefore !== c.nameAfter) {
      out.push(`nome: ${c.nameBefore} → ${c.nameAfter}`);
    }
    if (c.extraordinaryBefore !== c.extraordinaryAfter) {
      out.push(c.extraordinaryAfter ? 'passa a ser extraordinária' : 'deixa de ser extraordinária');
    }
    return out;
  }

  protected save(): void {
    const p = this.parsed();
    const open = this.open();
    if (!p || !('rule' in p) || this.busy()) return;
    const request = open === 'new' ? this.api.create(p.rule) : this.api.update(open as number, p.rule);
    this.run(request, open === 'new' ? 'Regra criada' : 'Regra salva');
  }

  /** Liga ou desliga sem abrir o editor. */
  protected toggleEnabled(e: RuleEntry): void {
    if (this.busy()) return;
    const enabled = e.rule.enabled === false;
    this.run(this.api.update(e.rule.id!, { ...e.rule, enabled }), enabled ? 'Regra ligada' : 'Regra desligada');
  }

  /** Primeiro clique: a previa da exclusao; o segundo confirma. */
  protected askDelete(e: RuleEntry): void {
    this.api.preview(e.rule, true).subscribe((p) => this.deleting.set(p));
  }

  protected confirmDelete(id: number): void {
    this.run(this.api.delete(id), 'Regra excluída');
  }

  protected move(e: RuleEntry, delta: number): void {
    if (!this.canReorder()) return;
    const ids = this.entries().map((x) => x.rule.id!);
    const i = ids.indexOf(e.rule.id!);
    const [id] = ids.splice(i, 1);
    ids.splice(i + delta, 0, id);
    this.run(this.api.reorder(ids), delta < 0 ? 'Regra subiu' : 'Regra desceu');
  }

  private run(action: Observable<ChangeResult>, text: string): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        const detail =
          r.changed === 0 ? 'Nenhuma transação mudou.' : r.changed === 1 ? '1 transação atualizada.' : `${r.changed} transações atualizadas.`;
        this.undoService.offer(text, detail, r.batchId, () => this.load());
        this.busy.set(false);
        this.close();
        this.overview.refresh();
        this.load();
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(err.error?.message ?? 'Não foi possível salvar.');
      },
    });
  }

  private load(): void {
    this.api.list().subscribe((list) => {
      this.entries.set(list);
      this.loading.set(false);
    });
  }
}
