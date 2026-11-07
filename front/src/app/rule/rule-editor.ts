import { Component, ElementRef, afterNextRender, computed, effect, inject, input, linkedSignal, output, signal } from '@angular/core';
import { Observable } from 'rxjs';

import { AccountStore } from '../ledger/account-store';
import { ClassificationApi } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { Channel, PayeeEntry, Preview, PreviewChange, RuleDraft, RuleEntry } from '../api/types';
import { capitalize, formatDayMonth, maskAmounts } from '../shared/format';
import { Money } from '../shared/ui/money';
import { Popover } from '../shared/ui/popover';
import { CategoryPicker } from '../shared/ui/category-picker';
import { PayeeOption, PayeePicker } from './payee-picker';
import { AMOUNT_OPS } from './rule-form';
import { MAX_TITLE_LENGTH } from '../shared/rule-text';
import { Notice, outcomeNotice } from '../shared/learned';
import {
  COMMON_CHANNELS,
  CONDITION_KINDS,
  ConditionKind,
  FORM_CHANNELS,
  RuleForm,
  isIdle,
  isUsed,
  ruleDescription,
  ruleOf,
  stampText,
  withCondition,
  withoutCondition,
} from './rule-form';

/** Os favorecidos cadastrados, com o nome que a tela mostra, para a condição "é o cadastrado". */
export function payeeOptionsOf(list: PayeeEntry[]): PayeeOption[] {
  return list
    .filter((p) => p.id !== null)
    .map((p) => ({ id: p.id!, name: p.nickname ?? p.name, count: p.transactionCount, alias: p.nickname ? p.name : null }));
}

/** Como o card grava: sozinho (autônomo) ou devolvendo o rascunho a quem o hospeda (embutido). */
export type RuleEditorMode = 'standalone' | 'embedded';

/** O rascunho que o modo embutido devolve a cada mudança válida. */
export interface RuleDraftChange {
  rule: RuleDraft;
  payeeOfTransaction: boolean;
  /** as já classificadas e as escolhidas à mão que a pessoa marcou para seguirem a regra */
  adopt: number[];
  /** a regra logo abaixo da qual esta entra ("Pôr acima"); null = onde estava / no topo */
  aboveRuleId: number | null;
}

/** A prévia de quem hospeda (a da correção da transação, por exemplo); sem ela, o `/api/rules/preview`. */
export type RulePreviewFn = (rule: RuleDraft, options: { payeeOfTransaction: boolean; aboveRuleId: number | null }) => Observable<Preview>;

