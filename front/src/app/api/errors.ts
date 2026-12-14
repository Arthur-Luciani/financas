import { HttpErrorResponse } from '@angular/common/http';

import { ApiError } from './types';

/** O erro da API como veio (`{code, message}`), ou null se a resposta não é desse formato. */
export function apiError(e: unknown): ApiError | null {
  const body = e instanceof HttpErrorResponse ? e.error : null;
  return body && typeof body === 'object' && typeof body.message === 'string' ? (body as ApiError) : null;
}

/**
 * O Cofre não respondeu: a rede falhou (status 0) ou, pelo `tailscale serve`, o jar está parado e o
 * Tailscale devolve 502, 503 ou 504 (ADR-0023, item 1). Um 503 do próprio Cofre vem com o corpo da API.
 */
export function cofreUnreachable(e: unknown): boolean {
  return e instanceof HttpErrorResponse && (e.status === 0 || ([502, 503, 504].includes(e.status) && !apiError(e)));
}

/** A mensagem para o usuário: a da API, ou uma genérica quando o servidor nem respondeu. */
export function apiMessage(e: unknown): string {
  const error = apiError(e);
  if (error) {
    return error.message;
  }
  return cofreUnreachable(e) ? 'O Cofre não respondeu. Ele está rodando?' : 'Algo deu errado.';
}
