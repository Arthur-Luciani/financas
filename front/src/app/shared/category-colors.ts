import { Month } from '../api/types';

/** Os tons das categorias, do maior gasto do dia a dia para o menor (`--chart-1` a `--chart-7`). */
const SHADES = [1, 2, 3, 4, 5, 6, 7].map((i) => `var(--chart-${i})`);

/** A "Sem categoria": a hachura. */
export const UNCATEGORIZED_COLOR = 'var(--chart-uncategorized)';

/** O fio da "Sem categoria" (o contorno da barra e do chip): a hachura não serve de linha, vai o tom dela. */
export const UNCATEGORIZED_LINE = 'var(--chart-5)';

/** A cor de quem passou da sétima categoria, ou de quem não gastou no mês: a última. */
const LAST_SHADE = SHADES[SHADES.length - 1];

/**
 * A cor de cada categoria (de primeiro nível) no mês, fixa: pela ordem do gasto do dia a dia (a maior leva a primeira
 * cor), e as que só têm fora da rotina vêm depois. O Mês (a faixa do gasto, as barras e o quadrado do celular) e a
 * Revisar (o quadrado dos palpites no celular, #646) usam a mesma.
 */
export function categoryColors(month: Month | null | undefined): ReadonlyMap<number | null, string> {
  const map = new Map<number | null, string>();
  let shade = 0;
  [...(month?.spending ?? [])]
    .sort((a, b) => b.totals.dayToDay - a.totals.dayToDay || b.totals.total - a.totals.total)
    .forEach((g) => map.set(g.accountId, g.accountId === null ? UNCATEGORIZED_COLOR : SHADES[Math.min(shade++, SHADES.length - 1)]));
  return map;
}

/**
 * A cor de uma categoria no mês: a dela, ou a da mãe quando é subcategoria (o Mês agrupa pela de primeiro nível); a que
 * não teve gasto no mês fica com a última cor.
 */
export function colorOf(colors: ReadonlyMap<number | null, string>, accountId: number | null, parentId?: number | null): string {
  return (
    colors.get(accountId) ??
    (parentId != null ? colors.get(parentId) : undefined) ??
    (accountId === null ? UNCATEGORIZED_COLOR : LAST_SHADE)
  );
}
