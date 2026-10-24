import { Component, computed, effect, inject, input, linkedSignal, output, signal } from '@angular/core';
import { Observable } from 'rxjs';

import { AccountStore } from '../account/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { Channel, PayeeEntry, Preview, PreviewChange, RuleEntry } from '../api/types';
import { capitalize, formatDayMonth, maskAmounts } from '../shared/format';
import { Money } from '../shared/ui/money';
import { CategoryPicker } from '../transaction/category-picker';
import { AMOUNT_OPS, MAX_TITLE_LENGTH } from '../transaction/correction';
import { FORM_CHANNELS, RuleForm, isIdle, ruleOf, stampText } from './rule-form';

/** Um favorecido cadastrado, para a condição "favorecido é". */
export interface PayeeOption {
  id: number;
  name: string;
}

/** Os favorecidos cadastrados, com o nome que a tela mostra, para a condição "é o cadastrado". */
export function payeeOptionsOf(list: PayeeEntry[]): PayeeOption[] {
  return list.filter((p) => p.id !== null).map((p) => ({ id: p.id!, name: p.nickname ?? p.name }));
}

/** O que foi gravado, para quem abriu o editor oferecer o desfazer e recarregar. */
export interface RuleSaved {
  text: string;
  batchId: number | null;
}

const MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];

/** O último mês em que alguma transação seguiu a regra, como "jul/26". */
export function ruleMonth(e: RuleEntry): string {
  if (!e.lastMonth) return '';
  const [year, month] = e.lastMonth.split('-').map(Number);
  return `${MONTHS[month - 1]}/${String(year).slice(2)}`;
}

/**
 * O editor de uma regra (ADR-0012, item 6), em QUANDO … ENTÃO …: qualquer condição, a prévia do que
 * muda enquanto se digita (as já classificadas que mudariam ficam, ADR-0033, item 3), excluir com a
 * prévia, desde quando ela vale e, na regra sem uso, o porquê provável. Grava sozinho e avisa quem o abriu com {@link saved}.
 */
@Component({
  selector: 'app-rule-editor',
  imports: [Money, CategoryPicker],
  templateUrl: './rule-editor.html',
  styleUrl: './rule-editor.css',
})
export class RuleEditor {
  private readonly api = inject(ClassificationApi);
  protected readonly accounts = inject(AccountStore);

  /** a regra que já existe; null = uma regra nova */
  readonly entry = input<RuleEntry | null>(null);
  readonly initial = input.required<RuleForm>();
  readonly payees = input<PayeeOption[]>([]);
  readonly saved = output<RuleSaved>();
  // o nome espelha o evento do <dialog>, mas a saída é do componente (quem usa liga em (cancel))
  // eslint-disable-next-line @angular-eslint/no-output-native
  readonly cancel = output<void>();

  protected readonly form = linkedSignal(() => this.initial());
  protected readonly preview = signal<Preview | null>(null);
  /** a exclusão pedida e a prévia dela, esperando confirmar */
  protected readonly deleting = signal<Preview | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly amountOps = AMOUNT_OPS;
  protected readonly channels = FORM_CHANNELS;
  protected readonly maxTitle = MAX_TITLE_LENGTH;
  protected readonly dayMonth = formatDayMonth;
  protected readonly mask = maskAmounts;
  protected readonly month = ruleMonth;
  /** "Desde 01/10/26 · mudou em 05/10/26."; vazio de antes das datas */
  protected readonly stamp = (e: RuleEntry): string => {
    const text = stampText(e.rule);
    return text && `${capitalize(text)}.`;
  };
  private readonly today = new Date();
  protected readonly idle = (e: RuleEntry): boolean => isIdle(e, this.today);

  /** A regra do formulario, ou o que impede salvar. */
  protected readonly parsed = computed(() => ruleOf(this.form(), this.entry()?.rule.id ?? null));
  protected readonly formError = computed(() => {
    const p = this.parsed();
    return 'error' in p ? p.error : null;
  });

