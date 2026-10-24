import { Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { Observable } from 'rxjs';

import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { RuleEntry } from '../api/types';
import { maskAmounts } from '../shared/format';
import { Column, ColumnHead } from '../shared/ui/column-head';
import { Tag } from '../shared/ui/tag';
import { RuleEditor, PayeeOption, RuleSaved, ruleMonth } from './rule-editor';
import { IDLE_MONTHS, RuleForm, formOf, isIdle, moveInGroup, ruleSentence, stampShort } from './rule-form';

/**
 * Uma lista de regras em ordem (ADR-0012, item 6): cada uma lida como frase (QUANDO … ENTÃO …), com
 * quantas transações a seguem, o último mês e desde quando vale, "sem uso" na ligada que ninguém segue, subir e descer,
 * ligar e desligar, e o editor embaixo da linha aberta. Pode ser a lista inteira (Todas as regras) ou um
 * pedaço dela (as de um favorecido, as gerais): subir e descer trocam a regra de lugar com a vizinha da
 * lista, e a ordem global que vai para a API muda só nisso.
 */
@Component({
  selector: 'app-rule-list',
  imports: [ColumnHead, Tag, RuleEditor],
  templateUrl: './rule-list.html',
  styleUrl: './rule-list.css',
  // o editor alinha com o texto da regra, depois da posição quando ela aparece
  host: { '[style.--rule-editor-indent]': "positions() ? '50px' : '10px'" },
})
export class RuleList {
  private readonly api = inject(ClassificationApi);

  /** as regras mostradas, na ordem em que valem */
  readonly rules = input.required<RuleEntry[]>();
  /** o grupo inteiro em que subir e descer trocam de lugar, quando `rules` é só uma página dele */
  readonly group = input<RuleEntry[] | null>(null);
  /** a ordem global (os ids de todas as regras) */
  readonly order = input.required<number[]>();
  readonly payees = input<PayeeOption[]>([]);
  /** mostra a posição de cada uma na ordem global */
  readonly positions = input(false);
  /** subir e descer valem nesta lista */
  readonly reorderable = input(true);
  /** o formulário de uma regra nova, aberta no topo; quem abre põe, a lista tira ao salvar ou cancelar */
  readonly draft = model<RuleForm | null>(null);
  readonly saved = output<RuleSaved>();

  /** a regra aberta e o formulário com que ela abriu */
  protected readonly open = signal<number | null>(null);
  protected readonly openForm = signal<RuleForm | null>(null);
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

  /** uma regra aberta no editor, ou uma nova: o resto da lista espera, para não descartar a edição */
  readonly editing = computed(() => this.open() !== null || this.draft() !== null);
  protected readonly columns = computed<Column[]>(() => [
    ...(this.positions() ? [{ label: '' }] : []),
    { label: 'Regra' },
    { label: 'Transações' },
    { label: '' },
  ]);
  protected readonly canAct = computed(() => !this.editing() && !this.busy());
  protected readonly canReorder = computed(() => this.reorderable() && this.canAct());
  /** a posição de cada regra na ordem global */
  private readonly positionOf = computed(() => new Map(this.order().map((id, i) => [id, i + 1])));

  constructor() {
    // uma regra nova aberta fecha a que estava aberta
    effect(() => {
      if (this.draft() !== null) untracked(() => this.closeOpen());
    });
  }

  private readonly groupIds = computed(() => (this.group() ?? this.rules()).map((r) => r.rule.id));

  protected isFirst(e: RuleEntry): boolean {
    return this.groupIds()[0] === e.rule.id;
  }

  protected isLast(e: RuleEntry): boolean {
    return this.groupIds().at(-1) === e.rule.id;
  }

  protected position(e: RuleEntry): number {
    return this.positionOf().get(e.rule.id) ?? 0;
  }

  protected toggleOpen(e: RuleEntry): void {
    if (this.open() === e.rule.id) {
      this.closeOpen();
      return;
    }
    this.draft.set(null);
    this.open.set(e.rule.id);
    this.openForm.set(formOf(e.rule));
    this.error.set(null);
  }

  protected closeOpen(): void {
    this.open.set(null);
    this.openForm.set(null);
  }

  protected done(saved: RuleSaved): void {
    this.closeOpen();
    this.draft.set(null);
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
    const ids = moveInGroup(this.order(), this.groupIds(), e.rule.id, delta);
    if (ids) this.run(this.api.orderRules(ids), delta < 0 ? 'Regra subiu' : 'Regra desceu');
  }

  private run(action: Observable<{ batchId: number | null }>, text: string): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.busy.set(false);
        this.done({ text, batchId: r.batchId });
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
      },
    });
  }
}
