import { CATALOGS, VIEWS } from './navigation';

/** O menu por tipos de tela (ADR-0027, item 2): as Visões e os Cadastros. */
describe('menu', () => {
  it('as Visões, na ordem do protótipo', () => {
    expect(VIEWS.map((n) => n.label)).toEqual(['Início', 'Mês', 'Transações', 'Recorrentes', 'Tendências']);
    expect(VIEWS.map((n) => n.path)).toEqual(['/inicio', '/mes', '/transacoes', '/recorrentes', '/tendencias']);
  });

  it('os Cadastros: Categorias e O que o Cofre aprendeu', () => {
    expect(CATALOGS.map((n) => n.label)).toEqual(['Categorias', 'O que o Cofre aprendeu']);
    expect(CATALOGS.map((n) => n.path)).toEqual(['/categorias', '/aprendido']);
  });
});
