import { CorrectionRule } from '../api/types';
import { CHANNEL_LABELS } from '../ledger/transactions';
import { formatBrl } from './format';

/**
 * O texto das regras que mais de uma tela usa (ADR-0047): a normalização com que elas comparam, o tamanho do nome e
 * a condição em prosa. O formulário de regra (`rule/rule-form.ts`) é o único modelo de regra (ADR-0038) e usa estes.
 */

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
