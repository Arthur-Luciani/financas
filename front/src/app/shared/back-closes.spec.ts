import { TestBed } from '@angular/core/testing';

import { BackCloses } from './back-closes';
import { fakeViewport } from './viewport.testing';

/** O voltar do Android fecha o que está por cima (#627). */
describe('voltar fecha o de cima', () => {
  let viewport: ReturnType<typeof fakeViewport>;
  let back: BackCloses;
  let length: number;

  /** O voltar do navegador: o `history.back()` é assíncrono, e o `popstate` chega depois. */
  async function pressBack(): Promise<void> {
    history.back();
    await new Promise<void>((resolve) => window.addEventListener('popstate', () => setTimeout(resolve), { once: true }));
  }

  /** Espera o `history.back()` que o próprio release pediu. */
  async function settle(): Promise<void> {
    await new Promise<void>((resolve) => window.addEventListener('popstate', () => setTimeout(resolve), { once: true }));
  }

  beforeEach(() => {
    viewport = fakeViewport(true);
    TestBed.configureTestingModule({ providers: [viewport.provider] });
    back = TestBed.inject(BackCloses);
    length = history.length;
  });

  it('o voltar fecha a camada de cima, uma por vez, e não deixa estado sobrando', async () => {
    const closed: string[] = [];
    back.push(() => closed.push('painel'));
    back.push(() => closed.push('diálogo'));
    expect(history.length).toBe(length + 2);

    await pressBack();
    expect(closed).toEqual(['diálogo']);

    await pressBack();
    expect(closed).toEqual(['diálogo', 'painel']);
  });

  it('fechar pelo × tira a entrada do voltar, sem fechar outra camada', async () => {
    const closed: string[] = [];
    back.push(() => closed.push('painel'));
    const release = back.push(() => closed.push('diálogo'));

    release();
    await settle();
    expect(closed).toEqual([]);
    expect((history.state as Record<string, unknown>)['cofreCamada']).toBeTypeOf('number');

    // o voltar seguinte fecha o painel, não cai num passo vazio
    await pressBack();
    expect(closed).toEqual(['painel']);
  });

  it('o release depois do voltar não volta de novo', async () => {
    const closed: string[] = [];
    const release = back.push(() => closed.push('painel'));
    await pressBack();
    const state = history.state as unknown;

    release();
    expect(closed).toEqual(['painel']);
    expect(history.state).toBe(state);
  });

  it('no computador, não mexe no histórico', () => {
    viewport.phone.set(false);
    const closed: string[] = [];

    const release = back.push(() => closed.push('painel'));
    release();

    expect(history.length).toBe(length);
    expect(closed).toEqual([]);
  });

  it('a camada que fechou porque a tela mudou não volta; o voltar que cai na entrada dela passa direto', async () => {
    const closed: string[] = [];
    const release = back.push(() => closed.push('painel'));
    // a tela mudou: o roteador pôs a entrada dele por cima
    history.pushState({ navigationId: 2 }, '');
    release();
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(history.state).toEqual({ navigationId: 2 });

    await pressBack(); // cai na entrada órfã, que volta mais uma
    await vi.waitFor(() => expect(history.state ?? {}).not.toHaveProperty('cofreCamada'));
    expect(closed).toEqual([]);
  });
});
