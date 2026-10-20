import { Signal, effect, inject, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { map } from 'rxjs';

/** Itens por página em todas as listas paginadas. */
export const PAGE_SIZE = 50;

/** Quantas páginas tem uma lista de `total` itens (no mínimo 1). */
export function pageCount(total: number, size = PAGE_SIZE): number {
  return Math.max(1, Math.ceil(total / size));
}

/** A página `page` (começa em 1) de `items`. */
export function pageSlice<T>(items: readonly T[], page: number, size = PAGE_SIZE): T[] {
  return items.slice((page - 1) * size, page * size);
}

/** A página `page` limitada ao que existe. */
export function clampPage(page: number, pages: number): number {
  return Math.min(Math.max(1, page), pages);
}

/**
 * Os botões de página de `‹ 1 2 3 … 9 ›`: a primeira, a última, a atual com uma vizinha de cada
 * lado, e `null` onde há reticências (só quando esconde mais de uma página).
 */
export function pageItems(page: number, pages: number): (number | null)[] {
  const wanted = new Set([1, pages, page - 1, page, page + 1].filter((p) => p >= 1 && p <= pages));
  const sorted = [...wanted].sort((a, b) => a - b);
  const items: (number | null)[] = [];
  for (const [i, p] of sorted.entries()) {
    const previous = sorted[i - 1];
    if (previous !== undefined && p - previous === 2) items.push(previous + 1);
    else if (previous !== undefined && p - previous > 2) items.push(null);
    items.push(p);
  }
  return items;
}

/** A página aberta, guardada na URL (`?pagina=2`): voltar e avançar do navegador valem. */
export interface UrlPage {
  /** a página pedida na URL, 1 se não há */
  readonly page: Signal<number>;
  /** vai para a página; a 1 tira o parâmetro da URL */
  go(page: number): void;
}

/** Lê e grava `?pagina=` da rota atual, sem mexer nos outros parâmetros. Chamar no construtor. */
export function urlPage(): UrlPage {
  const route = inject(ActivatedRoute);
  const router = inject(Router);
  const page = toSignal(
    route.queryParamMap.pipe(
      map((params) => {
        const n = Number(params.get('pagina'));
        return Number.isInteger(n) && n > 1 ? n : 1;
      }),
    ),
    { initialValue: 1 },
  );
  return {
    page,
    go: (p) => void router.navigate([], { relativeTo: route, queryParams: { pagina: p > 1 ? p : null }, queryParamsHandling: 'merge' }),
  };
}

/** Volta para a página 1 quando `key` muda (mês, busca, filtro), menos na primeira vez. Chamar no construtor. */
export function resetPageOnChange(url: UrlPage, key: () => unknown): void {
  let previous: unknown;
  let first = true;
  effect(() => {
    const current = key();
    untracked(() => {
      if (!first && current !== previous) url.go(1);
      first = false;
      previous = current;
    });
  });
}
