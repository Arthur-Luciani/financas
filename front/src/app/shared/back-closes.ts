import { DOCUMENT, DestroyRef, Injectable, inject } from '@angular/core';
import { Router } from '@angular/router';

import { Viewport } from './viewport';

/** A marca da camada no estado do histórico. */
const KEY = 'cofreCamada';
/** De que instância (carga da página) é a camada: os ids recomeçam a cada uma, e a entrada de outra não é nossa. */
const OWNER = 'cofreCamadaDe';

interface Layer {
  id: number;
  close: () => void;
}

/**
 * O voltar do Android fecha o que está aberto por cima antes de sair da tela (#627). Quem abre por cima (o painel da
 * transação, o `app-dialog`, as folhas) chama `push` ao abrir: uma entrada nova no histórico, com a mesma URL. O
 * voltar volta a ela, e o `popstate` fecha a camada de cima (e as que ficaram por cima da entrada a que se voltou).
 * Fechar pelo × chama o `release` que o `push` devolveu: tira a entrada, para o voltar seguinte não cair num passo
 * vazio.
 *
 * A camada que fechou porque a tela mudou (uma aba, um link de dentro do painel) não pode voltar: desfaria a
 * navegação. A entrada dela fica no histórico, órfã, e o voltar que cai nela passa direto para a de baixo, que tem a
 * mesma URL.
 *
 * Só no celular: no computador, `push` não faz nada e o voltar do navegador continua mudando de tela.
 *
 * As entradas levam a marca da instância (`cofreCamadaDe`): os ids recomeçam a cada carga da página, e a entrada que
 * uma carga anterior deixou no histórico (ou, nos testes, outro `TestBed`) conta como uma entrada comum, abaixo de
 * todas as camadas abertas agora, e não como a camada de mesmo id (#633).
 */
@Injectable({ providedIn: 'root' })
export class BackCloses {
  private readonly viewport = inject(Viewport);
  private readonly router = inject(Router, { optional: true });
  private readonly history: History | null = inject(DOCUMENT).defaultView?.history ?? null;
  private readonly layers: Layer[] = [];
  private nextId = 1;
  private readonly owner = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`;
  /** os `popstate` que o próprio `release` causou, para não fecharem outra camada */
  private ownBacks = 0;

  constructor() {
    const view = inject(DOCUMENT).defaultView;
    if (!view) return;
    const onPop = (): void => this.onPop();
    view.addEventListener('popstate', onPop);
    inject(DestroyRef).onDestroy(() => view.removeEventListener('popstate', onPop));
  }

  /** Abre uma camada que o voltar fecha (`close`); devolve o `release`, para quando ela fecha por outro caminho. */
  push(close: () => void): () => void {
    const history = this.history;
    if (!history || !this.viewport.phone()) {
      return () => undefined;
    }
    const layer: Layer = { id: this.nextId++, close };
    // o estado de quem já está lá (o do roteador) vai junto: voltar a esta entrada não é navegação para ele
    history.pushState({ ...(history.state as object | null), [KEY]: layer.id, [OWNER]: this.owner }, '');
    this.layers.push(layer);
    let released = false;
    return () => {
      if (released) return;
      released = true;
      const at = this.layers.indexOf(layer);
      if (at < 0) return; // já fechada pelo voltar
      this.layers.splice(at, 1);
      // só desfaz a entrada que ainda é a de agora e sem navegação a caminho: voltar levaria à tela anterior
      if (this.current() === layer.id && !this.router?.currentNavigation()) {
        this.ownBacks++;
        history.back();
      }
    };
  }

  /** O voltar chegou: fecha as camadas abertas depois da entrada a que se voltou, a de cima primeiro. */
  private onPop(): void {
    if (this.ownBacks > 0) {
      this.ownBacks--;
      return;
    }
    const here = this.current();
    if (here !== null && !this.layers.some((l) => l.id === here)) {
      // a entrada de uma camada que já fechou: a de baixo tem a mesma URL, e o voltar passa direto
      this.history?.back();
      return;
    }
    while (this.layers.length > 0 && this.layers[this.layers.length - 1].id > (here ?? 0)) {
      this.layers.pop()!.close();
    }
  }

  private current(): number | null {
    const state = this.history?.state as Record<string, unknown> | null;
    const id = state?.[KEY];
    return typeof id === 'number' && state?.[OWNER] === this.owner ? id : null;
  }
}
