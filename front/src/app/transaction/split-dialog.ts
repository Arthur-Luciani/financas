import { Component, computed, effect, untracked, inject, input, output, signal } from '@angular/core';

import { AccountStore } from '../ledger/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { LedgerApi } from '../api/ledger-api';
import { Account, SplitBillResult, Transaction } from '../api/types';
import { SplitLine, shares } from '../ledger/split';
import { counters, facts } from '../ledger/transactions';
import { comboKey } from '../shared/combobox';
import { formatBrl } from '../shared/format';
import { CategoryPicker } from '../shared/ui/category-picker';
import { Dialog } from '../shared/ui/dialog';
import { Money } from '../shared/ui/money';
import { PayeeOption, PayeePicker, payeeOptionsOf } from '../shared/ui/payee-picker';
import { normalize } from '../shared/rule-text';

/** Uma linha de devedor no formulário. */
interface Line {
  id: number;
  /** o que está escrito no campo do nome */
  name: string;
  /** as partes, como digitadas */
  parts: string;
  /** o valor à mão, em reais (null: calculado pelas partes) */
  fixed: number | null;
  /** os favorecidos ligados ao devedor */
  payeeIds: number[];
  /** a lista de nomes está aberta */
  suggesting: boolean;
}

let nextLine = 1;

/**
 * O diálogo "Dividir" (ADR-0048, item 3): reparte uma saída entre o usuário (uma categoria) e uma linha por
 * devedor, cada uma com partes ou valor à mão. A conta é de `ledger/split.ts`; gravar chama o racha e devolve o
 * resultado a quem abriu. Reabre preenchido numa transação já dividida.
 */
@Component({
  selector: 'app-split-dialog',
  imports: [Dialog, CategoryPicker, PayeePicker, Money],
  templateUrl: './split-dialog.html',
  styleUrl: './split-dialog.css',
})
export class SplitDialog {
  private readonly classification = inject(ClassificationApi);
  protected readonly accounts = inject(AccountStore);
  private readonly ledger = inject(LedgerApi);

  readonly transaction = input.required<Transaction>();
  readonly phone = input(false);
  readonly closed = output<void>();
  readonly saved = output<{ result: SplitBillResult; mine: number; debt: number; category: string }>();

