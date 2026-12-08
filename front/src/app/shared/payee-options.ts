import { Injectable, inject, signal } from '@angular/core';
import { Observable, catchError, of, tap } from 'rxjs';

import { ClassificationApi } from '../api/classification-api';
import { PayeeOption, PayeeOptions } from '../api/types';

/** Quantos ids por pedido (o teto do servidor). */
const CHUNK = 100;
/** Quantos mais usados o seletor mostra sem busca. */
export const MOST_USED = 10;
/** Quantos achados a busca traz. */
export const SEARCH_LIMIT = 20;

/**
 * Os favorecidos do seletor, sob demanda (#573): os mais usados, a busca no servidor e o nome do escolhido por id. O
 * nome é um cache por id, como o das contas (`AccountStore`): `get` e `name` de um favorecido que ainda não veio juntam
 * os ids que faltam e os buscam em lote (`GET /api/payees/options?ids=…`). Quem abre um diálogo com o seletor chama
 * `refresh`, para um apelido trocado em Favorecidos não ficar velho.
 */
@Injectable({ providedIn: 'root' })
export class PayeeOptionsStore {
  private readonly api = inject(ClassificationApi);

  private readonly byId = signal<ReadonlyMap<number, PayeeOption>>(new Map());
  /** os ids pedidos (ou recebidos) desde o último `refresh`: veio ou não, não se pedem de novo até lá */
  private readonly asked = new Set<number>();
  private waiting = new Set<number>();
  private scheduled = false;

  /** O favorecido no cache; o que não veio (ou não foi renovado desde o `refresh`) se pede junto com os outros. */
  get(id: number | null | undefined): PayeeOption | undefined {
    if (id === null || id === undefined) {
      return undefined;
    }
    // o que não foi pedido desde o último `refresh` se pede de novo; até chegar, fica o nome que já se tinha
    this.want(id);
    return this.byId().get(id);
  }

  /** O nome mostrado; vazio para desconhecido (ou ainda a caminho). */
  name(id: number | null | undefined): string {
    return this.get(id)?.name ?? '';
  }

  /** Os mais usados, com o total do cadastro; os que vierem entram no cache. */
  mostUsed(): Observable<PayeeOptions> {
    return this.api.payeeOptions({ limit: MOST_USED }).pipe(tap((r) => this.put(r.items)));
  }

  /** Os que casam com o texto; os que vierem entram no cache. */
  search(q: string): Observable<PayeeOptions> {
    return this.api.payeeOptions({ q, limit: SEARCH_LIMIT }).pipe(tap((r) => this.put(r.items)));
  }

  /** Esquece os pedidos feitos: só os nomes lidos depois disso voltam a ser pedidos (os outros ficam onde estão). */
  refresh(): void {
    this.asked.clear();
  }

  private put(options: PayeeOption[]): void {
    if (options.length === 0) {
      return;
    }
    this.byId.update((current) => {
      const next = new Map(current);
      for (const o of options) {
        next.set(o.id, o);
        this.asked.add(o.id);
      }
      return next;
    });
  }

  /** Junta os ids que faltam e os pede num lote, depois do que está sendo renderizado agora. */
  private want(id: number): void {
    if (this.asked.has(id)) {
      return;
    }
    this.asked.add(id);
    this.waiting.add(id);
    if (this.scheduled) {
      return;
    }
    this.scheduled = true;
    queueMicrotask(() => {
      this.scheduled = false;
      const batch = [...this.waiting];
      this.waiting = new Set();
      for (let i = 0; i < batch.length; i += CHUNK) {
        const chunk = batch.slice(i, i + CHUNK);
        this.api
          .payeeOptions({ ids: chunk })
          .pipe(
            catchError(() => {
              // falhou: a próxima leitura tenta de novo
              chunk.forEach((x) => this.asked.delete(x));
              return of(null);
            }),
          )
          .subscribe((r) => r && this.put(r.items));
      }
    });
  }
}
