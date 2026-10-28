import { Channel, CorrectionRule, Rule, RuleDraft, RuleEntry, TextOp } from '../api/types';
import { CHANNEL_LABELS } from '../ledger/transactions';
import { formatBrl, formatDate, formatMoneyRaw, parseMoney } from '../shared/format';

/**
 * O formulário de uma regra no editor de regras (ADR-0012, item 6; ADR-0014: meio, conta e documento),
 * sem Angular: o estado como digitado, de e para a {@link Rule} da API, e o que está errado nele.
 * É o único modelo de regra do front (ADR-0038): as constantes, a normalização e a frase da condição
 * também moram aqui.
 */

/** A condição de valor da regra: nenhuma, igual, entre, até ou a partir de. */
export type AmountOp = 'none' | 'eq' | 'between' | 'max' | 'min';

/**
 * A condição de favorecido: "é" o favorecido desta transação (todos os nomes e documentos dele),
 * o nome informado "contém"/"começa com" um texto, ou qualquer favorecido.
 */
export type PayeeOp = 'payee' | 'CONTAINS' | 'STARTS_WITH' | 'any';

/** A condição de descrição: nenhuma, "é" ou "contém". */
export type DescriptionOp = 'none' | 'IS' | 'CONTAINS';

export const AMOUNT_OPS: { op: AmountOp; label: string }[] = [
  { op: 'eq', label: 'é igual a' },
  { op: 'between', label: 'entre' },
  { op: 'max', label: 'até' },
  { op: 'min', label: 'a partir de' },
];

export const PAYEE_OPS: { op: PayeeOp; label: string }[] = [
  { op: 'payee', label: 'é' },
  { op: 'CONTAINS', label: 'contém' },
  { op: 'STARTS_WITH', label: 'começa com' },
  { op: 'any', label: 'qualquer um' },
];

export const DESCRIPTION_OPS: { op: DescriptionOp; label: string }[] = [
  { op: 'IS', label: 'é' },
  { op: 'CONTAINS', label: 'contém' },
];

/** "contém" com menos letras pegaria quase tudo (o mesmo limite do back). */
export const MIN_PARTIAL_LENGTH = 3;

/** Tamanho máximo do nome (igual ao back). */
export const MAX_TITLE_LENGTH = 60;

/** A forma com que as regras comparam texto: maiúsculas, sem acento, sem pontuação. */
export function normalize(text: string | null | undefined): string {
  return (text ?? '')
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, ' ')
    .trim();
}

/** As condições de uma regra (a da sidebar ou uma gravada), sem o favorecido. */
export type RuleConditions = Pick<
  CorrectionRule,
  'counterpartyOp' | 'counterpartyText' | 'descriptionOp' | 'descriptionText' | 'channels' | 'amountMin' | 'amountMax' | 'dayMin' | 'dayMax'
>;

/** A condição em prosa, uma parte por condição: "de R$ 55,00", "nome contém AURORA", "Pix", "dia 1 a 10". */
export function conditionParts(c: RuleConditions): string[] {
  const parts: string[] = [];
  if (c.counterpartyOp) {
    const op = c.counterpartyOp === 'IS' ? 'é' : c.counterpartyOp === 'CONTAINS' ? 'contém' : 'começa com';
    parts.push(`nome ${op} ${c.counterpartyText}`);
  }
  if (c.amountMin !== null && c.amountMax !== null) {
    parts.push(c.amountMin === c.amountMax ? `de ${formatBrl(c.amountMin)}` : `de ${formatBrl(c.amountMin)} a ${formatBrl(c.amountMax)}`);
  } else if (c.amountMin !== null) {
    parts.push(`a partir de ${formatBrl(c.amountMin)}`);
  } else if (c.amountMax !== null) {
    parts.push(`até ${formatBrl(c.amountMax)}`);
  }
  if (c.descriptionOp) {
    parts.push(
      c.descriptionOp === 'IS'
        ? `com ${c.descriptionText}`
        : `descrição ${c.descriptionOp === 'STARTS_WITH' ? 'começa com' : 'contém'} ${c.descriptionText}`,
    );
  }
  if (c.channels && c.channels.length > 0) {
    parts.push(c.channels.map((k) => CHANNEL_LABELS[k]).join('/'));
  }
  if (c.dayMin !== null && c.dayMax !== null) {
    parts.push(c.dayMin === c.dayMax ? `dia ${c.dayMin}` : `dia ${c.dayMin} a ${c.dayMax}`);
  }
  return parts;
}

