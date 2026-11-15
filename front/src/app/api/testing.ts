import { Account, Entry, Outcome, PayeeEntry, PayeePage, Transaction } from './types';

/**
 * Dados de teste do contrato (só os specs importam): cada construtor devolve um valor completo e
 * o teste muda o que precisa.
 */

export function account(over: Partial<Account> & { id: number; name: string }): Account {
  return {
    klass: 'EXPENSE',
    type: 'CATEGORY',
    category: true,
    parentId: null,
    position: over.id,
    archived: false,
    system: null,
    openedOn: null,
    closedOn: null,
    institution: null,
    identification: null,
    ...over,
  };
}

export const CORRENTE = account({ id: 1, name: 'Banco Santander', klass: 'ASSET', type: 'CHECKING', category: false });
export const A_CLASSIFICAR = account({
  id: 2,
  name: 'A classificar',
  klass: 'EQUITY',
  type: 'SYSTEM',
  category: false,
  system: 'SUSPENSE',
});
export const SALDO_INICIAL = account({
  id: 3,
  name: 'Saldo inicial',
  klass: 'EQUITY',
  type: 'SYSTEM',
  category: false,
  system: 'OPENING_BALANCE',
});
export const PROPRIAS = account({
  id: 4,
  name: 'Contas próprias não acompanhadas',
  klass: 'ASSET',
  type: 'OWN_UNTRACKED',
  category: false,
  system: 'OWN_UNTRACKED',
});
export const RECEITAS = account({ id: 5, name: 'Receitas', klass: 'INCOME', system: 'INCOME' });
export const RENDIMENTOS = account({ id: 6, name: 'Rendimentos', klass: 'INCOME', system: 'YIELD' });
export const MERCADO = account({ id: 10, name: 'Mercado', position: 1 });
export const LAZER = account({ id: 11, name: 'Lazer', position: 2 });
export const FUTEBOL = account({ id: 12, name: 'Futebol', parentId: 11, position: 1 });
export const CINEMA = account({ id: 13, name: 'Cinema', parentId: 11, position: 2 });

export const ACCOUNTS: Account[] = [
  CORRENTE,
  A_CLASSIFICAR,
  SALDO_INICIAL,
  PROPRIAS,
  RECEITAS,
  RENDIMENTOS,
  MERCADO,
  LAZER,
  FUTEBOL,
  CINEMA,
];

export function entry(over: Partial<Entry> & { id: number; accountId: number; amount: number }): Entry {
  return {
    accountClass: 'ASSET',
    accountType: 'CHECKING',
    accountSystem: null,
    postedOn: '2026-08-05',
    status: 'POSTED',
    role: 'COUNTER',
    channel: null,
    description: null,
    counterparty: null,
    ...over,
  };
}

/** O fato na corrente: Pix de R$ 60 para Pessoa Exemplo. */
export function fact(over: Partial<Entry> = {}): Entry {
  return entry({
    id: 100,
    accountId: CORRENTE.id,
    amount: -60,
    role: 'FACT',
    channel: 'PIX',
    description: 'PIX ENVIADO',
    counterparty: {
      name: 'Pessoa Exemplo',
      document: '***.123.456-**',
      personType: 'INDIVIDUAL',
      bank: null,
      branch: null,
      accountNumber: null,
    },
    ...over,
  });
}

/** A contrapartida numa conta (por padrão, "A classificar"). */
export function counter(accountId = A_CLASSIFICAR.id, amount = 60, over: Partial<Entry> = {}): Entry {
  const a = ACCOUNTS.find((x) => x.id === accountId)!;
  return entry({ id: 101, accountId, amount, accountClass: a.klass, accountType: a.type, accountSystem: a.system, ...over });
}

/** Um Pix de R$ 60 para Pessoa Exemplo, pendente de classificação. */
export function transaction(over: Partial<Transaction> = {}): Transaction {
  return {
    id: 1,
    date: '2026-08-05',
    title: null,
    note: null,
    extraordinary: false,
    source: null,
    pending: true,
    natures: [{ nature: 'PENDING', amount: 60 }],
    entries: [fact(), counter()],
    ...over,
  };
}

/** O que uma decisão gravou, como o back devolve (#476): por padrão, "só esta" sem categoria. */
export function outcome(over: Partial<Outcome> = {}): Outcome {
  return {
    kind: 'ONLY_THIS',
    fromAccountId: null,
    accountId: null,
    title: null,
    extraordinary: false,
    payeeName: null,
    rule: null,
    along: 0,
    ...over,
  };
}

/** A resposta de `GET /api/payees`: uma página só, com todos os dados (#558, etapa 7). */
export function payeePage(items: Partial<PayeeEntry>[] = []): PayeePage {
  return { items: items as PayeeEntry[], total: items.length, offset: 0, mergeCount: 0, general: { items: [], total: 0 } };
}
