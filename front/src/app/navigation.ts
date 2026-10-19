/** Um item do menu da barra lateral. */
export interface NavItem {
  path: string;
  label: string;
}

/**
 * As Visões (ADR-0027, item 2): cada uma responde uma pergunta; no celular, viram as abas (M3).
 */
export const VIEWS: readonly NavItem[] = [
  { path: '/inicio', label: 'Início' },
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
