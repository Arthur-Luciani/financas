import { NgTemplateOutlet } from '@angular/common';
import { Component, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, map, of, switchMap } from 'rxjs';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, formatMoney, parseMoney } from '../shared/format';
import { ToastStore } from '../shared/toast';
import { KIND_LABELS, MAX_TITLE_LENGTH, Transaction, TransactionApi } from './transaction-api';
import { CAUSE_LABELS, Decision, HistoryApi, TransactionEntry, formatDateTime } from '../history/history-api';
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
  /** so esta; sempre para o favorecido; quando for este valor (regra com condicao) */
  scope: 'only' | 'always' | 'amount';
  /** o que esta no campo Nome (comeca com o nome atual) */
  name: string;
  /** condicao da regra "quando for": faixa de valor como digitada ("55,00") */
  amountMin: string;
  amountMax: string;
  /** a regra so vale para a descricao do extrato desta transacao ("PIX ENVIADO") */
  onlyDescription: boolean;
}

/**
 * Gaveta lateral para corrigir uma transacao: nome (o titulo se edita no lugar),
 * categoria (com subcategoria ou "Geral"), escopo e extraordinario. O escopo vale para os
 * dois (ADR-0008): "so esta" (nome e categoria so desta transacao), "sempre para o
 * favorecido" (apelido e categoria padrao do cadastro) ou "quando for R$ X" (regra com
 * condicao: valor exato ou faixa, e opcionalmente a descricao do extrato), com quantas
 * transacoes cada um alcanca. A anotacao aparece so para leitura. Entradas e estornos que
 * o sistema categorizou sozinho so explicam a categoria, mas aceitam nome. Tudo cabe na
 * altura da tela, sem scroll. Montada uma vez na casca do app.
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
  /** quantas transacoes o "sempre para" alcanca (null enquanto carrega) */
  protected readonly payeeScopeCount = signal<number | null>(null);
  /** quantas a regra "quando for" alcanca, com a condicao atual (null enquanto carrega) */
  protected readonly amountScopeCount = signal<number | null>(null);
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
  protected readonly causeLabels = CAUSE_LABELS;
  protected readonly when = formatDateTime;

  private readonly history = inject(HistoryApi);
  /** O que a gaveta mostra: a correcao ou a linha do tempo da transacao (ADR-0010). */
  protected readonly view = signal<'edit' | 'history'>('edit');
  /** A linha do tempo (null enquanto carrega). */
  protected readonly entries = signal<TransactionEntry[] | null>(null);

  protected openHistory(): void {
    const t = this.current();
    if (!t) {
      return;
    }
    this.view.set('history');
    this.entries.set(null);
    this.history.ofTransaction(t.id).subscribe((list) => this.entries.set(list));
  }

  /** O que mudou numa linha do tempo: "Mercado → Lazer", "nome: Futebol", ... */
  protected changesOf(e: TransactionEntry): string[] {
    const b: Decision = e.before;
    const a: Decision = e.after;
    const out: string[] = [];
    if (b.categoryId !== a.categoryId) {
      out.push(`${this.categories.label(b.categoryId)} → ${this.categories.label(a.categoryId)}`);
    } else if (b.source !== a.source && a.source) {
      out.push(`passa a seguir ${a.source === 'RULE' ? 'o cadastro' : a.source === 'MANUAL' ? 'a escolha manual' : 'o sistema'}`);
    }
    if (b.title !== a.title) {
      out.push(a.title ? `nome: ${a.title}` : 'nome removido');
    }
    if (b.extraordinary !== a.extraordinary) {
      out.push(a.extraordinary ? 'marcada como extraordinária' : 'deixa de ser extraordinária');
    }
    if (b.note !== a.note) {
      out.push(a.note ? `anotação: ${a.note}` : 'anotação removida');
    }
    return out;
  }

  /** A condicao da regra "quando for", ja entendida; null se a tela nao esta nela. */
  private readonly condition = computed(() => {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || d.scope !== 'amount') {
      return null;
    }
    return {
      amountMin: parseMoney(d.amountMin),
      amountMax: parseMoney(d.amountMax),
      description: d.onlyDescription ? t.description : null,
    };
  });

  /** O que ha de errado na condicao digitada; null se esta boa. */
  protected readonly conditionError = computed(() => {
    const t = this.current();
    const c = this.condition();
    if (!t || !c) {
      return null;
    }
    if (Number.isNaN(c.amountMin) || Number.isNaN(c.amountMax)) {
      return 'Não entendi o valor. Use algo como 55 ou 1.234,50.';
    }
    if (c.amountMin !== null && c.amountMax !== null && c.amountMin > c.amountMax) {
      return 'O primeiro valor é maior que o segundo.';
    }
    const value = Math.abs(t.amount);
    if ((c.amountMin !== null && value < c.amountMin) || (c.amountMax !== null && value > c.amountMax)) {
      return `A faixa não inclui esta transação (${formatBrl(value)}).`;
    }
    return null;
  });

  constructor() {
    this.categories.ensureLoaded();
    // cada transacao aberta comeca um rascunho novo e busca o alcance do "sempre para"
    effect((onCleanup) => {
      const t = this.current();
      if (!t) {
        return;
      }
      untracked(() => this.startDraft(t));
      if (t.counterpartyKey) {
        const sub = this.api.ruleScope(t.id).subscribe((r) => this.payeeScopeCount.set(r.count));
        onCleanup(() => sub.unsubscribe());
      }
    });
    // o alcance da regra "quando for" acompanha a condicao digitada
    effect((onCleanup) => {
      const t = this.current();
      const c = this.condition();
      this.amountScopeCount.set(null);
      if (!t || !c || this.conditionError()) {
        return;
      }
      const sub = this.api.ruleScope(t.id, c).subscribe((r) => this.amountScopeCount.set(r.count));
      onCleanup(() => sub.unsubscribe());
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
      amountMin: formatMoney(t.amount),
      amountMax: formatMoney(t.amount),
      onlyDescription: false,
    });
    this.error.set(null);
    this.payeeScopeCount.set(null);
    this.view.set('edit');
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

  /** O nome que a regra "quando for" daria: o digitado ou o nome proprio que ja tinha. */
  private ruleTitle(t: Transaction, d: Draft): string | null {
    if (this.nameChanged()) {
      return d.name.trim() || null;
    }
    return t.nameSource === 'MANUAL' ? t.title : null;
  }

  protected readonly canSave = computed(() => {
    const t = this.current();
    const d = this.draft();
    if (!t || !d) {
      return false;
    }
    if (d.scope === 'amount' && t.counterpartyKey) {
      const category = this.infoOnly() ? null : d.categoryId;
      return !this.conditionError() && (this.ruleTitle(t, d) !== null || category !== null);
    }
    return this.nameChanged() || this.categoryChanged(t, d);
  });

  /**
   * Salva conforme o escopo: "quando for" cria a regra (nome e categoria de uma vez); os
   * outros salvam o nome (se mudou; com "sempre para", vira o apelido) e depois a
   * categoria, o escopo e o extraordinario (se mudaram).
   */
  protected save(): void {
    const t = this.current();
    const d = this.draft();
    if (!t || !d || this.saving() || !this.canSave()) {
      return;
    }
    if (d.scope === 'amount' && t.counterpartyKey) {
      this.saveRule(t, d);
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
            this.done(`Sempre: ${shown} → ${label}`, this.changedText(changed));
          } else {
            this.done(`${shown} → ${label}`, 'Só esta transação.');
          }
        },
        error: (e: HttpErrorResponse) => this.fail(e),
      });
  }

  private saveRule(t: Transaction, d: Draft): void {
    const c = this.condition();
    if (!c) {
      return;
    }
    const title = this.ruleTitle(t, d);
    const categoryId = this.infoOnly() ? null : d.categoryId;
    this.saving.set(true);
    this.api
      .addRule(t.id, {
        amountMin: c.amountMin,
        amountMax: c.amountMax,
        description: c.description,
        title,
        categoryId,
        extraordinary: d.extraordinary,
      })
      .subscribe({
        next: (r) => {
          const what = [title, categoryId === null ? null : this.categories.label(categoryId)].filter(Boolean).join(' · ');
          this.done(`Regra: ${t.payeeName} ${this.describeCondition(c)} → ${what}`, this.changedText(r.changed));
        },
        error: (e: HttpErrorResponse) => this.fail(e),
      });
  }

  /** "de R$ 55,00", "de R$ 3.500,00 a R$ 4.500,00", "a partir de R$ 100,00". */
  private describeCondition(c: { amountMin: number | null; amountMax: number | null }): string {
    if (c.amountMin !== null && c.amountMax !== null) {
      return c.amountMin === c.amountMax ? `de ${formatBrl(c.amountMin)}` : `de ${formatBrl(c.amountMin)} a ${formatBrl(c.amountMax)}`;
    }
    if (c.amountMin !== null) {
      return `a partir de ${formatBrl(c.amountMin)}`;
    }
    return c.amountMax !== null ? `até ${formatBrl(c.amountMax)}` : '';
  }

  private changedText(changed: number): string {
    return changed === 1 ? '1 transação atualizada.' : `${changed} transações atualizadas.`;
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
