import { CATALOGS, PHONE_TABS, VIEWS } from './navigation';

/** O menu por tipos de tela (ADR-0027, item 2): as Visões e os Cadastros. */
describe('menu', () => {
  it('as Visões, na ordem do protótipo', () => {
    expect(VIEWS.map((n) => n.label)).toEqual(['Contas', 'Mês', 'Transações', 'Recorrentes', 'Tendências']);
    expect(VIEWS.map((n) => n.path)).toEqual(['/contas', '/mes', '/transacoes', '/recorrentes', '/tendencias']);
  });

  it('os Cadastros: Categorias e O que o Cofre aprendeu', () => {
    expect(CATALOGS.map((n) => n.label)).toEqual(['Categorias', 'O que o Cofre aprendeu']);
    expect(CATALOGS.map((n) => n.path)).toEqual(['/categorias', '/aprendido']);
  });

  it('as abas do celular: Mês, Revisar e Explorar; as Contas não são aba', () => {
    expect(PHONE_TABS.map((n) => n.label)).toEqual(['Mês', 'Revisar', 'Explorar']);
    expect(PHONE_TABS.map((n) => n.path)).toEqual(['/mes', '/revisar', '/explorar']);
  });
});
