import { Component, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, map, of, switchMap } from 'rxjs';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, formatMoney, parseMoney } from '../shared/format';
import { UndoService } from '../history/undo';
import { KIND_LABELS, MAX_TITLE_LENGTH } from '../transaction/transaction-api';
import { PayeeApi, PayeeEntry, PayeeRule } from './payee-api';
import { ChipOption, Chips } from '../shared/ui/chips';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SearchField } from '../shared/ui/search-field';
import { Tag } from '../shared/ui/tag';
import { Skeleton } from '../shared/ui/skeleton';

type Filter = 'all' | 'registered' | 'suggested';

interface Draft {
  nickname: string;
  /** '' = sem categoria padrao */
  categoryId: string;
  self: boolean;
  /** regras como ficarao (sem a contagem) */
  rules: PayeeRule[];
}

/** Formulario de regra nova, como digitado. */
interface NewRule {
  direction: '' | 'IN' | 'OUT';
  amountMin: string;
  amountMax: string;
  description: string;
  title: string;
  categoryId: string;
}

const EMPTY_RULE: NewRule = { direction: 'OUT', amountMin: '', amountMax: '', description: '', title: '', categoryId: '' };

/**
 * Tela Favorecidos (ADR-0008): ver e ajustar o cadastro - apelido, categoria padrao,
 * "sou eu", as regras que tem o favorecido como condicao (em ordem) - e juntar ou
 * separar nomes do extrato. O caminho normal continua sendo a
 * sidebar e a revisao; aqui e para conferir e consertar. Uma chave sem cadastro vira
 * favorecido na primeira vez que algo e salvo.
 */
@Component({
  selector: 'app-payees-page',
  imports: [PageHeader, SearchField, Chips, EmptyState, Tag, Money, Skeleton],
  templateUrl: './payees-page.html',
  styleUrl: './payees-page.css',
})
export class PayeesPage {
  private readonly api = inject(PayeeApi);
  private readonly undoService = inject(UndoService);
  private readonly overview = inject(OverviewStore);
  protected readonly categories = inject(CategoryStore);

