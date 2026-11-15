import { HttpTestingController } from '@angular/common/http/testing';

import { ACCOUNTS } from '../api/testing';
import { Account } from '../api/types';
import { normalize } from '../shared/rule-text';
import { categoryOptions } from './accounts';

/**
 * Responde as leituras do plano de contas sob demanda (#558, etapa 8) com as contas dadas, como o servidor responderia:
 * as de topo, as filhas, as suas contas, a busca pelo caminho e a lista por ids (todas, que é um superset).
 */
export function flushAccountRequests(http: HttpTestingController, accounts: Account[] = ACCOUNTS): void {
  const options = categoryOptions(accounts);
  const norm = (t: string) => normalize(t);
  for (const req of http.match((r) => r.url.startsWith('/api/accounts') && r.method === 'GET')) {
    const url = req.request.url;
    const params = req.request.params;
    if (url === '/api/accounts/options/tops') {
      const nodes = params.get('klass') === 'INCOME' ? options.incomes : options.expenses;
      req.flush(nodes.map((n) => ({ account: n.account, children: n.count })));
    } else if (url === '/api/accounts/options/children') {
      const parents = params.getAll('parent')!.map(Number);
      req.flush(accounts.filter((a) => a.parentId !== null && parents.includes(a.parentId) && !a.archived));
    } else if (url === '/api/accounts/options/own') {
      req.flush(options.own);
    } else if (url === '/api/accounts/options/search') {
      const q = norm(params.get('q') ?? '');
      const tokens = q.split(' ');
      const hits: { account: Account; parent: Account | null }[] = [];
      let exact = false;
      const groups = params.get('direction') === 'IN' ? [options.incomes, options.expenses] : [options.expenses, options.incomes];
      const visit = (account: Account, parent: Account | null) => {
        const leaf = norm(account.name);
        const path = parent ? `${norm(parent.name)} ${leaf}` : leaf;
        if (leaf === q || path === q) exact = true;
        if (tokens.every((t) => path.includes(t))) hits.push({ account, parent });
      };
      for (const nodes of groups) {
        for (const n of nodes) {
          visit(n.account, null);
          n.children.forEach((c) => visit(c, n.account));
        }
      }
      options.own.forEach((a) => visit(a, null));
      req.flush({ hits, exact });
    } else if (url === '/api/accounts') {
      req.flush(accounts);
    }
  }
}
