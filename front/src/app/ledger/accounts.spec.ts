import { ACCOUNTS, CINEMA, CORRENTE, FUTEBOL, LAZER, MERCADO, PROPRIAS, RECEITAS, RENDIMENTOS, account } from '../api/testing';
import {
  CATEGORY_KEYS,
  accountLabel,
  accountTree,
  categoryOptions,
  inClassSign,
  pickerGroups,
  receivableAccounts,
  trackedAccounts,
} from './accounts';

describe('sinal da classe', () => {
  it('ativo e despesa ficam como vêm do livro', () => {
    expect(inClassSign(-87.4, 'ASSET')).toBe(-87.4);
    expect(inClassSign(87.4, 'EXPENSE')).toBe(87.4);
  });

  it('passivo, receita e patrimônio crescem no negativo: na tela, invertidos', () => {
    expect(inClassSign(-120, 'LIABILITY')).toBe(120);
    expect(inClassSign(-4100, 'INCOME')).toBe(4100);
    expect(inClassSign(-1234.56, 'EQUITY')).toBe(1234.56);
  });

  it('zero não vira "-0"', () => {
    expect(Object.is(inClassSign(0, 'INCOME'), 0)).toBe(true);
  });
});

describe('árvore de contas', () => {
  it('monta mães e filhas da lista plana, na ordem da posição', () => {
    const shuffled = [CINEMA, FUTEBOL, LAZER, MERCADO];
    const tree = accountTree(shuffled);

    expect(tree.map((n) => n.account.name)).toEqual(['Mercado', 'Lazer']);
    expect(tree[1].children.map((c) => c.name)).toEqual(['Futebol', 'Cinema']);
  });

  it('rótulo com a mãe; conta desconhecida sem rótulo', () => {
    const byId = new Map(ACCOUNTS.map((a) => [a.id, a]));

    expect(accountLabel(byId, FUTEBOL.id)).toBe('Lazer › Futebol');
    expect(accountLabel(byId, MERCADO.id)).toBe('Mercado');
    expect(accountLabel(byId, 999)).toBe('');
    expect(accountLabel(byId, null)).toBe('');
  });
});

describe('opções para classificar', () => {
  it('despesas em árvore, receitas (com as de sistema) e as suas contas', () => {
    const options = categoryOptions(ACCOUNTS);

    expect(options.expenses.map((n) => n.account.name)).toEqual(['Mercado', 'Lazer']);
    expect(options.expenses[1].children.map((c) => c.name)).toEqual(['Futebol', 'Cinema']);
    expect(options.incomes.map((n) => n.account.id)).toEqual([RECEITAS.id, RENDIMENTOS.id]);
    expect(options.own.map((a) => a.id)).toEqual([CORRENTE.id, PROPRIAS.id]);
  });

  it('arquivadas, encerradas e "A classificar"/"Saldo inicial" ficam de fora', () => {
    const archived = account({ id: 20, name: 'Antiga', archived: true });
    const archivedChild = account({ id: 21, name: 'Filha arquivada', parentId: LAZER.id, archived: true });
    const closed = account({ id: 22, name: 'Poupança velha', klass: 'ASSET', type: 'SAVINGS', category: false, closedOn: '2026-01-31' });
    const options = categoryOptions([...ACCOUNTS, archived, archivedChild, closed]);

    expect(options.expenses.map((n) => n.account.id)).not.toContain(archived.id);
    expect(options.expenses[1].children.map((c) => c.id)).not.toContain(archivedChild.id);
    expect(options.own.map((a) => a.id)).not.toContain(closed.id);
    expect(options.own.map((a) => a.system)).not.toContain('SUSPENSE');
  });
});

describe('contas acompanhadas', () => {
  it('ativos e passivos de verdade, sem as contas de sistema', () => {
    const card = account({ id: 30, name: 'Cartão', klass: 'LIABILITY', type: 'CREDIT_CARD', category: false });

    expect(trackedAccounts([...ACCOUNTS, card]).map((a) => a.id)).toEqual([CORRENTE.id, card.id]);
  });
});

describe('grupos do seletor', () => {
  it('na saída, despesas primeiro e com os atalhos; na entrada, receitas primeiro', () => {
    const options = categoryOptions(ACCOUNTS);

    const out = pickerGroups(options, 'OUT', []);
    expect(out.map((g) => g.title)).toEqual(['Despesas', 'Receitas', 'Suas contas']);
    expect(out[0].keys).toBe(true);
    expect(pickerGroups(options, 'IN', []).map((g) => g.title)).toEqual(['Receitas', 'Despesas', 'Suas contas']);
    expect(CATEGORY_KEYS[0]).toBe('1');
  });

  it('a conta da própria transação não aparece em "Suas contas"', () => {
    const groups = pickerGroups(categoryOptions(ACCOUNTS), 'OUT', [CORRENTE.id]);

    expect(groups[2].nodes.map((n) => n.account.id)).toEqual([PROPRIAS.id]);
  });
});

describe('contas a receber', () => {
  const mae = account({ id: 70, name: 'A receber', klass: 'ASSET', type: 'RECEIVABLE', category: false });
  const filha = account({ id: 71, name: 'Ana e Bruno', klass: 'ASSET', type: 'RECEIVABLE', category: false, parentId: 70 });

  it('o seletor mostra as filhas e não a mãe', () => {
    const ids = categoryOptions([...ACCOUNTS, mae, filha]).own.map((a) => a.id);
    expect(ids).toContain(filha.id);
    expect(ids).not.toContain(mae.id);
  });

  it('receivableAccounts lista só as filhas abertas, por nome', () => {
    const arquivada = account({ ...filha, id: 72, name: 'Antiga', archived: true });
    expect(receivableAccounts([mae, filha, arquivada]).map((a) => a.name)).toEqual(['Ana e Bruno']);
  });
});