/**
 * A condição em prosa, numa linha: "de R$ 55,00", "nome contém AURORA · de R$ 3.500,00 a
 * R$ 4.500,00", "com PIX ENVIADO · Pix · dia 1 a 10".
 */
export function describeCondition(c: RuleConditions): string {
  return conditionParts(c).join(' · ');
}

/**
 * A condição de favorecido: qualquer um, um cadastrado, o nome informado pelo banco ou, quando a
 * regra nasce de uma transação cujo favorecido ainda não está cadastrado, "o desta transação"
 * (`payeeOfTransaction`: o back o cadastra no mesmo lote).
 */
export type FormPayeeOp = 'any' | 'payee' | 'this' | TextOp;

export type FormDescriptionOp = 'none' | TextOp;

export interface RuleForm {
  enabled: boolean;
  payeeOp: FormPayeeOp;
  /** o favorecido cadastrado (em "payee"); null se nenhum escolhido */
  payeeId: number | null;
  /** o texto do nome informado (em IS/CONTAINS/STARTS_WITH) */
  payeeText: string;
  descriptionOp: FormDescriptionOp;
  descriptionText: string;
  /** meios aceitos; vazio = qualquer */
  channels: Channel[];
  direction: '' | 'IN' | 'OUT';
  amountOp: AmountOp;
  amountA: string;
  amountB: string;
  withDay: boolean;
  dayA: string;
  dayB: string;
  /** só nesta conta acompanhada; null = qualquer */
  accountId: number | null;
  /** CPF/CNPJ da contraparte, como digitado; vazio = qualquer */
  document: string;
  title: string;
  /** a contrapartida: categoria ou conta sua */
  counterAccountId: number | null;
  extraordinary: boolean;
}

/** Os meios que fazem sentido numa regra, com o nome que a tela mostra. */
export const FORM_CHANNELS: { channel: Channel; label: string }[] = (
  ['PIX', 'DEBIT', 'CREDIT', 'BOLETO', 'TED', 'FEE', 'YIELD', 'WITHDRAWAL', 'DEPOSIT', 'REVERSAL', 'OTHER'] as Channel[]
).map((channel) => ({ channel, label: CHANNEL_LABELS[channel] }));

/** Os seis meios comuns, sempre à vista no card; os outros ficam atrás do "mais…". */
export const COMMON_CHANNELS: readonly Channel[] = ['PIX', 'DEBIT', 'CREDIT', 'BOLETO', 'TED', 'FEE'];

/** Uma regra nova: saída, qualquer favorecido, sem nada escolhido. */
export function emptyForm(): RuleForm {
  return {
    enabled: true,
    payeeOp: 'any',
    payeeId: null,
    payeeText: '',
    descriptionOp: 'none',
    descriptionText: '',
    channels: [],
    direction: 'OUT',
    amountOp: 'none',
    amountA: '',
    amountB: '',
    withDay: false,
    dayA: '1',
    dayB: '31',
    accountId: null,
    document: '',
    title: '',
    counterAccountId: null,
    extraordinary: false,
  };
}

/** O formulário de uma regra que já existe. */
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
    channels: r.channels ? [...r.channels] : [],
    direction: r.direction ?? '',
    amountOp,
    amountA: a === null ? '' : formatMoneyRaw(a),
    amountB: max === null ? '' : formatMoneyRaw(max),
    withDay: r.dayMin !== null || r.dayMax !== null,
    dayA: r.dayMin === null ? '1' : String(r.dayMin),
    dayB: r.dayMax === null ? '31' : String(r.dayMax),
    accountId: r.accountId,
    document: r.document ?? '',
    title: r.title ?? '',
    counterAccountId: r.counterAccountId,
    extraordinary: !!r.extraordinary,
  };
}

function parseDay(text: string): number {
  const trimmed = text.trim();
  return /^\d{1,2}$/.test(trimmed) ? Number(trimmed) : NaN;
}

