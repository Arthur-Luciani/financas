import { Component, computed, effect, inject, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { Observable } from 'rxjs';

import { AccountStore } from '../account/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { Channel, Preview, PreviewChange, RuleEntry } from '../api/types';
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
import { AMOUNT_OPS, MAX_TITLE_LENGTH } from '../transaction/correction';
import { FORM_CHANNELS, RuleForm, emptyForm, formOf, ruleOf, ruleSentence } from './rule-form';

/** Um favorecido cadastrado, para a condição "favorecido é". */
interface PayeeOption {
  id: number;
  name: string;
  /** agrega compras diferentes: precisa de outra condição */
  generic: boolean;
}

type Filter = 'all' | 'on' | 'off' | 'idle';

/** "nova" = o editor de uma regra nova; um numero = a regra aberta. */
type Open = 'new' | number | null;

const MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];

/** Os meses (com o atual) em que alguma transação precisa ter seguido a regra para ela contar como em uso. */
export const IDLE_MONTHS = 3;

/**
 * Ligada e sem nenhuma transação que a siga nos últimos {@link IDLE_MONTHS} meses: quebrada (a
 * condição não casa mais com o que o banco manda), coberta por outra acima ou só sem uso.
 */
export function isIdle(e: RuleEntry, today: Date): boolean {
  if (e.rule.enabled === false) return false;
  if (!e.lastMonth) return true;
  const [year, month] = e.lastMonth.split('-').map(Number);
  const age = (today.getFullYear() - year) * 12 + today.getMonth() + 1 - month;
  return age >= IDLE_MONTHS;
}

/**
 * Tela Regras (ADR-0012, item 6): todas as regras em ordem de prioridade (a primeira que define um
 * campo vale), cada uma em prosa, com quantas transações a seguem e o último mês. Dá para
 * reordenar, ligar e desligar, editar (com a prévia do que muda) e excluir (a prévia diz o que
 * volta para a revisão). As condições novas do Livro (meio, conta, documento) e a contrapartida
 * (categoria ou conta sua) entram aqui. As ligadas que ninguém seguiu nos últimos meses ficam marcadas
 * "sem uso", com um filtro, para achar as quebradas sem procurar. O caminho normal de criar regra continua sendo a sidebar
 * da transação; aqui é para ver tudo junto e consertar.
 */
@Component({
  selector: 'app-rules-page',
  imports: [NgTemplateOutlet, PageHeader, SearchField, Chips, EmptyState, Tag, Money, Skeleton, CategoryPicker],
  templateUrl: './rules-page.html',
  styleUrl: './rules-page.css',
})
export class RulesPage {
  private readonly api = inject(ClassificationApi);
  private readonly undoService = inject(UndoService);
  private readonly overview = inject(OverviewStore);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  protected readonly accounts = inject(AccountStore);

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
  protected readonly preview = signal<Preview | null>(null);
  /** a exclusão pedida e a prévia dela, esperando confirmar */
  protected readonly deleting = signal<Preview | null>(null);

  protected readonly amountOps = AMOUNT_OPS;
  protected readonly channels = FORM_CHANNELS;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly dayMonth = formatDayMonth;
  protected readonly mask = maskAmounts;
  protected readonly ruleSentence = ruleSentence;
  protected readonly isPending = (c: PreviewChange): boolean => c.pendingAfter;
  private readonly today = new Date();
  protected readonly idle = (e: RuleEntry): boolean => isIdle(e, this.today);
  protected readonly idleMonths = IDLE_MONTHS;

  protected readonly filters = computed<ChipOption<Filter>[]>(() => [
    { id: 'all', label: 'Todas', count: this.entries().length },
    { id: 'on', label: 'Ligadas' },
    { id: 'off', label: 'Desligadas', count: this.entries().filter((e) => e.rule.enabled === false).length },
    { id: 'idle', label: 'Sem uso', count: this.entries().filter(this.idle).length },
  ]);

