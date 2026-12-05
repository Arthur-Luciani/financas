import { HttpTestingController } from '@angular/common/http/testing';

import { PayeeOption } from '../api/types';
import { normalize } from './rule-text';

/**
 * Responde as leituras do seletor de favorecido sob demanda (#573) com os favorecidos dados, como o servidor
 * responderia: por ids, na ordem pedida; com busca, os que casam pelo nome ou pelo apelido, dos mais usados aos menos;
 * sem nada, os mais usados (com transação) até o limite. O total é o de todos.
 */
export function flushPayeeRequests(http: HttpTestingController, options: PayeeOption[]): void {
  for (const req of http.match((r) => r.url === '/api/payees/options' && r.method === 'GET')) {
    const params = req.request.params;
    const limit = Number(params.get('limit') ?? '10');
    const byCount = (a: PayeeOption, b: PayeeOption): number => b.count - a.count || a.name.localeCompare(b.name, 'pt-BR');
    let items: PayeeOption[];
    if (params.get('ids')) {
      const ids = params.get('ids')!.split(',').map(Number);
      items = ids.map((id) => options.find((o) => o.id === id)).filter((o): o is PayeeOption => !!o);
    } else if (params.get('q')) {
      const q = normalize(params.get('q')!);
      items = options
        .filter((o) => normalize(o.name).includes(q) || normalize(o.alias).includes(q))
        .sort(byCount)
        .slice(0, limit);
    } else {
      items = options
        .filter((o) => o.count > 0)
        .sort(byCount)
        .slice(0, limit);
    }
    req.flush({ items, total: options.length });
  }
}
