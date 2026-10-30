import { Component, DestroyRef, ElementRef, Injectable, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { Observable, Subscription, forkJoin, tap } from 'rxjs';

import { AccountStore } from '../account/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { LedgerApi } from '../api/ledger-api';
import { Correction, Entry, Preview, Resolution, Rule, RuleDraft, RuleSuggestion, Transaction } from '../api/types';
import { UndoService } from '../history/undo';
import { channelLabel, counterAccountId, facts } from '../ledger/transactions';
import { OverviewStore } from '../overview/overview-store';
import { formatDayMonth, formatMoneyRaw } from '../shared/format';
import { Money } from '../shared/ui/money';
import { payeeName, reportedName } from '../transaction/correction';
import { saveNotice } from '../transaction/learned';
import { PayeeOption, RuleDraftChange, RuleEditor, payeeOptionsOf } from './rule-editor';
import { RuleForm, emptyForm, formOf } from './rule-form';

/** A regra a definir: a transação de onde ela parte e, opcionalmente, a sugestão ou a categoria com que abre. */
export interface RuleDialogRequest {
  transactionId: number;
  /** a sugestão de regra aceita ("Criar regra" da revisão); sem ela, a semente é a transação */
  suggestion: RuleSuggestion | null;
  /** a categoria do primeiro palpite, quando há */
  accountId: number | null;
  /** aberto pela revisão: salvar decide pela revisão, que marca a transação e as que saem junto como revisadas */
  review: boolean;
}

/** Abre o diálogo de regra de qualquer tela (a revisão, a sidebar da transação). */
@Injectable({ providedIn: 'root' })
export class RuleDialogStore {
  readonly request = signal<RuleDialogRequest | null>(null);
  /** conta as gravações, para quem abriu o diálogo recarregar (a revisão) */
  readonly saved = signal(0);
  /** a última gravação: a transação de origem e o lote, para o Z da revisão desfazer */
  lastSaved: { transactionId: number; batchId: number | null } | null = null;
  /** de onde o diálogo foi aberto, para devolver o foco ao fechar */
  private origin: HTMLElement | null = null;

  /** @param origin o controle que devolve o foco ao fechar; sem ele, o que tinha o foco */
  open(
    transactionId: number,
    options: { suggestion?: RuleSuggestion | null; accountId?: number | null; origin?: HTMLElement | null; review?: boolean } = {},
  ): void {
    if (this.request() === null && typeof document !== 'undefined') {
      this.origin = options.origin ?? (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    }
    this.request.set({
      transactionId,
      suggestion: options.suggestion ?? null,
      accountId: options.accountId ?? null,
      review: options.review ?? false,
    });
  }

  close(): void {
    this.request.set(null);
    const origin = this.origin;
    this.origin = null;
    if (origin?.isConnected) {
      origin.focus();
    }
  }
}

/** A transação de onde a regra parte, com o que o diálogo precisa dela. */
export interface RuleOrigin {
  transaction: Transaction;
  resolution: Resolution;
  /** a regra que a transação já segue; a correção a edita em vez de criar outra */
  rule: Rule | null;
}

function factOf(o: RuleOrigin): Entry | undefined {
  return facts(o.transaction)[0];
}

/** O sentido da transação, o das categorias que o card oferece. */
function directionOf(o: RuleOrigin): 'IN' | 'OUT' {
  return (factOf(o)?.amount ?? 0) < 0 ? 'OUT' : 'IN';
}

/**
 * O card com que o diálogo abre: a regra da sugestão, a regra que a transação já segue, a sugestão do
 * favorecido (sem regra: o favorecido e o sentido da transação, sem valor nem meio) ou a semente da própria
 * transação (favorecido, valor e meio dela, no sentido dela; a categoria do primeiro palpite).
 */
export function seedOf(o: RuleOrigin, suggestion: RuleSuggestion | null, accountId: number | null): RuleForm {
  const base = emptyForm();
  const t = o.transaction;
  const command = suggestion?.command;
  const r = command?.rule;
  if (r) {
    const min = r.amountMin ?? null;
    const max = r.amountMax ?? null;
    const partial = r.counterpartyOp === 'CONTAINS' || r.counterpartyOp === 'STARTS_WITH' || r.counterpartyOp === 'IS';
    return {
      ...base,
      payeeOp: command.payeeOfTransaction ? 'this' : (r.payeeId ?? null) !== null ? 'payee' : partial ? r.counterpartyOp! : 'any',
      payeeId: r.payeeId ?? null,
      payeeText: r.counterpartyText ?? '',
      descriptionOp: r.descriptionOp ?? 'none',
      descriptionText: r.descriptionText ?? '',
      channels: r.channels ? [...r.channels] : [],
      direction: r.direction ?? '',
      amountOp: min !== null && max !== null ? (min === max ? 'eq' : 'between') : min !== null ? 'min' : max !== null ? 'max' : 'none',
      amountA: min !== null ? formatMoneyRaw(min) : max !== null ? formatMoneyRaw(max) : '',
      amountB: max === null ? '' : formatMoneyRaw(max),
      withDay: (r.dayMin ?? null) !== null || (r.dayMax ?? null) !== null,
      dayA: r.dayMin == null ? '1' : String(r.dayMin),
      dayB: r.dayMax == null ? '31' : String(r.dayMax),
      accountId: r.accountId ?? null,
      document: r.document ?? '',
      title: command.title ?? '',
      counterAccountId: command.accountId ?? null,
      extraordinary: !!command.extraordinary,
    };
  }
  if (o.rule) {
    return formOf(o.rule);
  }
  const payee = {
    payeeOp: o.resolution.payeeId !== null ? ('payee' as const) : reportedName(o) !== null ? ('this' as const) : ('any' as const),
    payeeId: o.resolution.payeeId,
    direction: directionOf(o),
  };
  if (command) {
    // a sugestão do favorecido (sem regra): a frase fala só dele, então sem o valor nem o meio da transação
    return {
      ...base,
      ...payee,
      title: command.title ?? '',
      counterAccountId: command.accountId ?? accountId ?? counterAccountId(t),
      extraordinary: !!command.extraordinary,
    };
  }
  const fact = factOf(o);
  const channel = fact?.channel ?? null;
  const amount = fact?.amount ?? 0;
  const value = formatMoneyRaw(Math.abs(amount));
  return {
    ...base,
    ...payee,
    channels: channel ? [channel] : [],
    amountOp: amount === 0 ? 'none' : 'eq',
    amountA: value,
    amountB: value,
    counterAccountId: accountId ?? counterAccountId(t),
    extraordinary: t.extraordinary,
  };
}

/** A correção que grava (ou previsualiza) o que o card devolveu: a regra só com as condições e o resto à parte. */
export function correctionOf(change: Pick<RuleDraftChange, 'rule' | 'payeeOfTransaction'> & Partial<RuleDraftChange>): Correction {
  const { title, counterAccountId, extraordinary } = change.rule;
  const rule: RuleDraft = { ...change.rule, id: null, enabled: null, title: null, counterAccountId: null, extraordinary: null };
  return {
    scope: 'RULE',
    rule,
    payeeOfTransaction: change.payeeOfTransaction,
    accountId: counterAccountId ?? null,
    title: title ?? '',
    extraordinary: extraordinary ?? false,
    adopt: change.adopt ?? [],
    aboveRuleId: change.aboveRuleId ?? null,
  };
}

/**
 * O diálogo de regra (ADR-0038): o card de regra no modo embutido, por cima da tela, para a regra que
 * parte de uma transação. Mostra a transação de origem e o que veio do banco, a prévia é a da correção
 * dela, e Salvar grava uma correção só, com escopo de regra (um lote, que o aviso desfaz). Modal: Tab
 * fica nele, Esc fecha e devolve o foco, Ctrl+Enter salva; no celular ocupa a tela, com Salvar e Cancelar
 * fixos embaixo. Montado uma vez na casca do app.
 */
@Component({
  selector: 'app-rule-dialog',
  imports: [RuleEditor, Money],
  templateUrl: './rule-dialog.html',
  styleUrl: './rule-dialog.css',
  host: { '(document:keydown)': 'onKeydown($event)' },
})
export class RuleDialog {
  private readonly classification = inject(ClassificationApi);
  private readonly ledger = inject(LedgerApi);
  private readonly undoService = inject(UndoService);
  private readonly overview = inject(OverviewStore);
  protected readonly store = inject(RuleDialogStore);
  protected readonly accounts = inject(AccountStore);

  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');

  protected readonly origin = signal<RuleOrigin | null>(null);
  protected readonly seed = signal<RuleForm | null>(null);
  protected readonly payees = signal<PayeeOption[]>([]);
  /** o último rascunho válido do card; null enquanto a regra está incompleta */
  protected readonly draft = signal<RuleDraftChange | null>(null);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly phone = signal(false);
  /** a última prévia que o card pediu, para o aviso contar o que mudou junto */
  private lastPreview: Preview | null = null;

  protected readonly dayMonth = formatDayMonth;
  protected readonly channelLabel = channelLabel;
  protected readonly fact = computed(() => {
    const o = this.origin();
    return o ? (factOf(o) ?? null) : null;
  });
  protected readonly reported = computed(() => {
    const o = this.origin();
    return o ? (reportedName(o) ?? this.fact()?.description ?? 'sem nome') : '';
  });
  /** a transação tem um nome para o título ("Regra de …") */
  protected readonly named = computed(() => {
    const o = this.origin();
    return !!o && (reportedName(o) ?? this.fact()?.description) != null;
  });
  /** a regra que a transação já segue: salvar a edita */
  protected readonly editing = computed(() => this.origin()?.rule ?? null);
  protected readonly canSave = computed(() => this.draft() !== null && !this.saving());

  /** a prévia da correção da transação de origem, que o card pede enquanto se digita */
  protected readonly preview = (
    rule: RuleDraft,
    options: { payeeOfTransaction: boolean; aboveRuleId: number | null },
  ): Observable<Preview> =>
    this.classification
      .previewCorrection(
        this.store.request()!.transactionId,
        correctionOf({ rule, payeeOfTransaction: options.payeeOfTransaction, aboveRuleId: options.aboveRuleId }),
      )
      .pipe(tap((p) => (this.lastPreview = p)));

  constructor() {
    this.accounts.ensureLoaded();
    if (typeof window.matchMedia === 'function') {
      const query = window.matchMedia('(max-width: 760px)');
      this.phone.set(query.matches);
      const onChange = (e: MediaQueryListEvent): void => this.phone.set(e.matches);
      query.addEventListener('change', onChange);
      inject(DestroyRef).onDestroy(() => query.removeEventListener('change', onChange));
    }
    effect((onCleanup) => {
      const request = this.store.request();
      untracked(() => this.reset());
      if (request === null) {
        return;
      }
      const subs = new Subscription();
      subs.add(
        forkJoin({
          transaction: this.ledger.transaction(request.transactionId),
          resolution: this.classification.resolution(request.transactionId),
          rules: this.classification.rules(),
          payees: this.classification.payees(),
        }).subscribe({
          next: ({ transaction, resolution, rules, payees }) => {
            const rule = rules.find((r) => r.rule.id === resolution.followedRuleId)?.rule ?? null;
            const origin: RuleOrigin = { transaction, resolution, rule };
            this.payees.set(payeeOptionsOf(payees));
            this.origin.set(origin);
            this.seed.set(seedOf(origin, request.suggestion, request.accountId));
          },
          error: (e) => this.error.set(apiMessage(e)),
        }),
      );
      onCleanup(() => subs.unsubscribe());
    });
    // o foco vai para o diálogo ao abrir (o card leva à primeira condição quando monta)
    effect(() => {
      if (this.store.request() !== null) {
        untracked(() => queueMicrotask(() => this.panel()?.nativeElement.focus()));
      }
    });
  }

  private reset(): void {
    this.origin.set(null);
    this.seed.set(null);
    this.draft.set(null);
    this.error.set(null);
    this.saving.set(false);
    this.lastPreview = null;
  }

  /** Só o clique no véu fecha, não o que começa no diálogo. */
  protected onVeil(event: MouseEvent): void {
    if (event.target === event.currentTarget) {
      this.cancel();
    }
  }

  protected cancel(): void {
    // gravando, fechar deixaria a resposta fechar o diálogo de outra transação
    if (this.store.request() !== null && !this.saving()) {
      this.store.close();
    }
  }

  /** Grava a correção de regra da transação de origem: um lote, com o aviso que o desfaz. */
  protected save(): void {
    const o = this.origin();
    const change = this.draft();
    if (!o || !change || this.saving()) {
      return;
    }
    const correction = correctionOf(change);
    const id = o.transaction.id;
    // as outras que mudam junto, como o aviso conta ("Mudei também 3 que já estavam aqui")
    const others = new Set([...(this.lastPreview?.changes.map((c) => c.transactionId) ?? []), ...change.adopt]);
    others.delete(id);
    this.saving.set(true);
    this.error.set(null);
    // sem categoria a regra só dá nome: a transação segue pendente, e a revisão decide uma categoria
    const saving =
      this.store.request()?.review && correction.accountId != null
        ? this.classification.classify(id, correction)
        : this.classification.correct(id, correction);
    saving.subscribe({
      next: (r) => {
        const account = correction.accountId == null ? null : this.accounts.label(correction.accountId);
        const notice = saveNotice({ kind: 'rule', correction, note: null }, payeeName(o), reportedName(o), account, others.size);
        this.undoService.offer(notice.text, notice.detail, r.batchId);
        this.store.lastSaved = { transactionId: id, batchId: r.batchId };
        this.store.saved.update((n) => n + 1);
        this.saving.set(false);
        this.store.close();
        this.overview.refresh();
      },
      error: (e) => {
        this.saving.set(false);
        this.error.set(apiMessage(e));
      },
    });
  }

  /** Esc fecha; Ctrl+Enter salva (quando o card não tratou antes); Tab fica dentro do diálogo. */
  protected onKeydown(event: KeyboardEvent): void {
    // no documento, para o Esc e o Ctrl+Enter valerem também com o foco solto (depois de escolher a categoria)
    if (this.store.request() === null || event.defaultPrevented) {
      return;
    }
    if (event.key === 'Escape') {
      event.preventDefault();
      this.cancel();
    } else if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
      event.preventDefault();
      this.save();
    } else if (event.key === 'Tab') {
      this.keepFocus(event);
    }
  }

  private keepFocus(event: KeyboardEvent): void {
    const root = this.panel()?.nativeElement;
    if (!root) {
      return;
    }
    const items = [...root.querySelectorAll<HTMLElement>('button, input, select, textarea, [tabindex]:not([tabindex="-1"])')].filter(
      (el) => !(el as HTMLButtonElement).disabled && el.offsetParent !== null,
    );
    if (items.length === 0) {
      return;
    }
    const first = items[0];
    const last = items[items.length - 1];
    const active = document.activeElement;
    if (!root.contains(active)) {
      event.preventDefault();
      (event.shiftKey ? last : first).focus();
    } else if (event.shiftKey && (active === first || active === root)) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && active === last) {
      event.preventDefault();
      first.focus();
    }
  }
}
