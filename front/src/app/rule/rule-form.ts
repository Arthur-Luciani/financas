import { formatMoneyRaw, parseMoney } from '../shared/format';
import { AmountOp, MIN_PARTIAL_LENGTH, normalize } from '../transaction/correction';
import { Rule, TextOp, TransactionKind } from '../transaction/transaction-api';

/**
 * O formulario de uma regra na tela Regras (ADR-0012, item 6), sem Angular: o estado como
 * digitado, de e para a {@link Rule} da API, e o que esta errado nele. Diferente da sidebar,
 * aqui a regra nao parte de uma transacao: qualquer condicao pode ser escolhida.
 */

/** A condicao de favorecido: qualquer um, um cadastrado, ou o nome do extrato. */
export type FormPayeeOp = 'any' | 'payee' | TextOp;

export type FormDescriptionOp = 'none' | TextOp;

export interface RuleForm {
  enabled: boolean;
  payeeOp: FormPayeeOp;
  /** o favorecido cadastrado (em "payee"); null se nenhum escolhido */
  payeeId: number | null;
  /** o texto do nome do extrato (em IS/CONTAINS/STARTS_WITH) */
  payeeText: string;
  descriptionOp: FormDescriptionOp;
  descriptionText: string;
  /** tipos aceitos; vazio = qualquer */
  kinds: TransactionKind[];
  direction: '' | 'IN' | 'OUT';
  amountOp: AmountOp;
  amountA: string;
  amountB: string;
  withDay: boolean;
  dayA: string;
  dayB: string;
  title: string;
  categoryId: number | null;
  extraordinary: boolean;
}

/** Os tipos que fazem sentido numa regra, com o nome que a tela mostra. */
export const FORM_KINDS: { kind: TransactionKind; label: string }[] = [
  { kind: 'DEBIT_CARD', label: 'Débito' },
  { kind: 'PIX_SENT', label: 'Pix enviado' },
  { kind: 'PIX_RECEIVED', label: 'Pix recebido' },
  { kind: 'PIX_RETURNED', label: 'Pix devolvido' },
  { kind: 'TRANSFER_SENT', label: 'TED enviada' },
  { kind: 'TRANSFER_RECEIVED', label: 'TED recebida' },
  { kind: 'BILL_PAYMENT', label: 'Boleto' },
  { kind: 'INVESTMENT_YIELD', label: 'Rendimento' },
  { kind: 'OTHER', label: 'Outro' },
];

/** Uma regra nova: saida, qualquer favorecido, sem nada escolhido. */
export function emptyForm(): RuleForm {
  return {
    enabled: true,
    payeeOp: 'any',
    payeeId: null,
    payeeText: '',
    descriptionOp: 'none',
    descriptionText: '',
    kinds: [],
    direction: 'OUT',
    amountOp: 'none',
    amountA: '',
    amountB: '',
    withDay: false,
    dayA: '1',
    dayB: '31',
    title: '',
    categoryId: null,
    extraordinary: false,
  };
}

/** O formulario de uma regra que ja existe. */
export function formOf(r: Rule): RuleForm {
  const min = r.amountMin;
  const max = r.amountMax;
  const amountOp: AmountOp =
    min !== null && max !== null ? (min === max ? 'eq' : 'between') : min !== null ? 'min' : max !== null ? 'max' : 'none';
  const a = amountOp === 'max' ? max : min;
  return {
    enabled: r.enabled !== false,
    payeeOp: r.payeeId !== null ? 'payee' : (r.counterpartyOp ?? 'any'),
    payeeId: r.payeeId,
    payeeText: r.counterpartyText ?? '',
    descriptionOp: r.descriptionOp ?? 'none',
    descriptionText: r.descriptionText ?? '',
    kinds: r.kinds ? [...r.kinds] : [],
    direction: r.direction ?? '',
    amountOp,
    amountA: a === null ? '' : formatMoneyRaw(a),
    amountB: max === null ? '' : formatMoneyRaw(max),
    withDay: r.dayMin !== null || r.dayMax !== null,
    dayA: r.dayMin === null ? '1' : String(r.dayMin),
    dayB: r.dayMax === null ? '31' : String(r.dayMax),
    title: r.title ?? '',
    categoryId: r.categoryId,
    extraordinary: !!r.extraordinary,
  };
}

function parseDay(text: string): number {
  const trimmed = text.trim();
  return /^\d{1,2}$/.test(trimmed) ? Number(trimmed) : NaN;
}