  protected readonly brl = formatBrl;
  protected readonly category = signal<number | null>(null);
  protected readonly mineParts = signal('1');
  protected readonly lines = signal<Line[]>([]);
  protected readonly payees = signal<PayeeOption[]>([]);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);

  /** O total da saída, positivo. */
  protected readonly total = computed(() => Math.abs(facts(this.transaction())[0]?.amount ?? 0));

  protected readonly result = computed(() =>
    shares(
      this.total(),
      partsOf(this.mineParts()),
      this.lines().map((l): SplitLine => ({ parts: partsOf(l.parts), fixed: l.fixed })),
    ),
  );

  /** As contas a receber que já existem, para a lista de nomes. */
  private readonly known = signal<Account[]>([]);

  /** O que falta (positivo) ou sobra (negativo) para fechar; hoje só sobra, pois a parte do usuário é o resto. */
  protected readonly gap = computed(() => Math.min(this.result().mine, 0));

  protected readonly problem = computed<string | null>(() => {
    if (this.category() === null) {
      return 'Escolha a categoria da sua parte.';
    }
    const named = this.lines().filter((l) => l.name.trim() !== '');
    if (named.length === 0) {
      return 'Diga quem deve a sua parte.';
    }
    if (named.length < this.lines().length) {
      return 'Dê um nome a cada linha ou remova-a.';
    }
    const names = named.map((l) => normalize(l.name.trim()));
    if (new Set(names).size < names.length) {
      return 'Há dois devedores com o mesmo nome: junte-os numa linha só.';
    }
    if (this.gap() < 0) {
      return `Sobra ${formatBrl(-this.gap())}: os valores passam do total.`;
    }
    if (this.result().mine <= 0) {
      return 'A sua parte precisa ser maior que zero.';
    }
    if (this.result().lines.some((v) => v <= 0)) {
      return 'Cada devedor precisa de um valor maior que zero.';
    }
    return null;
  });
  protected readonly canSave = computed(() => !this.problem() && !this.saving());

  constructor() {
    this.classification.payees().subscribe({
      next: (list) => this.payees.set(payeeOptionsOf(list)),
      error: () => this.payees.set([]),
    });
    this.ledger
      .receivableAccounts()
      .subscribe({
        next: (list) => this.known.set([...list].sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))),
        error: () => this.known.set([]),
      });
    // as contas dão o nome do devedor ao reabrir uma dividida: começa quando elas chegam, uma vez
    let started = false;
    effect(() => {
      if (!started) {
        started = true;
        const owed = counters(this.transaction())
          .filter((e) => e.accountType === 'RECEIVABLE')
          .map((e) => e.accountId);
        untracked(() => this.accounts.load(owed).subscribe(() => this.start()));
      }
    });
  }

  /** Abre com a categoria atual (se despesa) e uma linha vazia; numa dividida, com as partes de hoje. */
  private start(): void {
    const t = this.transaction();
    const decided = counters(t);
    const owed = decided.filter((e) => e.accountType === 'RECEIVABLE');
    const mine = decided.find((e) => e.accountClass === 'EXPENSE');
    this.category.set(mine?.accountId ?? null);
    if (owed.length > 0) {
      this.lines.set(
        owed.map((e) => ({
          id: nextLine++,
          name: this.accounts.get(e.accountId)?.name ?? '',
          parts: '1',
          fixed: Math.abs(e.amount),
          payeeIds: [],
          suggesting: false,
        })),
      );
    } else {
      this.lines.set([this.blank()]);
    }
  }

  private blank(): Line {
    return { id: nextLine++, name: '', parts: '1', fixed: null, payeeIds: [], suggesting: false };
  }

  protected add(): void {
    this.lines.update((list) => [...list, this.blank()]);
  }

  protected remove(line: Line): void {
    this.lines.update((list) => list.filter((l) => l.id !== line.id));
  }

  protected patch(line: Line, change: Partial<Line>): void {
    this.lines.update((list) => list.map((l) => (l.id === line.id ? { ...l, ...change } : l)));
  }

  /** O valor da linha, calculado ou à mão. */
  protected valueOf(index: number): number {
    return this.result().lines[index] ?? 0;
  }

  /** Editar o valor fixa a linha; apagar o campo volta ao cálculo. O campo é reescrito com o valor que ficou. */
  protected editValue(line: Line, index: number, input: HTMLInputElement): void {
    const text = input.value.trim();
    // "1.234,50" (vírgula decimal, ponto de milhar) ou "12.50" (ponto decimal)
    const n = Number(text.includes(',') ? text.replace(/\./g, '').replace(',', '.') : text);
    this.patch(line, { fixed: text === '' || !Number.isFinite(n) || n < 0 ? null : n });
    input.value = this.valueOf(index).toFixed(2).replace('.', ',');
  }

  /** Os nomes conhecidos que combinam com o que está escrito (e ainda não estão em outra linha). */
  protected suggestions(line: Line): string[] {
    const q = normalize(line.name.trim());
    const used = new Set(
      this.lines()
        .filter((l) => l.id !== line.id)
        .map((l) => normalize(l.name.trim())),
    );
    return this.known()
      .map((a) => a.name)
      .filter((n) => !used.has(normalize(n)) && (q === '' || normalize(n).includes(q)) && normalize(n) !== q);
  }

  protected pickName(line: Line, name: string): void {
    this.patch(line, { name, suggesting: false });
  }

  protected onNameKey(e: KeyboardEvent, line: Line): void {
    const key = comboKey(e);
    if (key === 'cancel' && line.suggesting) {
      e.stopPropagation();
      this.patch(line, { suggesting: false });
    } else if (key === 'choose') {
      const first = this.suggestions(line)[0];
      if (line.suggesting && first) {
        e.preventDefault();
        this.pickName(line, first);
      }
    }
  }

  protected linkPayee(line: Line, id: number): void {
    if (!line.payeeIds.includes(id)) {
      this.patch(line, { payeeIds: [...line.payeeIds, id] });
    }
  }

  protected unlinkPayee(line: Line, id: number): void {
    this.patch(line, { payeeIds: line.payeeIds.filter((p) => p !== id) });
  }

  protected payeeName(id: number): string {
    return this.payees().find((p) => p.id === id)?.name ?? '';
  }

  protected save(): void {
    if (!this.canSave()) {
      return;
    }
    const r = this.result();
    this.saving.set(true);
    this.error.set(null);
    const debtors = this.lines().map((l, i) => {
      const existing = this.known().find((a) => normalize(a.name) === normalize(l.name.trim()));
      return {
        accountId: existing?.id ?? null,
        name: existing ? null : l.name.trim(),
        amount: r.lines[i],
        payeeIds: l.payeeIds,
      };
    });
    this.classification.splitBill(this.transaction().id, { categoryId: this.category(), mine: r.mine, debtors }).subscribe({
      next: (result) =>
        this.saved.emit({
          result,
          mine: r.mine,
          debt: r.lines.reduce((s, v) => s + v, 0),
          category: this.accounts.categoryLabel(this.category()),
        }),
      error: (e) => {
        this.saving.set(false);
        this.error.set(apiMessage(e));
      },
    });
  }
}

/** As partes digitadas: inteiro de 0 para cima (o resto vira 0). */
function partsOf(text: string): number {
  const n = Math.floor(Number(text.replace(',', '.')));
  return Number.isFinite(n) && n > 0 ? n : 0;
}
