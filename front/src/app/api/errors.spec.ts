import { HttpErrorResponse } from '@angular/common/http';

import { apiMessage, cofreUnreachable } from './errors';

function failure(status: number, error: unknown = null): HttpErrorResponse {
  return new HttpErrorResponse({ status, error });
}

describe('apiMessage', () => {
  it('status 0 (a rede falhou): o Cofre não respondeu', () => {
    expect(cofreUnreachable(failure(0))).toBe(true);
    expect(apiMessage(failure(0))).toBe('O Cofre não respondeu. Ele está rodando?');
  });

  it('502, 503 e 504 do tailscale serve com o jar parado: o Cofre não respondeu', () => {
    for (const status of [502, 503, 504]) {
      const error = failure(status, 'Bad Gateway');
      expect(cofreUnreachable(error)).toBe(true);
      expect(apiMessage(error)).toBe('O Cofre não respondeu. Ele está rodando?');
    }
  });

  it('um 503 do próprio Cofre traz a mensagem da API', () => {
    const error = failure(503, { code: 'SOURCE', message: 'a caixa não respondeu' });
    expect(cofreUnreachable(error)).toBe(false);
    expect(apiMessage(error)).toBe('a caixa não respondeu');
  });

  it('outro erro sem corpo da API: genérico', () => {
    expect(cofreUnreachable(failure(500))).toBe(false);
    expect(apiMessage(failure(500))).toBe('Algo deu errado.');
  });
});