  constructor() {
    this.accounts.ensureLoaded();
    // a previa acompanha o formulario (com uma pausa curta enquanto digita)
    effect((onCleanup) => {
      const p = this.parsed();
      this.preview.set(null);
      if (!('rule' in p)) {
        return;
      }
      let sub: { unsubscribe(): void } | null = null;
      const timer = setTimeout(() => {
        sub = this.api.previewRule(p.rule).subscribe({
          next: (result) => this.preview.set(result),
          error: (e) => this.error.set(apiMessage(e)),
        });
      }, 250);
      onCleanup(() => {
        clearTimeout(timer);
        sub?.unsubscribe();
      });
    });
  }

  protected patch(change: Partial<RuleForm>): void {
    this.form.set({ ...this.form(), ...change });
    this.deleting.set(null);
  }

  protected toggleChannel(channel: Channel): void {
    const f = this.form();
    this.patch({ channels: f.channels.includes(channel) ? f.channels.filter((k) => k !== channel) : [...f.channels, channel] });
  }

  protected countText(p: Preview): string {
    const n = p.changes.length;
    if (n === 0) {
      // as já classificadas que mudariam ficam (a nota as conta à parte): "já estão assim" não vale
      if (p.classified.length > 0) {
        return 'Nada muda agora';
      }
      if (p.matchCount === 0) {
        return 'Não pega nenhuma transação hoje';
      }
      return p.matchCount === 1
        ? 'Nada muda: a transação que ela pega já está assim'
        : `Nada muda: as ${p.matchCount} que ela pega já estão assim`;
    }
    return n === 1 ? 'Muda 1 transação' : `Muda ${n} transações`;
  }

  /** A confirmação de excluir: o que muda (o nome que ela dava) e as já classificadas, que ficam. */
  protected deleteText(p: Preview): string {
    const n = p.changes.length;
    const changes = n === 0 ? 'não muda nenhuma transação' : n === 1 ? 'muda 1 transação' : `muda ${n} transações`;
    const k = p.classified.length;
    const stay = k === 1 ? 'a já classificada que mudaria fica onde está' : `as ${k} já classificadas que mudariam ficam onde estão`;
    return k === 0 ? `Excluir ${changes}.` : `Excluir ${changes}${n === 0 ? ':' : ';'} ${stay}.`;
  }

  /** "Mercado → Lazer", "volta para a revisão", "nome: Futebol", "passa a ser fora da rotina" */
  protected changeLines(c: PreviewChange): string[] {
    const out: string[] = [];
    if (c.accountBefore !== c.accountAfter) {
      const after = c.pendingAfter ? 'volta para a revisão' : this.accounts.categoryLabel(c.accountAfter);
      out.push(`${this.accounts.categoryLabel(c.accountBefore)} → ${after}`);
    }
    if (c.nameBefore !== c.nameAfter) {
      out.push(`nome: ${c.nameBefore} → ${c.nameAfter}`);
    }
    if (c.extraordinaryBefore !== c.extraordinaryAfter) {
      out.push(c.extraordinaryAfter ? 'passa a ser fora da rotina' : 'deixa de ser fora da rotina');
    }
    return out;
  }

  protected save(): void {
    const p = this.parsed();
    const current = this.entry();
    if (!('rule' in p) || this.busy()) return;
    const request = current === null ? this.api.createRule(p.rule) : this.api.updateRule(current.rule.id, p.rule);
    this.run(request, current === null ? 'Regra criada' : 'Regra salva');
  }

  /** Primeiro clique: a previa da exclusao; o segundo confirma. */
  protected askDelete(): void {
    const current = this.entry();
    if (current) this.api.previewRule(current.rule, true).subscribe((p) => this.deleting.set(p));
  }

  protected confirmDelete(): void {
    const current = this.entry();
    if (current) this.run(this.api.deleteRule(current.rule.id), 'Regra excluída');
  }

  private run(action: Observable<{ batchId: number | null }>, text: string): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.busy.set(false);
        this.saved.emit({ text, batchId: r.batchId });
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
      },
    });
  }
}