  protected readonly rows = computed(() => {
    const q = this.query().trim().toLowerCase();
    const f = this.filter();
    const payee = this.payeeFilter();
    return this.entries().filter((e) => {
      if (f === 'on' && e.rule.enabled === false) return false;
      if (f === 'off' && e.rule.enabled !== false) return false;
      if (f === 'idle' && !this.idle(e)) return false;
      if (payee !== null && e.rule.payeeId !== payee) return false;
      if (!q) return true;
      const category = e.rule.counterAccountId === null ? '' : this.accounts.label(e.rule.counterAccountId);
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
    this.accounts.ensureLoaded();
    this.route.queryParamMap.subscribe((params) => {
      const id = params.get('favorecido');
      this.payeeFilter.set(id === null ? null : Number(id));
    });
    this.api.payees().subscribe((list) =>
      this.payees.set(list.filter((p) => p.id !== null).map((p) => ({ id: p.id!, name: p.nickname ?? p.name, generic: p.generic }))),
    );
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
        sub = this.api.previewRule(p.rule).subscribe({
          next: (result) => this.preview.set(result),
          error: (e) => this.error.set(apiMessage(e)),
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

  /** A regra aberta no editor, se for uma que já existe. */
  protected readonly openEntry = computed(() => {
    const open = this.open();
    return typeof open === 'number' ? (this.entries().find((e) => e.rule.id === open) ?? null) : null;
  });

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

  protected toggleChannel(channel: Channel): void {
    const f = this.form();
    if (f) {
      this.patch({ channels: f.channels.includes(channel) ? f.channels.filter((k) => k !== channel) : [...f.channels, channel] });
    }
  }

  protected countText(p: Preview): string {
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

  /** "Mercado → Lazer", "volta para a revisão", "nome: Futebol", "passa a ser fora da rotina" */
  protected changeLines(c: PreviewChange): string[] {
    const out: string[] = [];
    if (c.accountBefore !== c.accountAfter) {
      const after = c.pendingAfter ? 'volta para a revisão' : this.accounts.categoryLabel(c.accountAfter);
      out.push(`${this.accounts.categoryLabel(c.accountBefore)} → ${after}`);
    }
    if (c.nameBefore !== c.nameAfter) {
      out.push(`nome: ${c.nameBefore} → ${c.nameAfter}`);
    }
    if (c.extraordinaryBefore !== c.extraordinaryAfter) {
      out.push(c.extraordinaryAfter ? 'passa a ser fora da rotina' : 'deixa de ser fora da rotina');
    }
    return out;
  }

  protected save(): void {
    const p = this.parsed();
    const open = this.open();
    if (!p || !('rule' in p) || this.busy()) return;
    const request = open === 'new' ? this.api.createRule(p.rule) : this.api.updateRule(open as number, p.rule);
    this.run(request, open === 'new' ? 'Regra criada' : 'Regra salva');
  }

  /** Liga ou desliga sem abrir o editor. */
  protected toggleEnabled(e: RuleEntry): void {
    if (this.busy()) return;
    const enabled = e.rule.enabled === false;
    this.run(this.api.updateRule(e.rule.id!, { ...e.rule, enabled }), enabled ? 'Regra ligada' : 'Regra desligada');
  }

  /** Primeiro clique: a previa da exclusao; o segundo confirma. */
  protected askDelete(e: RuleEntry): void {
    this.api.previewRule(e.rule, true).subscribe((p) => this.deleting.set(p));
  }

  protected confirmDelete(id: number): void {
    this.run(this.api.deleteRule(id), 'Regra excluída');
  }

  protected move(e: RuleEntry, delta: number): void {
    if (!this.canReorder()) return;
    const ids = this.entries().map((x) => x.rule.id!);
    const i = ids.indexOf(e.rule.id!);
    const [id] = ids.splice(i, 1);
    ids.splice(i + delta, 0, id);
    this.run(this.api.orderRules(ids), delta < 0 ? 'Regra subiu' : 'Regra desceu');
  }

  private run(action: Observable<{ batchId: number | null }>, text: string): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.undoService.offer(text, '', r.batchId, () => this.load());
        this.busy.set(false);
        this.close();
        this.overview.refresh();
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
      },
    });
  }

  private load(): void {
    this.api.rules().subscribe((list) => {
      this.entries.set(list);
      this.loading.set(false);
    });
  }
}
