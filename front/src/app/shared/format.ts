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
 * Esconde os valores de um texto pronto (resumo do historico vindo do backend, registros
 * de origem): "Regra de X: R$ 55,00" -> "Regra de X: R$ ••••". Sem esconder, devolve igual.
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

/** "2026-08" -> "Ago/2026" (a tira do seletor de meses). */
export function formatShortPeriod(period: string): string {
  return shortMonthName(period) + '/' + period.split('-')[0];
}

/** "2026-08" -> "Ago". */
export function shortMonthName(period: string): string {
  return capitalize(monthName(period)).slice(0, 3);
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

/** "12345678000190" -> "12.345.678/0001-90"; o que não tem 14 dígitos (CPF, documento mascarado) volta como veio. */
export function formatCnpj(document: string): string {
  const m = /^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/.exec(document);
  return m ? `${m[1]}.${m[2]}.${m[3]}/${m[4]}-${m[5]}` : document;
}

/** "2026-08-03" -> "03/08". */
export function formatDayMonth(isoDate: string): string {
  const [, month, day] = isoDate.split('-');
  return `${day}/${month}`;
}

/** Com o sinal quando ele importa (saldo negativo, diferença): -10 -> "−R$ 10,00". */
export function formatSignedBrl(value: number): string {
  return (value < 0 ? '−' : '') + formatBrl(value);
}

const dayMonthYear = new Intl.DateTimeFormat('pt-BR', { day: '2-digit', month: '2-digit', year: '2-digit' });

/** O dia de um instante, no fuso do navegador: "23/10/26". */
export function formatDate(iso: string): string {
  return dayMonthYear.format(new Date(iso));
}

const dayMonthTime = new Intl.DateTimeFormat('pt-BR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });

/** Há quanto tempo: "agora há pouco", "há 3 min", "há 2 h"; depois de um dia, "em 10/10 às 09:34". */
export function formatAgo(iso: string, now: Date = new Date()): string {
  const minutes = Math.floor((now.getTime() - new Date(iso).getTime()) / 60_000);
  if (minutes < 1) return 'agora há pouco';
  if (minutes < 60) return `há ${minutes} min`;
  if (minutes < 24 * 60) return `há ${Math.floor(minutes / 60)} h`;
  return `em ${formatDateTime(iso)}`;
}

/** Um instante no fuso do navegador: "10/10 às 09:34". */
export function formatDateTime(iso: string): string {
  const parts = Object.fromEntries(dayMonthTime.formatToParts(new Date(iso)).map((p) => [p.type, p.value]));
  return `${parts['day']}/${parts['month']} às ${parts['hour']}:${parts['minute']}`;
}

/** O último dia do mês `AAAA-MM`, como `AAAA-MM-DD`. */
export function endOfMonth(period: string): string {
  const [y, m] = period.split('-').map(Number);
  const last = new Date(Date.UTC(y, m, 0)).getUTCDate();
  return `${period}-${String(last).padStart(2, '0')}`;
}
