/** Um item do menu da barra lateral. */
export interface NavItem {
  path: string;
  label: string;
}

/**
 * As Visões (ADR-0027, item 2): cada uma responde uma pergunta; no celular, viram as abas (M3).
 * A Conta vira o Início na N3.
 */
export const VIEWS: readonly NavItem[] = [
  { path: '/conta', label: 'Conta' },
  { path: '/mes', label: 'Mês' },
  { path: '/transacoes', label: 'Transações' },
  { path: '/recorrentes', label: 'Recorrentes' },
  { path: '/tendencias', label: 'Tendências' },
];

/** Os Cadastros (ADR-0027, item 2): listas para conferir e consertar. Favorecidos e Regras viram uma tela na N4. */
export const CATALOGS: readonly NavItem[] = [
  { path: '/categorias', label: 'Categorias' },
  { path: '/favorecidos', label: 'Favorecidos' },
  { path: '/regras', label: 'Regras' },
];
