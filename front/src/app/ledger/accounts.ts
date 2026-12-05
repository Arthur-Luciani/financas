import { Account, AccountClass } from '../api/types';

/**
 * As contas do Livro como a tela as usa (ADR-0014, item 2): o sinal de cada classe, a árvore de
 * dois níveis e as opções para classificar. Na tela, conta de despesa ou receita se chama
 * "categoria"; "conta" fica para ativo e passivo.
 */

/** Uma conta de topo com as filhas, na ordem da posição. */
export interface AccountNode {
  account: Account;
  /** as filhas já carregadas (podem faltar enquanto a mãe está fechada) */
  children: Account[];
  /** quantas filhas ativas a mãe tem, carregadas ou não */
  count: number;
}

/**
 * O valor no sinal da classe (o *normal balance*): ativo e despesa ficam como vêm do livro;
 * passivo, receita e patrimônio crescem no negativo e aparecem invertidos.
 */
export function inClassSign(value: number, klass: AccountClass): number {
  if (value === 0) {
    return 0;
  }
  return klass === 'ASSET' || klass === 'EXPENSE' ? value : -value;
}

/** A árvore de dois níveis de uma lista plana: as de topo e as filhas de cada uma, por posição. */
export function accountTree(accounts: Account[]): AccountNode[] {
  const byPosition = [...accounts].sort((a, b) => a.position - b.position);
  return byPosition
    .filter((a) => a.parentId === null)
    .map((account) => {
      const children = byPosition.filter((c) => c.parentId === account.id);
      return { account, children, count: children.length };
    });
}

/** "Lazer › Futebol" (ou só "Lazer"); vazio para conta desconhecida. */
export function accountLabel(byId: ReadonlyMap<number, Account>, id: number | null): string {
  const a = id === null ? undefined : byId.get(id);
  if (!a) {
    return '';
  }
  const parent = a.parentId === null ? undefined : byId.get(a.parentId);
  return parent ? `${parent.name} › ${a.name}` : a.name;
}

/** O que dá para escolher como contrapartida: categorias de despesa e de receita, e as suas contas. */
export interface CategoryOptions {
  expenses: AccountNode[];
  incomes: AccountNode[];
  /** ativos e passivos abertos (transferência, pagamento de fatura) */
  own: Account[];
}

export function categoryOptions(accounts: Account[]): CategoryOptions {
  const active = accounts.filter((a) => !a.archived && a.closedOn === null);
  return {
    expenses: accountTree(active.filter((a) => a.category && a.klass === 'EXPENSE')),
    incomes: accountTree(active.filter((a) => a.category && a.klass === 'INCOME')),
    // a mãe "A receber" não se escolhe: o Pix vai para a conta de um devedor (ADR-0048)
    own: active
      .filter((a) => (a.klass === 'ASSET' || a.klass === 'LIABILITY') && !(a.type === 'RECEIVABLE' && a.parentId === null))
      .sort((a, b) => a.position - b.position),
  };
}

const TYPE_LABELS: Record<Account['type'], string> = {
  CHECKING: 'conta corrente',
  SAVINGS: 'poupança',
  PAYMENT: 'conta de pagamento',
  INVESTMENT: 'investimento',
  CASH: 'dinheiro',
  OWN_UNTRACKED: 'conta própria não acompanhada',
  RECEIVABLE: 'valor a receber',
  CREDIT_CARD: 'cartão de crédito',
  LOAN: 'empréstimo',
  CATEGORY: 'categoria',
  SYSTEM: 'sistema',
};

/** "conta corrente", "cartão de crédito"… */
export function accountTypeLabel(type: Account['type']): string {
  return TYPE_LABELS[type];
}

/** Atalhos de teclado das categorias de topo do grupo principal, na ordem da posição. */
export const CATEGORY_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '0', '-'];

/** Um grupo do seletor de categoria. */
export interface PickerGroup {
  title: string;
  /** a classe das categorias criadas ali (nulo: não se cria conta pelo seletor) */
  klass: 'EXPENSE' | 'INCOME' | null;
  nodes: AccountNode[];
  /** o grupo principal leva os atalhos 1–9, 0, - */
  keys: boolean;
}

/**
 * Os grupos do seletor, na ordem da direção do dinheiro: na saída, despesas primeiro; na entrada,
 * receitas. Depois as suas contas (transferência), sem as da própria transação.
 */
export function pickerGroups(options: CategoryOptions, direction: 'IN' | 'OUT', exclude: number[]): PickerGroup[] {
  const expenses: PickerGroup = { title: 'Despesas', klass: 'EXPENSE', nodes: options.expenses, keys: false };
  const incomes: PickerGroup = { title: 'Receitas', klass: 'INCOME', nodes: options.incomes, keys: false };
  const own: PickerGroup = {
    title: 'Suas contas',
    klass: null,
    nodes: options.own.filter((a) => !exclude.includes(a.id)).map((account) => ({ account, children: [], count: 0 })),
    keys: false,
  };
  const [first, second] = direction === 'OUT' ? [expenses, incomes] : [incomes, expenses];
  return [{ ...first, keys: true }, second, own];
}
