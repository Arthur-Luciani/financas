import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { FUTEBOL, LAZER, MERCADO } from '../api/testing';
import { AccountStore } from './account-store';

/** O cache de nomes por id (#558, etapa 8): pede em lote só o que falta, uma vez, e renova a cada alteração. */
describe('AccountStore', () => {
  let http: HttpTestingController;
  let store: AccountStore;

  const idsOf = (req: { request: { params: { getAll(k: string): string[] | null } } }) => req.request.params.getAll('ids');

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(AccountStore);
  });

  it('junta os ids que faltam num pedido só, e não pede de novo o que já pediu', async () => {
    expect(store.label(FUTEBOL.id)).toBe('');
    expect(store.get(MERCADO.id)).toBeUndefined();
    expect(store.label(FUTEBOL.id)).toBe('');
    await Promise.resolve();

    const pedidos = http.match((r) => r.url === '/api/accounts');
    expect(pedidos).toHaveLength(1);
    expect([...idsOf(pedidos[0])!].sort()).toEqual([String(FUTEBOL.id), String(MERCADO.id)].sort());
    // o servidor devolve a conta e a mãe
    pedidos[0].flush([FUTEBOL, LAZER, MERCADO]);

    expect(store.label(FUTEBOL.id)).toBe('Lazer › Futebol');
    expect(store.categoryLabel(MERCADO.id)).toBe('Mercado');
    expect(store.categoryLabel(null)).toBe('Sem categoria');
    await Promise.resolve();
    http.expectNone((r) => r.url === '/api/accounts');
  });

  it('toda alteração de conta renova o que está no cache e sobe a version', async () => {
    store.put([MERCADO]);
    const antes = store.version();

    store.update(MERCADO.id, { name: 'Supermercado' }).subscribe();
    http.expectOne((r) => r.method === 'PATCH').flush({ account: { ...MERCADO, name: 'Supermercado' }, changeSetId: 1 });

    expect(store.version()).toBe(antes + 1);
    const renova = http.expectOne((r) => r.method === 'GET' && r.url === '/api/accounts');
    expect(idsOf(renova)).toEqual([String(MERCADO.id)]);
    renova.flush([{ ...MERCADO, name: 'Supermercado' }]);
    expect(store.label(MERCADO.id)).toBe('Supermercado');
  });
});
