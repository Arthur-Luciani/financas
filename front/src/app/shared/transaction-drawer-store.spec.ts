import { TestBed } from '@angular/core/testing';

import { TransactionDrawerStore } from './transaction-drawer-store';

/** O painel abre e fecha pela View Transition (#458): a mudança chega no quadro dela, e quem pede em seguida a encontra. */
describe('TransactionDrawerStore com a transição do painel', () => {
  const doc = document as unknown as { startViewTransition?: unknown };
  let callbacks: (() => void)[];
  let store: TransactionDrawerStore;

  beforeEach(() => {
    window.matchMedia = ((query: string) => ({ matches: query === '(min-width: 1100px)' })) as unknown as typeof window.matchMedia;
    callbacks = [];
    doc.startViewTransition = (callback: () => void) => {
      callbacks.push(callback);
      return {
        finished: new Promise(() => undefined),
        ready: Promise.resolve(),
        updateCallbackDone: Promise.resolve(),
        skipTransition: () => undefined,
      };
    };
    const content = document.createElement('main');
    content.className = 'content';
    document.body.append(content);
    store = TestBed.inject(TransactionDrawerStore);
  });

  afterEach(() => {
    delete doc.startViewTransition;
    delete (window as { matchMedia?: unknown }).matchMedia;
    document.documentElement.removeAttribute('data-painel-vt');
    document.body.replaceChildren();
  });

  it('abre no quadro da transição', () => {
    store.open(5, [5, 6]);
    expect(store.transactionId()).toBeNull();
    callbacks[0]();
    expect(store.transactionId()).toBe(5);
    expect(store.ids()).toEqual([5, 6]);
  });

  it('fechar logo depois de abrir encontra o painel aberto e o fecha no quadro seguinte', () => {
    store.open(5, [5]);
    store.close();
    expect(store.transactionId()).toBe(5);
    callbacks[1]();
    expect(store.transactionId()).toBeNull();
    expect(store.ids()).toEqual([]);
  });

  it('abrir de novo com o painel já aberto troca de transação na hora, sem outra transição', () => {
    store.open(5, [5, 6]);
    store.open(6, [5, 6]);
    expect(store.transactionId()).toBe(6);
    expect(callbacks).toHaveLength(1);
  });

  it('com o painel aberto, fechar fecha uma vez só', () => {
    store.open(5, [5]);
    callbacks[0]();
    store.close();
    store.close();
    expect(callbacks).toHaveLength(2);
    callbacks[1]();
    expect(store.transactionId()).toBeNull();
  });
});