  protected readonly entries = signal<PayeeEntry[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('all');
  /** linha aberta: a primeira chave identifica (o id muda ao cadastrar) */
  protected readonly openKey = signal<string | null>(null);
  protected readonly draft = signal<Draft | null>(null);
  /** formulario de regra nova aberto */
  protected readonly newRule = signal<NewRule | null>(null);
  protected readonly newRuleError = signal<string | null>(null);

  protected readonly filters = computed<ChipOption<Filter>[]>(() => [
    { id: 'all', label: 'Todos' },
    { id: 'registered', label: 'Cadastrados' },
    { id: 'suggested', label: 'Juntar?', count: this.suggestedCount() },
  ]);

  protected readonly rows = computed(() => {
    const q = this.query().trim().toLowerCase();
    const f = this.filter();
    return this.entries().filter((e) => {
      if (f === 'registered' && e.id === null) return false;
      if (f === 'suggested' && e.mergeSuggestions.length === 0) return false;
      if (!q) return true;
      return (
        e.name.toLowerCase().includes(q) ||
        e.aliases.some((a) => a.originalName.toLowerCase().includes(q) || a.key.toLowerCase().includes(q))
      );
    });
  });
  protected readonly suggestedCount = computed(() => this.entries().filter((e) => e.mergeSuggestions.length > 0).length);

  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly maxNickname = MAX_TITLE_LENGTH;

  constructor() {
    this.categories.ensureLoaded();
    this.load();
  }

  protected keyOf(e: PayeeEntry): string {
    return e.aliases[0]?.key ?? e.name;
  }

  /** Nomes do extrato para mostrar menor (quando o nome e apelido, ou ha mais de um). */
  protected originals(e: PayeeEntry): string {
    const names = e.aliases.map((a) => a.originalName).filter((n) => n !== e.name);
    return names.join(' · ');
  }

  protected categoryLabel(e: PayeeEntry): string {
    if (e.self) return 'Não é gasto (sou eu)';
    return e.defaultCategoryId === null ? '' : this.categories.label(e.defaultCategoryId);
  }

  protected toggle(e: PayeeEntry): void {
    const key = this.keyOf(e);
    if (this.openKey() === key) {
      this.close();
      return;
    }
    this.openKey.set(key);
    this.error.set(null);
    this.draft.set({
      nickname: e.nickname ?? '',
      categoryId: e.defaultCategoryId === null ? '' : String(e.defaultCategoryId),
      self: e.self,
      rules: e.rules.map(({ matchCount: _, ...r }) => r),
    });
    this.newRule.set(null);
  }

  protected close(): void {
    this.openKey.set(null);
    this.draft.set(null);
    this.newRule.set(null);
    this.error.set(null);
  }

  /** "Saída de R$ 55,00 · PIX ENVIADO · dia 1 a 10" */
  protected describeRule(r: PayeeRule): string {
    const parts: string[] = [];
    const direction = r.direction === 'OUT' ? 'Saída' : r.direction === 'IN' ? 'Entrada' : 'Qualquer valor';
    if (r.amountMin !== null && r.amountMax !== null) {
      parts.push(
        r.amountMin === r.amountMax
          ? `${direction} de ${formatBrl(r.amountMin)}`
          : `${direction} de ${formatBrl(r.amountMin)} a ${formatBrl(r.amountMax)}`,
      );
    } else if (r.amountMin !== null) {
      parts.push(`${direction} a partir de ${formatBrl(r.amountMin)}`);
    } else if (r.amountMax !== null) {
      parts.push(`${direction} até ${formatBrl(r.amountMax)}`);
    } else if (r.direction !== null) {
      parts.push(direction);
    }
    if (r.descriptionText) {
      parts.push(r.descriptionOp === 'IS' ? r.descriptionText : `descrição contém ${r.descriptionText}`);
    }
    if (r.kinds && r.kinds.length > 0) {
      parts.push(r.kinds.map((k) => KIND_LABELS[k]).join('/'));
    }
    if (r.dayMin !== null || r.dayMax !== null) {
      parts.push(r.dayMin === r.dayMax ? `dia ${r.dayMin}` : `dia ${r.dayMin ?? 1} a ${r.dayMax ?? 31}`);
    }
    if (r.enabled === false) {
      parts.push('desligada');
    }
    return parts.join(' · ');
  }

  /** "Futebol · Hobbies › Futebol · extraordinário" */
  protected ruleResult(r: PayeeRule): string {
    return [r.title, r.categoryId === null ? null : this.categories.label(r.categoryId), r.extraordinary ? 'extraordinário' : null]
      .filter(Boolean)
      .join(' · ');
  }

  protected moveRule(index: number, delta: number): void {
    const d = this.draft();
    if (!d) return;
    const rules = [...d.rules];
    const [rule] = rules.splice(index, 1);
    rules.splice(index + delta, 0, rule);
    this.patch({ rules });
  }

  protected removeRule(index: number): void {
    const d = this.draft();
    if (d) this.patch({ rules: d.rules.filter((_, i) => i !== index) });
  }

  protected openNewRule(): void {
    this.newRule.set({ ...EMPTY_RULE });
    this.newRuleError.set(null);
  }

  protected patchNewRule(change: Partial<NewRule>): void {
    const r = this.newRule();
    if (r) this.newRule.set({ ...r, ...change });
  }

  /** Poe a regra nova na frente (a mais nova e mais especifica vence); salva com o resto. */
  protected addNewRule(): void {
    const r = this.newRule();
    const d = this.draft();
    if (!r || !d) return;
    const amountMin = parseMoney(r.amountMin);
    const amountMax = parseMoney(r.amountMax);
    if (Number.isNaN(amountMin) || Number.isNaN(amountMax)) {
      this.newRuleError.set('Não entendi o valor. Use algo como 55 ou 1.234,50.');
      return;
    }
    if (amountMin !== null && amountMax !== null && amountMin > amountMax) {
      this.newRuleError.set('O primeiro valor é maior que o segundo.');
      return;
    }
    const rule: PayeeRule = {
      id: null,
      priority: null,
      enabled: true,
      payeeId: null,
      counterpartyOp: null,
      counterpartyText: null,
      descriptionOp: r.description ? 'IS' : null,
      descriptionText: r.description || null,
      kinds: null,
      direction: r.direction === '' ? null : r.direction,
      amountMin,
      amountMax,
      dayMin: null,
      dayMax: null,
      title: r.title.trim() || null,
      categoryId: r.categoryId === '' ? null : Number(r.categoryId),
      extraordinary: false,
    };
    if (rule.direction === null && amountMin === null && amountMax === null && rule.descriptionText === null) {
      this.newRuleError.set('Escolha pelo menos uma condição: entrada/saída, valor ou descrição.');
      return;
    }
    if (rule.title === null && rule.categoryId === null) {
      this.newRuleError.set('A regra precisa dar um nome ou uma categoria.');
      return;
    }
    this.patch({ rules: [rule, ...d.rules] });
    this.newRule.set(null);
  }

  protected patch(change: Partial<Draft>): void {
    const d = this.draft();
    if (d) this.draft.set({ ...d, ...change });
  }

  private baseChanged(e: PayeeEntry, d: Draft): boolean {
    return (
      d.nickname.trim() !== (e.nickname ?? '') ||
      d.categoryId !== (e.defaultCategoryId === null ? '' : String(e.defaultCategoryId)) ||
      d.self !== e.self
    );
  }

  private rulesChanged(e: PayeeEntry, d: Draft): boolean {
    return JSON.stringify(d.rules) !== JSON.stringify(e.rules.map(({ matchCount: _, ...r }) => r));
  }

  protected changed(e: PayeeEntry, d: Draft): boolean {
    return this.baseChanged(e, d) || this.rulesChanged(e, d);
  }

  protected save(e: PayeeEntry): void {
    const d = this.draft();
    if (!d || this.busy() || !this.changed(e, d)) return;
    const changes = {
      nickname: d.nickname.trim() || null,
      defaultCategoryId: d.categoryId === '' ? null : Number(d.categoryId),
      self: d.self,
    };
    const withBase = this.baseChanged(e, d);
    const withRules = this.rulesChanged(e, d);
    this.run(
      this.idFor(e).pipe(
        switchMap((id) =>
          (withBase ? this.api.update(id, changes) : of({ changed: 0, batchId: null })).pipe(
            switchMap((a) =>
              (withRules ? this.api.setRules(id, d.rules) : of({ changed: 0, batchId: null })).pipe(
                // dois lotes (cadastro e regras): o "Desfazer" do aviso desfaz o ultimo
                map((b) => ({ changed: a.changed + b.changed, batchId: b.batchId ?? a.batchId })),
              ),
            ),
          ),
        ),
      ),
      `Favorecido salvo: ${changes.nickname ?? e.name}`,
    );
  }

  /** Junta nesta linha o dono de `key`. */
  protected merge(e: PayeeEntry, key: string, name: string): void {
    this.run(this.idFor(e).pipe(switchMap((id) => this.api.merge(id, key))), `Juntei ${name} em ${e.name}`);
  }

  protected split(e: PayeeEntry, key: string, name: string): void {
    if (e.id === null) return;
    this.run(this.api.split(e.id, key), `Separei ${name} de ${e.name}`);
  }

  /** O id do cadastro; uma chave sem cadastro e cadastrada agora. */
  private idFor(e: PayeeEntry): Observable<number> {
    return e.id !== null ? of(e.id) : this.api.create(this.keyOf(e)).pipe(map((p) => p.id));
  }

  private run(action: Observable<{ changed: number; batchId: number | null }>, text: string): void {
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
