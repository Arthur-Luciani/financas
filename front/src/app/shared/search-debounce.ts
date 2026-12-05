import { Signal } from '@angular/core';
import { toObservable } from '@angular/core/rxjs-interop';
import { Observable, debounce, distinctUntilChanged, of, timer } from 'rxjs';

/** Quanto a busca espera a pessoa parar de digitar antes de pedir ao servidor. */
const SEARCH_DELAY_MS = 250;

/**
 * O texto da busca como o servidor deve recebê-lo: a primeira leitura e o campo esvaziado passam na hora, e o que
 * se digita espera uma pausa (#558, etapa 7). Chamar no construtor (usa o contexto de injeção).
 */
export function debouncedSearch(query: Signal<string>): Observable<string> {
  return toObservable(query).pipe(
    debounce((q) => (q === '' ? of(0) : timer(SEARCH_DELAY_MS))),
    distinctUntilChanged(),
  );
}
