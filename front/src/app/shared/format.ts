const money = new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

const monthName = new Intl.DateTimeFormat('pt-BR', { month: 'long', timeZone: 'UTC' });

/** 28477.6 -> "28.477,60" (sem sinal; o sinal e mostrado pelo contexto). */
export function formatMoney(value: number): string {
  return money.format(Math.abs(value));
}

/** 28477.6 -> "R$ 28.477,60". */
export function formatBrl(value: number): string {
  return 'R$ ' + formatMoney(value);
}

/** "2026-08" -> "Agosto/2026". */
export function formatPeriod(period: string): string {
  const [year, month] = period.split('-').map(Number);
  const name = monthName.format(new Date(Date.UTC(year, month - 1, 1)));
  return name.charAt(0).toUpperCase() + name.slice(1) + '/' + year;
}

/** "2026-08-03" -> "03/08". */
export function formatDayMonth(isoDate: string): string {
  const [, month, day] = isoDate.split('-');
  return `${day}/${month}`;
}

/** "2026-08" + delta meses -> "2026-09". */
export function shiftPeriod(period: string, delta: number): string {
  const [year, month] = period.split('-').map(Number);
  const d = new Date(Date.UTC(year, month - 1 + delta, 1));
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
}

/** Mes fechado mais recente (o extrato do Santander so sai com o mes fechado). */
export function lastClosedPeriod(today = new Date()): string {
  const d = new Date(Date.UTC(today.getFullYear(), today.getMonth() - 1, 1));
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
}