/** A regra do formulário, ou o que impede salvá-la. */
export function ruleOf(form: RuleForm, id: number | null): { rule: RuleDraft; payeeOfTransaction: boolean } | { error: string } {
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

  const textual = form.payeeOp !== 'any' && form.payeeOp !== 'payee' && form.payeeOp !== 'this';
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

  const typedDocument = form.document.trim();
  const document = typedDocument.replace(/\D/g, '');
  if (typedDocument && !document) {
    return { error: 'O documento é o CPF ou o CNPJ, só com números.' };
  }

  const rule: RuleDraft = {
    id,
    enabled: form.enabled,
    payeeId: form.payeeOp === 'payee' ? form.payeeId : null,
    counterpartyOp: textual ? (form.payeeOp as TextOp) : null,
    counterpartyText: textual ? payeeText : null,
    descriptionOp: form.descriptionOp === 'none' ? null : form.descriptionOp,
    descriptionText: form.descriptionOp === 'none' ? null : descriptionText,
    channels: form.channels.length > 0 ? [...form.channels] : null,
    direction: form.direction === '' ? null : form.direction,
    amountMin,
    amountMax,
    dayMin,
    dayMax,
    accountId: form.accountId,
    document: document || null,
    title: form.title.trim() || null,
    counterAccountId: form.counterAccountId,
    extraordinary: form.extraordinary,
  };
  const separates =
    rule.descriptionOp !== null ||
    rule.channels !== null ||
    amountMin !== null ||
    amountMax !== null ||
    dayMin !== null ||
    rule.accountId !== null ||
    rule.document !== null;
  const hasCondition =
    rule.payeeId !== null || form.payeeOp === 'this' || rule.counterpartyOp !== null || rule.direction !== null || separates;
  if (!hasCondition) {
    return { error: 'Escolha pelo menos uma condição.' };
  }
  if (form.payeeOp === 'any' && !separates) {
    return {
      error: 'Para qualquer favorecido, escolha outra condição além de entrada/saída (valor, descrição, meio, dia, conta ou documento).',
    };
  }
  if (rule.title === null && rule.counterAccountId === null && !rule.extraordinary) {
    return { error: 'A regra precisa dar um nome, uma categoria ou marcar fora da rotina.' };
  }
  return { rule, payeeOfTransaction: form.payeeOp === 'this' };
}

/**
 * O rótulo da regra que vem do back ("AURORA · saída → Futebol · Esporte") lido como frase:
 * QUANDO o que ela pega, ENTÃO o que ela faz (ADR-0027, item 5).
 */
export function ruleSentence(label: string): { when: string; then: string } {
  const arrow = label.indexOf(' → ');
  return arrow < 0 ? { when: label, then: '' } : { when: label.slice(0, arrow), then: label.slice(arrow + 3) };
}

/** Os meses (com o atual) em que alguma transação precisa ter seguido a regra para ela contar como em uso. */
export const IDLE_MONTHS = 3;

/**
 * Ligada e sem nenhuma transação que a siga nos últimos {@link IDLE_MONTHS} meses: quebrada (a
 * condição não casa mais com o que o banco manda), coberta por outra acima ou só sem uso.
 */
export function isIdle(e: RuleEntry, today: Date): boolean {
  if (e.rule.enabled === false) return false;
  if (!e.lastMonth) return true;
  const [year, month] = e.lastMonth.split('-').map(Number);
  const age = (today.getFullYear() - year) * 12 + today.getMonth() + 1 - month;
  return age >= IDLE_MONTHS;
}

/**
 * A ordem global com a regra trocada de lugar com a vizinha do grupo: subir a põe logo antes da
 * anterior, descer, logo depois da seguinte; as outras ficam na mesma ordem entre si. Null quando não
 * há vizinha para aquele lado.
 */
export function moveInGroup(order: number[], group: number[], id: number, delta: -1 | 1): number[] | null {
  const neighbor = group[group.indexOf(id) + delta];
  if (neighbor === undefined || !group.includes(id)) return null;
  const ids = order.filter((x) => x !== id);
  const at = ids.indexOf(neighbor);
  ids.splice(delta < 0 ? at : at + 1, 0, id);
  return ids;
}

/** Quando a regra ou o favorecido foi criado e mudado (nulos: de antes das datas, ou nunca mudou). */
export interface Stamped {
  createdAt: string | null;
  updatedAt: string | null;
}

/** As duas datas do dia; a mudança no mesmo dia da criação não conta. */
function stampDays(s: Stamped): { created: string | null; changed: string | null } {
  const created = s.createdAt === null ? null : formatDate(s.createdAt);
  const changed = s.updatedAt === null ? null : formatDate(s.updatedAt);
  return { created, changed: changed === created ? null : changed };
}

/** "desde 23/10/26 · mudou em 24/10/26"; "" sem datas. */
export function stampText(s: Stamped): string {
  const { created, changed } = stampDays(s);
  return [created && `desde ${created}`, changed && `mudou em ${changed}`].filter(Boolean).join(' · ');
}

