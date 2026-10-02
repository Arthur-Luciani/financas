import { valuesHidden } from './privacy';

const money = new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

const monthNameFormat = new Intl.DateTimeFormat('pt-BR', { month: 'long', timeZone: 'UTC' });

/** O que aparece no lugar de um valor quando os valores estao escondidos. */
export const HIDDEN_AMOUNT = '••••';

/**
 * 14250.5 -> "14.250,50" (sem sinal; o sinal e mostrado pelo contexto). Com os valores
 * escondidos, "••••". Para campos que o usuario edita e para buscar, use formatMoneyRaw.
 */
export function formatMoney(value: number): string {
  return valuesHidden() ? HIDDEN_AMOUNT : formatMoneyRaw(value);
}

/** 14250.5 -> "14.250,50", sempre (campos editaveis, busca por valor). */
export function formatMoneyRaw(value: number): string {
  return money.format(Math.abs(value));
}

/**
 * Esconde os valores de um texto pronto (resumo do historico vindo do backend, linhas do
 * extrato): "Regra de X: R$ 55,00" -> "Regra de X: R$ ••••". Sem esconder, devolve igual.
 */
export function maskAmounts(text: string): string {
  return valuesHidden() ? text.replace(/\d{1,3}(?:\.\d{3})*,\d{2}/g, HIDDEN_AMOUNT) : text;
}

/**
 * O que o usuario digita como valor: "55", "55,90", "3.500", "1.234,50", "R$ 55" -> numero; vazio
 * -> null; o que nao da para entender -> NaN.
 */
export function parseMoney(text: string): number | null {
  const clean = text.replace(/R\$|\s/g, '');
  if (clean === '') {
    return null;
  }
  // com virgula, ou com pontos de milhar ("3.500"), e o padrao brasileiro
  const brazilian = clean.includes(',') || /^\d{1,3}(\.\d{3})+$/.test(clean);
  const normalized = brazilian ? clean.replace(/\./g, '').replace(',', '.') : clean;
  return /^\d+(\.\d{1,2})?$/.test(normalized) ? Number(normalized) : NaN;
}

/** 14250.5 -> "R$ 14.250,50". */
export function formatBrl(value: number): string {
  return 'R$ ' + formatMoney(value);
}

/** "2026-08" -> "Agosto/2026". */
export function formatPeriod(period: string): string {
  return capitalize(monthName(period)) + '/' + period.split('-')[0];
}

/** "2026-08" -> "agosto" (para frases: "Revisar agosto", "Setembro fechou"). */
export function monthName(period: string): string {
  const [year, month] = period.split('-').map(Number);
  return monthNameFormat.format(new Date(Date.UTC(year, month - 1, 1)));
}

/** "agosto" -> "Agosto". */
export function capitalize(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** "2026-08-03" -> "03/08". */
export function formatDayMonth(isoDate: string): string {
  const [, month, day] = isoDate.split('-');
  return `${day}/${month}`;
}