/** A regra do formulario, ou o que impede salva-la. */
export function ruleOf(form: RuleForm, id: number | null): { rule: Rule } | { error: string } {
  const a = form.amountOp === 'none' ? null : parseMoney(form.amountA);
  const b = form.amountOp === 'between' ? parseMoney(form.amountB) : null;
  if (Number.isNaN(a) || Number.isNaN(b)) {
    return { error: 'Não entendi o valor. Use algo como 55 ou 1.234,50.' };
  }
  if (form.amountOp !== 'none' && a === null) {
    return { error: 'Falta o valor.' };
  }
  if (form.amountOp === 'between' && b === null) {
    return { error: 'Falta um dos valores.' };
  }
  const [amountMin, amountMax] =
    form.amountOp === 'eq' ? [a, a] : form.amountOp === 'between' ? [a, b] : form.amountOp === 'max' ? [null, a] : [a, null];
  if (amountMin !== null && amountMax !== null && amountMin > amountMax) {
    return { error: 'O primeiro valor é maior que o segundo.' };
  }

  const textual = form.payeeOp !== 'any' && form.payeeOp !== 'payee';
  const payeeText = textual ? normalize(form.payeeText) : '';
  if (form.payeeOp === 'payee' && form.payeeId === null) {
    return { error: 'Escolha o favorecido.' };
  }
  if (textual && !payeeText) {
    return { error: 'Escreva o nome do favorecido.' };
  }
  if (textual && form.payeeOp !== 'IS' && payeeText.length < MIN_PARTIAL_LENGTH) {
    return { error: `Escreva pelo menos ${MIN_PARTIAL_LENGTH} letras do favorecido.` };
  }
  const descriptionText = form.descriptionOp === 'none' ? '' : normalize(form.descriptionText);
  if (form.descriptionOp !== 'none' && !descriptionText) {
    return { error: 'Escreva a descrição.' };
  }
  if (form.descriptionOp !== 'none' && form.descriptionOp !== 'IS' && descriptionText.length < MIN_PARTIAL_LENGTH) {
    return { error: `Escreva pelo menos ${MIN_PARTIAL_LENGTH} letras da descrição.` };
  }

  const dayMin = form.withDay ? parseDay(form.dayA) : null;
  const dayMax = form.withDay ? parseDay(form.dayB) : null;
  if (form.withDay) {
    if (Number.isNaN(dayMin!) || Number.isNaN(dayMax!) || dayMin! < 1 || dayMax! < 1 || dayMin! > 31 || dayMax! > 31) {
      return { error: 'Dia do mês entre 1 e 31.' };
    }
    if (dayMin! > dayMax!) {
      return { error: 'O primeiro dia é maior que o segundo.' };
    }
  }

  const rule: Rule = {
    id,
    priority: null,
    enabled: form.enabled,
    payeeId: form.payeeOp === 'payee' ? form.payeeId : null,
    counterpartyOp: textual ? (form.payeeOp as TextOp) : null,
    counterpartyText: textual ? payeeText : null,
    descriptionOp: form.descriptionOp === 'none' ? null : form.descriptionOp,
    descriptionText: form.descriptionOp === 'none' ? null : descriptionText,
    kinds: form.kinds.length > 0 ? [...form.kinds] : null,
    direction: form.direction === '' ? null : form.direction,
    amountMin,
    amountMax,
    dayMin,
    dayMax,
    title: form.title.trim() || null,
    categoryId: form.categoryId,
    extraordinary: form.extraordinary,
  };
  const hasCondition =
    rule.payeeId !== null ||
    rule.counterpartyOp !== null ||
    rule.descriptionOp !== null ||
    rule.kinds !== null ||
    rule.direction !== null ||
    amountMin !== null ||
    amountMax !== null ||
    dayMin !== null;
  if (!hasCondition) {
    return { error: 'Escolha pelo menos uma condição.' };
  }
  if (form.payeeOp === 'any' && rule.descriptionOp === null && rule.kinds === null && amountMin === null && amountMax === null && dayMin === null) {
    return { error: 'Para qualquer favorecido, escolha outra condição além de entrada/saída (valor, descrição, tipo ou dia).' };
  }
  if (rule.title === null && rule.categoryId === null && !rule.extraordinary) {
    return { error: 'A regra precisa dar um nome, uma categoria ou marcar extraordinário.' };
  }
  return { rule };
}