/** O que foi gravado, para quem abriu o editor oferecer o desfazer e recarregar: o aviso e o lote. */
export interface RuleSaved {
  text: string;
  detail: string;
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
 * prévia, desde quando ela vale e, na regra sem uso, o porquê provável. É o card de regra único
 * (ADR-0038): só mostra as condições em uso, com "+ Condição", e diz numa frase o que a regra faz.
 * No modo autônomo grava sozinho e avisa quem o abriu com {@link saved}; no embutido devolve o
 * rascunho em {@link draftChange} e quem o hospeda grava.
 */
@Component({
  selector: 'app-rule-editor',
  imports: [Money, CategoryPicker, PayeePicker, Popover],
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
  readonly mode = input<RuleEditorMode>('standalone');
  readonly preview = input<RulePreviewFn | null>(null);
  /** alvos de 44px (celular) */
  readonly touch = input(false);
  /** leva o foco à primeira condição ao abrir */
  readonly autofocus = input(false);
  readonly saved = output<RuleSaved>();
  /** modo embutido: o rascunho válido, ou null enquanto inválido */
  readonly draftChange = output<RuleDraftChange | null>();
  /** modo embutido: Ctrl+Enter */
  // eslint-disable-next-line @angular-eslint/no-output-native
  readonly submit = output<void>();
  // o nome espelha o evento do <dialog>, mas a saída é do componente (quem usa liga em (cancel))
  // eslint-disable-next-line @angular-eslint/no-output-native
  readonly cancel = output<void>();

  protected readonly form = linkedSignal(() => this.initial());
  protected readonly result = signal<Preview | null>(null);
  /** condições acrescentadas pelo menu que ainda estão no valor padrão (e por isso não contam como em uso) */
  private readonly added = linkedSignal<ConditionKind[]>(() => (this.initial(), []));
  protected readonly adopt = linkedSignal<ReadonlySet<number>>(() => (this.initial(), new Set<number>()));
  protected readonly above = linkedSignal<number | null>(() => (this.initial(), null));
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  /** a exclusão pedida e a prévia dela, esperando confirmar */
  protected readonly deleting = signal<Preview | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly amountOps = AMOUNT_OPS;
  protected readonly rareChannels = FORM_CHANNELS.filter((k) => !COMMON_CHANNELS.includes(k.channel));
  /** as condições do atalho do estado vazio */
  protected readonly quick = CONDITION_KINDS.filter((c) => ['payee', 'description', 'channels', 'amount'].includes(c.kind));
  protected readonly moreChannels = signal(false);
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

  /** as condições que o card mostra, na ordem fixa: as em uso e as acrescentadas pelo menu */
  protected readonly shown = computed(() => {
    const f = this.form();
    const added = this.added();
    return CONDITION_KINDS.filter((c) => isUsed(f, c.kind) || added.includes(c.kind));
  });
  /** as que faltam, para o menu "+ Condição" */
  protected readonly missing = computed(() => {
    const shown = this.shown().map((c) => c.kind);
    return CONDITION_KINDS.filter((c) => !shown.includes(c.kind));
  });
  protected readonly menuOpen = signal(false);
  /** nenhuma condição além do sentido em uso ou acrescentada: o card oferece por onde começar */
  protected readonly empty = computed(() => this.shown().every((c) => c.kind === 'direction'));
  /** os meios à vista: os comuns, e os raros quando abertos ou já marcados */
  protected readonly visibleChannels = computed(() => {
    const picked = this.form().channels;
    const open = this.moreChannels();
    return FORM_CHANNELS.filter((k) => COMMON_CHANNELS.includes(k.channel) || open || picked.includes(k.channel));
  });
  /** "é o desta transação" só aparece quando a regra nasceu dele */
  protected readonly offersThis = computed(() => this.initial().payeeOp === 'this');
  protected readonly sentence = computed(() => {
    const p = this.parsed();
    if (!('rule' in p)) return '';
    return ruleDescription(p.rule, p.payeeOfTransaction, {
      payee: (id) => this.payees().find((x) => x.id === id)?.name ?? 'o cadastrado',
      account: (id) => this.accounts.tracked().find((a) => a.id === id)?.name ?? '',
      category: (id) => this.accounts.categoryLabel(id),
    });
  });

  constructor() {
    this.accounts.ensureLoaded();
    afterNextRender(() => {
      if (this.autofocus()) {
        this.host.nativeElement.querySelector<HTMLElement>('.conds select, .conds input, .conds button:not(.x-btn)')?.focus();
      }
    });
    // o rascunho válido, para quem hospeda o card (modo embutido)
    effect(() => {
      if (this.mode() !== 'embedded') return;
      const p = this.parsed();
      this.draftChange.emit(
        'rule' in p
          ? { rule: p.rule, payeeOfTransaction: p.payeeOfTransaction, adopt: [...this.adopt()], aboveRuleId: this.above() }
          : null,
      );
    });
    // a previa acompanha o formulario (com uma pausa curta enquanto digita)
    effect((onCleanup) => {
      const p = this.parsed();
      this.above();
      this.result.set(null);
      if (!('rule' in p)) {
        return;
      }
      let sub: { unsubscribe(): void } | null = null;
      const timer = setTimeout(() => {
        const custom = this.preview();
        const request = custom
          ? custom(p.rule, { payeeOfTransaction: p.payeeOfTransaction, aboveRuleId: this.above() })
          : this.api.previewRule(p.rule);
        sub = request.subscribe({
          next: (result) => {
            this.result.set(result);
            // só ficam adotadas as que a regra ainda casa
            const still = new Set([...result.manual.map((m) => m.transactionId), ...result.classified.map((c) => c.transactionId)]);
            this.adopt.update((ids) => {
              const kept = [...ids].filter((x) => still.has(x));
              return kept.length === ids.size ? ids : new Set(kept);
            });
          },
          error: (e) => this.error.set(apiMessage(e)),
        });
      }, 250);
      onCleanup(() => {
        clearTimeout(timer);
        sub?.unsubscribe();
      });
    });
  }

  /** abre o menu "+ Condição" e leva o foco ao botão dele */
  protected openMenu(): void {
    this.menuOpen.set(true);
    this.host.nativeElement.querySelector<HTMLElement>('.add-cond button')?.focus();
  }

  /** a condição tem valor (só ela mostra o ×) */
  protected used(kind: ConditionKind): boolean {
    return isUsed(this.form(), kind);
  }

  protected patch(change: Partial<RuleForm>): void {
    // a condição que está na tela fica, mesmo que a edição a esvazie (ela só some ao reabrir o card)
    const visible = this.shown().map((c) => c.kind);
    this.added.update((list) => [...list, ...visible.filter((k) => !list.includes(k))]);
    this.form.set({ ...this.form(), ...change });
    this.deleting.set(null);
  }

  protected addCondition(kind: ConditionKind): void {
    this.added.update((list) => [...list, kind]);
    this.patch(withCondition(this.form(), kind));
    this.menuOpen.set(false);
  }

  protected removeCondition(kind: ConditionKind): void {
    this.added.update((list) => list.filter((k) => k !== kind));
    this.form.set(withoutCondition(this.form(), kind));
    this.deleting.set(null);
  }

  protected toggleAdopt(id: number): void {
    this.adopt.update((ids) => {
      const next = new Set(ids);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }

  protected readonly allClassifiedAdopted = computed(() => {
    const ids = this.result()?.classified.map((c) => c.transactionId) ?? [];
    return ids.length > 0 && ids.every((id) => this.adopt().has(id));
  });

  protected toggleAllClassified(): void {
    const ids = this.result()?.classified.map((c) => c.transactionId) ?? [];
    const all = this.allClassifiedAdopted();
    this.adopt.update((current) => {
      const next = new Set(current);
      ids.forEach((id) => (all ? next.delete(id) : next.add(id)));
      return next;
    });
  }

  /** O foco saiu do menu "+ Condição": fecha. */
  protected onMenuFocusOut(event: FocusEvent): void {
    const to = event.relatedTarget as Node | null;
    if (!to || !(event.currentTarget as HTMLElement).contains(to)) this.menuOpen.set(false);
  }

  /** Esc fecha; Ctrl+Enter (⌘+Enter no Mac) salva. */
  protected onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') {
      event.stopPropagation();
      // com o menu aberto, o Esc só o fecha
      if (this.menuOpen()) this.menuOpen.set(false);
      else this.cancel.emit();
    } else if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
      event.preventDefault();
      if (this.formError() || this.busy() || this.deleting()) return;
      if (this.mode() === 'embedded') this.submit.emit();
      else this.save();
    }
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

  /** Ctrl+Enter vindo de quem hospeda o card (o foco solto no diálogo): salva se a regra está pronta. */
  requestSave(): void {
    if (this.formError() || this.busy() || this.deleting()) return;
    if (this.mode() === 'embedded') this.submit.emit();
    else this.save();
  }

  protected save(): void {
    const p = this.parsed();
    const current = this.entry();
    if (!('rule' in p) || this.busy()) return;
    const request = current === null ? this.api.createRule(p.rule) : this.api.updateRule(current.rule.id, p.rule);
    // o aviso diz o que a regra ensinou, como o do diálogo da transação (#476)
    this.run(request, (r) => outcomeNotice(r.outcome, null, (id) => this.accounts.categoryLabel(id)));
  }

  /** Primeiro clique: a previa da exclusao; o segundo confirma. */
  protected askDelete(): void {
    const current = this.entry();
    if (current) this.api.previewRule(current.rule, true).subscribe((p) => this.deleting.set(p));
  }

  protected confirmDelete(): void {
    const current = this.entry();
    if (current) this.run(this.api.deleteRule(current.rule.id), () => ({ text: 'Regra excluída', detail: '' }));
  }

  private run<R extends { batchId: number | null }>(action: Observable<R>, notice: (r: R) => Notice): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.busy.set(false);
        this.saved.emit({ ...notice(r), batchId: r.batchId });
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
      },
    });
  }
}
