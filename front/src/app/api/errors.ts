import { HttpErrorResponse } from '@angular/common/http';

import { ApiError } from './types';

/** O erro da API como veio (`{code, message}`), ou null se a resposta não é desse formato. */
export function apiError(e: unknown): ApiError | null {
  const body = e instanceof HttpErrorResponse ? e.error : null;
  return body && typeof body === 'object' && typeof body.message === 'string' ? (body as ApiError) : null;
}

/** A mensagem para o usuário: a da API, ou uma genérica quando o servidor nem respondeu. */
export function apiMessage(e: unknown): string {
  const error = apiError(e);
  if (error) {
    return error.message;
  }
  return e instanceof HttpErrorResponse && e.status === 0 ? 'O Cofre não respondeu. Ele está rodando?' : 'Algo deu errado.';
}
