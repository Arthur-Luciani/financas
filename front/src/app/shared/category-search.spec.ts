import { ACCOUNTS, CINEMA, CORRENTE, FUTEBOL, LAZER, MERCADO, RECEITAS, account } from '../api/testing';
import { categoryOptions, pickerGroups } from '../ledger/accounts';
import { searchCategories } from './category-search';

const SAUDE = account({ id: 20, name: 'Saúde', position: 3 });
const FARMACIA = account({ id: 21, name: 'Farmácia', parentId: 20, position: 1 });
const ALL = [...ACCOUNTS, SAUDE, FARMACIA];

function search(query: string, direction: 'IN' | 'OUT' = 'OUT') {
  return searchCategories(pickerGroups(categoryOptions(ALL), direction, []), query);
}

const ids = (query: string) => search(query).hits.map((h) => h.account.id);

describe('busca de categoria pelo caminho', () => {
  it('acha a subcategoria pelo nome, sem acento, com a mãe', () => {
    const { hits } = search('farm');
    expect(hits.map((h) => [h.parent?.name, h.account.name])).toEqual([['Saúde', 'Farmácia']]);
  });

  it('acha pelo caminho inteiro: um pedaço da mãe e um da filha', () => {
    expect(ids('sau farm')).toEqual([FARMACIA.id]);
    expect(ids('Saúde › Farmácia')).toEqual([FARMACIA.id]);
    expect(ids('lazer cin')).toEqual([CINEMA.id]);
  });

  it('o nome da mãe traz a mãe e as filhas, na ordem de Categorias', () => {
    expect(ids('lazer')).toEqual([LAZER.id, FUTEBOL.id, CINEMA.id]);
  });

  it('receitas e suas contas entram na busca', () => {
    expect(ids('receit')).toEqual([RECEITAS.id]);
    expect(ids('santander')).toEqual([CORRENTE.id]);
  });

  it('nada achado: sem resultado e sem nome exato', () => {
    const r = search('natação');
    expect(r.hits).toEqual([]);
    expect(r.exact).toBe(false);
    expect(r.under).toBeNull();
  });

  it('o nome exato de uma categoria ou subcategoria marca o exato (não oferece criar)', () => {
    expect(search('mercado').exact).toBe(true);
    expect(search('futebol').exact).toBe(true);
    expect(search('lazer futebol').exact).toBe(true);
    expect(search('fut').exact).toBe(false);
  });

  it('a mãe seguida de um nome novo oferece criar a subcategoria nela', () => {
    expect(search('Lazer Natação').under).toEqual({ parent: LAZER, name: 'Natação' });
    expect(search('lazer › Natação livre').under).toEqual({ parent: LAZER, name: 'Natação livre' });
    expect(search('Lazer > Natação').under).toEqual({ parent: LAZER, name: 'Natação' });
  });

  it('não oferece criar subcategoria quando a filha já existe, sem nome depois da mãe, ou numa mãe que não aceita', () => {
    expect(search('lazer futebol').under).toBeNull();
    expect(search('lazer').under).toBeNull();
    // receitas de sistema e as suas contas não ganham subcategoria
    expect(search('receitas bônus').under).toBeNull();
    expect(search('banco santander poupança').under).toBeNull();
  });

  it('a mãe de nome com mais de uma palavra também serve', () => {
    const casa = account({ id: 30, name: 'Casa e Conta', position: 4 });
    const groups = pickerGroups(categoryOptions([...ALL, casa]), 'OUT', []);
    expect(searchCategories(groups, 'casa e conta luz').under).toEqual({ parent: casa, name: 'luz' });
  });

  it('com mães de nome parecido, vale a de nome mais longo', () => {
    const casa = account({ id: 30, name: 'Casa', position: 4 });
    const praia = account({ id: 31, name: 'Casa de Praia', position: 5 });
    const groups = pickerGroups(categoryOptions([...ALL, casa, praia]), 'OUT', []);
    expect(searchCategories(groups, 'casa de praia luz').under).toEqual({ parent: praia, name: 'luz' });
    expect(searchCategories(groups, 'casa luz').under).toEqual({ parent: casa, name: 'luz' });
  });

  it('a mãe com hífen ou barra também serve, e o nome novo fica como foi digitado', () => {
    const bem = account({ id: 30, name: 'Bem-estar', position: 4 });
    const groups = pickerGroups(categoryOptions([...ALL, bem]), 'OUT', []);
    expect(searchCategories(groups, 'Bem-estar Pet-shop').under).toEqual({ parent: bem, name: 'Pet-shop' });
    expect(searchCategories(groups, 'bem estar Yoga').under).toEqual({ parent: bem, name: 'Yoga' });
  });

  it('busca vazia não acha nada', () => {
    expect(search('  ').hits).toEqual([]);
  });

  it('a mercado de topo vem como categoria sem mãe', () => {
    expect(search('merc').hits).toEqual([{ account: MERCADO, parent: null }]);
  });
});
