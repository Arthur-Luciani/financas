import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { Cycle } from '../api/types';
import { learnedSentence } from '../transaction/learned';
import { AccountStore } from './account-store';
import { cycleView } from './cycle';

/**
 * O ciclo da última sincronização no topo do Início (ADR-0027, itens 1 e 3): a frase, os capítulos 1 a 4
 * (o 3 destacado, com "Revisar agora", quando falta algo) e o que o Cofre aprendeu nesta semana.
 */
@Component({
  selector: 'app-cycle-block',
  imports: [RouterLink],
  templateUrl: './cycle-block.html',
  styleUrl: './cycle-block.css',
})
export class CycleBlock {
  private readonly accounts = inject(AccountStore);

  readonly cycle = input.required<Cycle>();
  /** o mês que ficou completo ("agosto"), quando não há nada para revisar */
  readonly completeMonth = input<string | null>(null);

  protected readonly view = computed(() => cycleView(this.cycle(), new Date(), this.completeMonth()));

  protected readonly learned = computed(() =>
    this.cycle().learned.map((item) => learnedSentence(item, (id) => this.accounts.label(id) || 'Sem categoria')),
  );

  constructor() {
    this.accounts.ensureLoaded();
  }
}
