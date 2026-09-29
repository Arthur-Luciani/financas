import { Component, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, of, switchMap } from 'rxjs';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth } from '../shared/format';
import { ToastStore } from '../shared/toast';
import { KIND_LABELS, MAX_TITLE_LENGTH, Transaction, TransactionApi } from './transaction-api';
import { autoExplanation, classify } from './transaction-view';

/** Abre a gaveta de correcao de qualquer tela (Mes, Transacoes). */
@Injectable({ providedIn: 'root' })
export class TransactionDrawerStore {
  readonly transaction = signal<Transaction | null>(null);

  open(t: Transaction): void {
    this.transaction.set(t);
  }

  close(): void {
    this.transaction.set(null);
  }
}

interface Draft {
  /** categoria de topo escolhida */
  topId: number | null;
  /** categoria final (topo = "Geral", ou subcategoria) */
  categoryId: number | null;
  extraordinary: boolean;
  scope: 'only' | 'always';
  /** o que esta no campo Nome (comeca com o nome atual) */
  name: string;
}

/**
 * Gaveta lateral para corrigir uma transacao: nome (o titulo se edita no lugar e vale so
 * para ela), categoria (com subcategoria ou "Geral"), escopo ("so esta" ou "sempre para o
 * favorecido", com quantas transacoes alcanca) e extraordinario. A anotacao aparece so
 * para leitura. Entradas e estornos que o sistema categorizou sozinho so explicam a
 * categoria, mas aceitam nome. Tudo cabe na altura da tela, sem scroll. Montada uma vez
 * na casca do app.
 */
@Component({
  selector: 'app-transaction-drawer',
  templateUrl: './transaction-drawer.html',
  styleUrl: './transaction-drawer.css',
  host: { '(document:keydown.escape)': 'close()' },
})
export class TransactionDrawer {
  private readonly api = inject(TransactionApi);
  private readonly overview = inject(OverviewStore);
  private readonly toast = inject(ToastStore);
  protected readonly drawer = inject(TransactionDrawerStore);
  protected readonly categories = inject(CategoryStore);

  protected readonly draft = signal<Draft | null>(null);
  /** quantas transacoes o "sempre" alcanca (null enquanto carrega) */
  protected readonly scopeCount = signal<number | null>(null);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly current = this.drawer.transaction;
  protected readonly cls = computed(() => {
    const t = this.current();
    return t ? classify(t, this.categories.get(t.categoryId)) : null;
  });
  /** O sistema decidiu sozinho (entrada, estorno): so explica, nao edita. */
  protected readonly infoOnly = computed(() => {
    const t = this.current();
    return !!t && t.categorySource === 'AUTO';
  });
  protected readonly explanation = computed(() => {
    const cls = this.cls();
    return cls ? autoExplanation(cls) : '';
  });
  protected readonly children = computed(() => {
    const topId = this.draft()?.topId;
    return this.categories.tree().find((n) => n.category.id === topId)?.children ?? [];
  });

  protected readonly kindLabels = KIND_LABELS;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly brl = formatBrl;
  protected readonly dayMonth = formatDayMonth;

  constructor() {
    this.categories.ensureLoaded();
    // cada transacao aberta comeca um rascunho novo e busca o alcance do "sempre"
    effect((onCleanup) => {
      const t = this.current();
      if (!t) {
        return;
      }
      untracked(() => this.startDraft(t));
      if (t.counterpartyKey) {
        const sub = this.api.ruleScope(t.id).subscribe((r) => this.scopeCount.set(r.count));
        onCleanup(() => sub.unsubscribe());
      }
    });
  }

  protected close(): void {
    if (this.current()) {
      this.drawer.close();
    }
  }

  private startDraft(t: Transaction): void {
    const category = this.categories.get(t.categoryId);
    this.draft.set({
      topId: category ? (category.parentId ?? category.id) : null,
      categoryId: t.categoryId,
      extraordinary: t.extraordinary,
      scope: 'only',
      name: t.name,
    });
    this.error.set(null);
    this.scopeCount.set(null);
  }

  protected pickTop(id: number): void {
    this.patch({ topId: id, categoryId: id });
  }

  protected patch(change: Partial<Draft>): void {
    const d = this.draft();
    if (d) {
      this.draft.set({ ...d, ...change });
    }
  }

  /** O nome a gravar: vazio quando o campo esta vazio ou igual ao favorecido do extrato. */
  private titleOf(t: Transaction, d: Draft): string {
    const name = d.name.trim();
    return name === t.originalName ? '' : name;
  }

  private titleChanged(t: Transaction, d: Draft): boolean {
    return this.titleOf(t, d) !== (t.title ?? '');
  }

  /**
   * A categoria mudou? Salvar sem mudar nada nao pode virar "so esta" (MANUAL) numa
   * transacao que segue a regra.
   */
  private categoryChanged(t: Transaction, d: Draft): boolean {
    return (
      !this.infoOnly() &&
      d.categoryId !== null &&
      (d.categoryId !== t.categoryId || d.extraordinary !== t.extraordinary || d.scope === 'always')
    );
  }

  protected readonly canSave = computed(() => {
    const t = this.current();
    const d = this.draft();
    return !!t && !!d && (this.titleChanged(t, d) || this.categoryChanged(t, d));
  });

  /** Salva o nome (se mudou) e depois a categoria, o escopo e o extraordinario (se mudaram). */
  protected save(): void {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || this.saving() || !this.canSave()) {
      return;
    }
    const title = this.titleOf(t, d);
    const withTitle = this.titleChanged(t, d);
    const withCategory = this.categoryChanged(t, d);
    const name = title || t.originalName;
    const title$: Observable<unknown> = withTitle ? this.api.setTitle(t.id, title) : of(null);
    this.saving.set(true);

    if (!withCategory) {
      title$.subscribe({
        next: () => this.done(title ? `Nome salvo: ${title}` : `Nome removido: ${t.originalName}`, 'Só esta transação.'),
        error: (e: HttpErrorResponse) => this.fail(e),
      });
      return;
    }

    const always = d.scope === 'always';
    const categoryId = d.categoryId as number;
    title$
      .pipe(switchMap(() => this.api.recategorize(t.id, { categoryId, extraordinary: d.extraordinary, updateRule: always })))
      .subscribe({
        next: (r) => {
          const label = this.categories.label(categoryId);
          if (always) {
            const updated = r.changed === 1 ? '1 transação atualizada.' : `${r.changed} transações atualizadas.`;
            this.done(`Regra corrigida: ${t.originalName} → ${label}`, updated);
          } else {
            this.done(`${name} → ${label}`, 'Só esta transação.');
          }
        },
        error: (e: HttpErrorResponse) => this.fail(e),
      });
  }

  private done(text: string, detail: string): void {
    this.toast.show(text, detail);
    this.saving.set(false);
    this.close();
    this.overview.refresh();
  }

  private fail(e: HttpErrorResponse): void {
    this.saving.set(false);
    this.error.set(e.error?.message ?? 'Não foi possível salvar.');
  }
}
