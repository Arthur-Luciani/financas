/** Um item do menu da barra lateral. */
export interface NavItem {
  path: string;
  label: string;
}

/**
 * As Visões (ADR-0027, item 2): cada uma responde uma pergunta. No celular, o Mês é uma aba, e as outras ficam no
 * Explorar ({@link PHONE_TABS}).
 */
export const VIEWS: readonly NavItem[] = [
  { path: '/contas', label: 'Contas' },
  { path: '/mes', label: 'Mês' },
  { path: '/transacoes', label: 'Transações' },
  { path: '/recorrentes', label: 'Recorrentes' },
  { path: '/tendencias', label: 'Tendências' },
];

/** Os Cadastros (ADR-0027, item 2): listas para conferir e consertar. */
export const CATALOGS: readonly NavItem[] = [
  { path: '/categorias', label: 'Categorias' },
  { path: '/aprendido', label: 'O que o Cofre aprendeu' },
];

/** Uma aba do celular: o ícone sai do `icon`. */
export interface PhoneTab extends NavItem {
  icon: 'month' | 'review' | 'explore';
}

/**
 * As abas do celular (#627; ADR-0027, emenda): Mês, Revisar (com o número de pendências) e Explorar (com um ponto
 * quando há versão nova). As Contas não são aba: no celular, o app abre no Mês, e as Contas são um cartão do Explorar.
 */
export const PHONE_TABS: readonly PhoneTab[] = [
  { path: '/mes', label: 'Mês', icon: 'month' },
  { path: '/revisar', label: 'Revisar', icon: 'review' },
  { path: '/explorar', label: 'Explorar', icon: 'explore' },
];

/**
 * Como a troca de tela anima (#643): `none` na mesma tela (só o mês ou um filtro mudou), `forward` e `backward` entre
 * duas abas do celular (o conteúdo desliza na ordem das abas, com o topo e a barra parados) e `cross` no resto (o
 * cruzamento de sempre, e todo o computador). `from` e `to` são o primeiro trecho do caminho (`mes`, `revisar`).
 */
export type ScreenMove = 'none' | 'cross' | 'forward' | 'backward';

export function screenMove(from: string, to: string, sameScreen: boolean, phone: boolean): ScreenMove {
  if (sameScreen) {
    return 'none';
  }
  if (!phone) {
    return 'cross';
  }
  const a = tabIndex(from);
  const b = tabIndex(to);
  if (a < 0 || b < 0 || a === b) {
    return 'cross';
  }
  return b > a ? 'forward' : 'backward';
}

function tabIndex(segment: string): number {
  return PHONE_TABS.findIndex((t) => t.path === `/${segment}`);
}
