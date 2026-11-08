/**
 * A conta do racha (ADR-0048, item 3), sem Angular: o total repartido por partes entre o usuário e os devedores.
 * Cada devedor fica com o valor arredondado para baixo no centavo e o usuário com o resto; a linha com valor à mão
 * sai da conta, e as partes repartem o que sobra. O back só confere a soma.
 */

/** Uma linha de devedor: as partes e, se o usuário editou o valor, o valor fixado. */
export interface SplitLine {
  parts: number;
  /** o valor à mão em reais (null: calculado pelas partes) */
  fixed: number | null;
}

/** O resultado: o valor de cada linha, na ordem, e a parte do usuário (negativa se os valores à mão passam do total). */
export interface Shares {
  lines: number[];
  mine: number;
}

const toCents = (value: number): number => Math.round(value * 100);

/** Reparte `total` (reais) entre a parte do usuário (`mine` partes) e as linhas. */
export function shares(total: number, mine: number, lines: SplitLine[]): Shares {
  const totalCents = toCents(total);
  const fixedCents = lines.reduce((sum, l) => sum + (l.fixed === null ? 0 : toCents(l.fixed)), 0);
  const rest = totalCents - fixedCents;
  const weights = lines.reduce((sum, l) => sum + (l.fixed === null ? Math.max(l.parts, 0) : 0), 0) + Math.max(mine, 0);
  const each = (parts: number): number => (rest <= 0 || weights <= 0 ? 0 : Math.floor((rest * Math.max(parts, 0)) / weights));
  const cents = lines.map((l) => (l.fixed === null ? each(l.parts) : toCents(l.fixed)));
  const mineCents = totalCents - cents.reduce((sum, c) => sum + c, 0);
  return { lines: cents.map((c) => c / 100), mine: mineCents / 100 };
}
