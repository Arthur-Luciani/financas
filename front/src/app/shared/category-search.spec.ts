import { ACCOUNTS, LAZER, account } from '../api/testing';
import { categoryOptions, pickerGroups } from '../ledger/accounts';
import { subcategoryOf } from './category-search';

const SAUDE = account({ id: 20, name: 'Saúde', position: 3 });
const FARMACIA = account({ id: 21, name: 'Farmácia', parentId: 20, position: 1 });
const ALL = [...ACCOUNTS, SAUDE, FARMACIA];

/** A busca em si é do servidor (`AccountsOnDemandFlowTest`); aqui, onde criar uma subcategoria. */
function under(query: string, accounts = ALL) {
  return subcategoryOf(pickerGroups(categoryOptions(accounts), 'OUT', []), query);
}

describe('criar subcategoria pelo texto da busca', () => {
  it('a mãe seguida de um nome novo oferece criar a subcategoria nela', () => {
    expect(under('Lazer Natação')).toEqual({ parent: LAZER, name: 'Natação' });
    expect(under('lazer › Natação livre')).toEqual({ parent: LAZER, name: 'Natação livre' });
    expect(under('Lazer > Natação')).toEqual({ parent: LAZER, name: 'Natação' });
  });

  it('não oferece criar subcategoria quando a filha já existe, sem nome depois da mãe, ou numa mãe que não aceita', () => {
    expect(under('lazer')).toBeNull();
    // receitas de sistema e as suas contas não ganham subcategoria
    expect(under('receitas bônus')).toBeNull();
    expect(under('banco santander poupança')).toBeNull();
  });

  it('a mãe de nome com mais de uma palavra também serve', () => {
    const casa = account({ id: 30, name: 'Casa e Conta', position: 4 });
    const groups = pickerGroups(categoryOptions([...ALL, casa]), 'OUT', []);
    expect(subcategoryOf(groups, 'casa e conta luz')).toEqual({ parent: casa, name: 'luz' });
  });

  it('com mães de nome parecido, vale a de nome mais longo', () => {
    const casa = account({ id: 30, name: 'Casa', position: 4 });
    const praia = account({ id: 31, name: 'Casa de Praia', position: 5 });
    const groups = pickerGroups(categoryOptions([...ALL, casa, praia]), 'OUT', []);
    expect(subcategoryOf(groups, 'casa de praia luz')).toEqual({ parent: praia, name: 'luz' });
    expect(subcategoryOf(groups, 'casa luz')).toEqual({ parent: casa, name: 'luz' });
  });

  it('a mãe com hífen ou barra também serve, e o nome novo fica como foi digitado', () => {
    const bem = account({ id: 30, name: 'Bem-estar', position: 4 });
    const groups = pickerGroups(categoryOptions([...ALL, bem]), 'OUT', []);
    expect(subcategoryOf(groups, 'Bem-estar Pet-shop')).toEqual({ parent: bem, name: 'Pet-shop' });
    expect(subcategoryOf(groups, 'bem estar Yoga')).toEqual({ parent: bem, name: 'Yoga' });
  });
});
