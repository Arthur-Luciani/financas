import { Injectable, signal } from '@angular/core';

import { RuleEntry, RuleSuggestion } from '../api/types';
import { RuleForm } from './rule-form';

/** A regra a definir: a transação de onde ela parte e, opcionalmente, a sugestão ou a categoria com que abre. */
export interface RuleDialogRequest {
  /** a transação de onde a regra parte; nulo = sem transação (a página Regras, o painel do favorecido) */
  transactionId: number | null;
  /** sem transação: a regra existente que se edita; nulo com {@link form} = uma regra nova */
  entry: RuleEntry | null;
  /** sem transação: o formulário com que uma regra nova abre (a semente: o favorecido, ou vazio) */
  form: RuleForm | null;
  /** sem transação: quem abriu recarrega a lista depois de gravar ou de desfazer */
  reload: (() => void) | null;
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
  /** a última gravação: a transação de origem e a alteração, para o Z da revisão desfazer */
  lastSaved: { transactionId: number; changeSetId: number | null } | null = null;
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
      entry: null,
      form: null,
      reload: null,
      suggestion: options.suggestion ?? null,
      accountId: options.accountId ?? null,
      review: options.review ?? false,
    });
  }

  /**
   * Abre o diálogo sem transação: edita a regra `entry`, ou cria uma nova com o formulário `form` (vazio, ou a
   * semente do favorecido). O card grava sozinho (modo autônomo); `reload` recarrega a lista de quem abriu.
   */
  openRule(options: { entry?: RuleEntry | null; form?: RuleForm | null; reload?: (() => void) | null; origin?: HTMLElement | null }): void {
    if (this.request() === null && typeof document !== 'undefined') {
      this.origin = options.origin ?? (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    }
    this.request.set({
      transactionId: null,
      entry: options.entry ?? null,
      form: options.form ?? null,
      reload: options.reload ?? null,
      suggestion: null,
      accountId: null,
      review: false,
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
