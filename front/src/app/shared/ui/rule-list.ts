import { Component, computed, inject, input, output, signal } from '@angular/core';
import { Observable } from 'rxjs';

import { ClassificationApi } from '../../api/classification-api';
import { apiMessage } from '../../api/errors';
import { RuleEntry } from '../../api/types';
import { maskAmounts } from '../format';
import { Column, ColumnHead } from './column-head';
import { Tag } from './tag';
import { IDLE_MONTHS, RuleSaved, isIdle, ruleMonth, ruleSentence, stampShort } from '../rule-form';

/**
 * Uma lista de regras em ordem (ADR-0012, item 6): cada uma lida como frase (QUANDO … ENTÃO …), com
 * quantas transações a seguem, o último mês e desde quando vale, "sem uso" na ligada que ninguém segue, subir e descer,
 * ligar e desligar; clicar na frase pede o diálogo de regra (ADR-0046, item 6), que quem hospeda a lista abre. Pode ser a lista inteira (Todas as regras) ou um
 * pedaço dela (as de um favorecido, as gerais): subir e descer trocam a regra de lugar com a vizinha da
 * lista, e a ordem global que vai para a API muda só nisso.
 */
@Component({
  selector: 'app-rule-list',
  imports: [ColumnHead, Tag],
  templateUrl: './rule-list.html',
  styleUrl: './rule-list.css',
})
export class RuleList {
  private readonly api = inject(ClassificationApi);

  /** as regras mostradas, na ordem em que valem */
  readonly rules = input.required<RuleEntry[]>();
  /** onde subir e descer procuram a vizinha: entre todas, entre as do favorecido ou entre as gerais */
  readonly scope = input<'ALL' | 'PAYEE' | 'GENERAL'>('PAYEE');
  /** quantas regras há no escopo `ALL`, para saber qual é a última */
  readonly total = input(0);
  /** há regras do grupo que esta lista não mostra (as gerais passam das primeiras): a última mostrada não é a última */
  readonly more = input(false);
  /** mostra a posição de cada uma na ordem global */
  readonly positions = input(false);
  /** subir e descer valem nesta lista */
  readonly reorderable = input(true);
  readonly saved = output<RuleSaved>();
  /** clicou na frase de uma regra: quem hospeda a lista abre o diálogo de regra */
  readonly edit = output<RuleEntry>();

  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly mask = maskAmounts;
  protected readonly ruleSentence = ruleSentence;
  protected readonly month = ruleMonth;
  /** desde quando vale: "mudou em 05/10/26", senão "desde 01/10/26" (ADR-0033, item 3) */
  protected readonly stamp = (e: RuleEntry): string => stampShort(e.rule);
  private readonly today = new Date();
  protected readonly idle = (e: RuleEntry): boolean => isIdle(e, this.today);
  protected readonly idleMonths = IDLE_MONTHS;

  protected readonly columns = computed<Column[]>(() => [
    ...(this.positions() ? [{ label: '' }] : []),
    { label: 'Regra' },
    { label: 'Transações' },
    { label: '' },
  ]);
  protected readonly canAct = computed(() => !this.busy());
  protected readonly canReorder = computed(() => this.reorderable() && this.canAct());
  private readonly groupIds = computed(() => this.rules().map((r) => r.rule.id));

  protected isFirst(e: RuleEntry): boolean {
    return this.scope() === 'ALL' ? e.position === 1 : this.groupIds()[0] === e.rule.id;
  }

  protected isLast(e: RuleEntry): boolean {
    if (this.scope() === 'ALL') return e.position === this.total();
    return !this.more() && this.groupIds().at(-1) === e.rule.id;
  }

  protected position(e: RuleEntry): number {
    return e.position;
  }

  protected done(saved: RuleSaved): void {
    this.saved.emit(saved);
  }

  /** Liga ou desliga sem abrir o editor. */
  protected toggleEnabled(e: RuleEntry): void {
    if (!this.canAct()) return;
    const enabled = e.rule.enabled === false;
    this.run(this.api.updateRule(e.rule.id, { ...e.rule, enabled }), enabled ? 'Regra ligada' : 'Regra desligada');
  }

  protected move(e: RuleEntry, delta: -1 | 1): void {
    if (!this.canReorder()) return;
    this.run(this.api.moveRule(e.rule.id, delta, this.scope()), delta < 0 ? 'Regra subiu' : 'Regra desceu');
  }

  private run(action: Observable<{ changeSetId: number | null }>, text: string): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.busy.set(false);
        this.done({ text, detail: '', changeSetId: r.changeSetId });
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
      },
    });
  }
}
