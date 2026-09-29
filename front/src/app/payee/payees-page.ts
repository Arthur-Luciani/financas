import { Component, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, map, of, switchMap } from 'rxjs';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatDayMonth, formatMoney } from '../shared/format';
import { ToastStore } from '../shared/toast';
import { MAX_TITLE_LENGTH } from '../transaction/transaction-api';
import { PayeeApi, PayeeEntry } from './payee-api';

type Filter = 'all' | 'registered' | 'suggested';

interface Draft {
  nickname: string;
  /** '' = sem categoria padrao */
  categoryId: string;
  self: boolean;
}

/**
 * Tela Favorecidos (ADR-0008): ver e ajustar o cadastro - apelido, categoria padrao,
 * "sou eu" - e juntar ou separar nomes do extrato. O caminho normal continua sendo a
 * gaveta e a revisao; aqui e para conferir e consertar. Uma chave sem cadastro vira
 * favorecido na primeira vez que algo e salvo.
 */
@Component({
  selector: 'app-payees-page',
  templateUrl: './payees-page.html',
  styleUrl: './payees-page.css',
})
export class PayeesPage {
  private readonly api = inject(PayeeApi);
  private readonly toast = inject(ToastStore);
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

  protected readonly filters: { id: Filter; label: string }[] = [
    { id: 'all', label: 'Todos' },
    { id: 'registered', label: 'Cadastrados' },
    { id: 'suggested', label: 'Juntar?' },
  ];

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
    });
  }

  protected close(): void {
    this.openKey.set(null);
    this.draft.set(null);
    this.error.set(null);
  }

  protected patch(change: Partial<Draft>): void {
    const d = this.draft();
    if (d) this.draft.set({ ...d, ...change });
  }

  protected changed(e: PayeeEntry, d: Draft): boolean {
    return (
      d.nickname.trim() !== (e.nickname ?? '') ||
      d.categoryId !== (e.defaultCategoryId === null ? '' : String(e.defaultCategoryId)) ||
      d.self !== e.self
    );
  }

  protected save(e: PayeeEntry): void {
    const d = this.draft();
    if (!d || this.busy() || !this.changed(e, d)) return;
    const changes = {
      nickname: d.nickname.trim() || null,
      defaultCategoryId: d.categoryId === '' ? null : Number(d.categoryId),
      self: d.self,
    };
    this.run(
      this.idFor(e).pipe(switchMap((id) => this.api.update(id, changes))),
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

  private run(action: Observable<{ changed: number }>, text: string): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        const detail =
          r.changed === 0 ? 'Nenhuma transação mudou.' : r.changed === 1 ? '1 transação atualizada.' : `${r.changed} transações atualizadas.`;
        this.toast.show(text, detail);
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
