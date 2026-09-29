const money = new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

const monthNameFormat = new Intl.DateTimeFormat('pt-BR', { month: 'long', timeZone: 'UTC' });

/** 14250.5 -> "14.250,50" (sem sinal; o sinal e mostrado pelo contexto). */
export function formatMoney(value: number): string {
  return money.format(Math.abs(value));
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
