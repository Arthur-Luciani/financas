import { CATALOGS, PHONE_TABS, VIEWS, screenMove } from './navigation';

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

/** A troca de tela (#643): deslizar entre as abas do celular, cruzar no resto, nada na mesma tela. */
describe('screenMove', () => {
  it('na mesma tela (outro mês), não anima, no celular e no computador', () => {
    expect(screenMove('mes', 'mes', true, true)).toBe('none');
    expect(screenMove('mes', 'mes', true, false)).toBe('none');
  });

  it('entre abas, desliza na ordem delas: para a direita é para a frente', () => {
    expect(screenMove('mes', 'revisar', false, true)).toBe('forward');
    expect(screenMove('revisar', 'explorar', false, true)).toBe('forward');
    expect(screenMove('mes', 'explorar', false, true)).toBe('forward');
    expect(screenMove('explorar', 'mes', false, true)).toBe('backward');
    expect(screenMove('revisar', 'mes', false, true)).toBe('backward');
  });

  it('a mesma aba com outra rota (revisar e revisar/:mês) cruza', () => {
    expect(screenMove('revisar', 'revisar', false, true)).toBe('cross');
  });

  it('fora das abas (do Explorar para Transações, o ‹), cruza', () => {
    expect(screenMove('explorar', 'transacoes', false, true)).toBe('cross');
    expect(screenMove('transacoes', 'explorar', false, true)).toBe('cross');
  });

  it('no computador, cruza sempre', () => {
    expect(screenMove('mes', 'revisar', false, false)).toBe('cross');
  });
});
