import { HIDDEN_AMOUNT } from '../shared/format';

/** Campos do JSON da fonte que são valores em reais (escondidos com o olho fechado). */
const MONEY_KEYS = /amount|balance|value|limit/i;

/**
 * O dado bruto de um registro de origem (o JSON do Pluggy), indentado para ler na aba "Como veio
 * do banco". Com os valores escondidos (ADR-0011, item 2), os campos de valor viram "••••". O que
 * não é JSON volta como veio.
 */
export function formatPayload(payload: string, hidden: boolean): string {
  let parsed: unknown;
  try {
    parsed = JSON.parse(payload);
  } catch {
    return payload;
  }
  return JSON.stringify(parsed, (key, value) => (hidden && typeof value === 'number' && MONEY_KEYS.test(key) ? HIDDEN_AMOUNT : value), 2);
}