/** O mais recente, para caber numa linha: "mudou em 24/10/26", senão "desde 23/10/26"; "" sem datas. */
export function stampShort(s: Stamped): string {
  const { created, changed } = stampDays(s);
  return changed ? `mudou em ${changed}` : created ? `desde ${created}` : '';
}

/** As oito condições que uma regra pode ter, na ordem em que o card as mostra. */
export type ConditionKind = 'payee' | 'description' | 'channels' | 'account' | 'document' | 'direction' | 'amount' | 'day';

export const CONDITION_KINDS: { kind: ConditionKind; label: string }[] = [
  { kind: 'payee', label: 'Favorecido' },
  { kind: 'description', label: 'Descrição' },
  { kind: 'channels', label: 'Meio' },
  { kind: 'account', label: 'Conta' },
  { kind: 'document', label: 'Documento' },
  { kind: 'direction', label: 'Sentido' },
  { kind: 'amount', label: 'Valor' },
  { kind: 'day', label: 'Dia do mês' },
];

/** A regra do formulário usa esta condição? */
export function isUsed(form: RuleForm, kind: ConditionKind): boolean {
  switch (kind) {
    case 'payee':
      return form.payeeOp !== 'any';
    case 'description':
      return form.descriptionOp !== 'none';
    case 'channels':
      return form.channels.length > 0;
    case 'account':
      return form.accountId !== null;
    case 'document':
      return form.document.trim() !== '';
    case 'direction':
      return form.direction !== '';
    case 'amount':
      return form.amountOp !== 'none';
    case 'day':
      return form.withDay;
  }
}

/** O formulário sem a condição (o × do card). */
export function withoutCondition(form: RuleForm, kind: ConditionKind): RuleForm {
  const empty = emptyForm();
  switch (kind) {
    case 'payee':
      return { ...form, payeeOp: 'any', payeeId: null, payeeText: '' };
    case 'description':
      return { ...form, descriptionOp: 'none', descriptionText: '' };
    case 'channels':
      return { ...form, channels: [] };
    case 'account':
      return { ...form, accountId: null };
    case 'document':
      return { ...form, document: '' };
    case 'direction':
      return { ...form, direction: '' };
    case 'amount':
      return { ...form, amountOp: 'none', amountA: '', amountB: '' };
    case 'day':
      return { ...form, withDay: false, dayA: empty.dayA, dayB: empty.dayB };
  }
}

/** O formulário com a condição acrescentada, no valor padrão (o "+ Condição" do card); as de seleção só aparecem. */
export function withCondition(form: RuleForm, kind: ConditionKind): RuleForm {
  switch (kind) {
    case 'payee':
      return { ...form, payeeOp: 'payee' };
    case 'description':
      return { ...form, descriptionOp: 'CONTAINS' };
    case 'direction':
      return { ...form, direction: 'OUT' };
    case 'amount':
      return { ...form, amountOp: 'eq' };
    case 'day':
      return { ...form, withDay: true };
    default:
      return form;
  }
}

/** O que a frase do topo do card precisa saber de fora do formulário. */
export interface SentenceNames {
  payee: (id: number) => string;
  account: (id: number) => string;
  category: (id: number) => string;
}

/**
 * Uma frase dizendo o que a regra faz: "Quando favorecido é Pessoa A, de R$ 55,00 → nome Futebol,
 * categoria Hobbies › Futebol." Vazia enquanto a regra não tem ação.
 */
export function ruleDescription(rule: RuleDraft, payeeOfTransaction: boolean, names: SentenceNames): string {
  const when: string[] = [];
  if (rule.payeeId !== null) when.push(`favorecido é ${names.payee(rule.payeeId)}`);
  else if (payeeOfTransaction) when.push('favorecido é o desta transação');
  when.push(...conditionParts(rule));
  if (rule.direction) when.push(rule.direction === 'IN' ? 'entrada' : 'saída');
  if (rule.accountId !== null) when.push(`conta ${names.account(rule.accountId)}`);
  if (rule.document) when.push(`documento ${rule.document}`);
  const then: string[] = [];
  if (rule.title) then.push(`nome ${rule.title}`);
  if (rule.counterAccountId !== null) then.push(`categoria ${names.category(rule.counterAccountId)}`);
  if (rule.extraordinary) then.push('fora da rotina');
  if (then.length === 0) return '';
  const list = (parts: string[]): string =>
    parts.length > 1 ? `${parts.slice(0, -1).join(', ')} e ${parts[parts.length - 1]}` : parts.join('');
  return `${when.length > 0 ? `Quando ${list(when)} → ` : 'Sempre → '}${list(then)}.`;
}
