import { NgTemplateOutlet } from '@angular/common';
import { Component, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, map, of, switchMap } from 'rxjs';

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
 * Gaveta lateral para corrigir uma transacao: nome (o titulo se edita no lugar),
 * categoria (com subcategoria ou "Geral"), escopo e extraordinario. O escopo vale para os
 * dois: "so esta" (nome e categoria so desta transacao) ou "sempre para o favorecido"
 * (apelido e categoria padrao do cadastro, com quantas transacoes alcanca; ADR-0008). A
 * anotacao aparece so para leitura. Entradas e estornos que o sistema categorizou sozinho
 * so explicam a categoria, mas aceitam nome. Tudo cabe na altura da tela, sem scroll.
 * Montada uma vez na casca do app.
 */
@Component({
  selector: 'app-transaction-drawer',
  imports: [NgTemplateOutlet],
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

  /** O campo Nome mudou? */
  protected readonly nameChanged = computed(() => {
    const t = this.current();
    const d = this.draft();
    return !!t && !!d && d.name.trim() !== t.name;
  });

  /**
   * A categoria mudou? Salvar sem mudar nada nao pode virar "so esta" (MANUAL) numa
   * transacao que segue o cadastro.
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
    return !!t && !!d && (this.nameChanged() || this.categoryChanged(t, d));
  });

  /**
   * Salva o nome (se mudou) e depois a categoria, o escopo e o extraordinario (se
   * mudaram). Com "sempre para", o nome vira o apelido do favorecido.
   */
  protected save(): void {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || this.saving() || !this.canSave()) {
      return;
    }
    const always = d.scope === 'always' && !!t.counterpartyKey;
    const name = d.name.trim();
    const withName = this.nameChanged();
    const withCategory = this.categoryChanged(t, d);
    const name$: Observable<Transaction | null> = withName
      ? this.api.rename(t.id, name, always ? 'PAYEE' : 'ONLY_THIS')
      : of(null);
    this.saving.set(true);

    if (!withCategory) {
      name$.subscribe({
        next: (renamed) => {
          const shown = renamed?.name ?? t.name;
          if (always) {
            this.done(name ? `Apelido salvo: ${shown}` : `Apelido removido: ${t.originalName}`, 'Vale para todas as transações do favorecido.');
          } else {
            this.done(name ? `Nome salvo: ${shown}` : `Nome removido: ${shown}`, 'Só esta transação.');
          }
        },
        error: (e: HttpErrorResponse) => this.fail(e),
      });
      return;
    }

    const categoryId = d.categoryId as number;
    name$
      .pipe(switchMap((renamed) =>
        this.api.recategorize(t.id, { categoryId, extraordinary: d.extraordinary, updateRule: always }).pipe(
          map((r) => ({ changed: r.changed, shown: renamed?.name ?? t.name })),
        ),
      ))
      .subscribe({
        next: ({ changed, shown }) => {
          const label = this.categories.label(categoryId);
          if (always) {
            const updated = changed === 1 ? '1 transação atualizada.' : `${changed} transações atualizadas.`;
            this.done(`Sempre: ${shown} → ${label}`, updated);
          } else {
            this.done(`${shown} → ${label}`, 'Só esta transação.');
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
