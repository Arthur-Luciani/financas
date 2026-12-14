import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

import { CATALOGS, NavItem, PHONE_TABS, VIEWS } from '../shared/navigation';
import { PageHeader } from '../shared/ui/page-header';

/** As Visões que não são aba do celular: o Mês já está embaixo. */
const OTHER_VIEWS = VIEWS.filter((v) => !PHONE_TABS.some((t) => t.path === v.path));

/**
 * O Explorar (#627): no celular, o caminho para as telas que não são aba. Nesta versão, uma lista de links para as
 * Visões, os Cadastros e o Sistema; os cartões com informação viva e a busca vêm depois (docs/plan/celular.md,
 * etapa 7). No computador, a rota existe só para um link do celular não cair no Início.
 */
@Component({
  selector: 'app-explore-page',
  imports: [PageHeader, RouterLink],
  template: `
    <div class="page">
      <app-page-header title="Explorar" />
      @for (g of groups; track g.title) {
        <section>
          <h2 class="section-title">{{ g.title }}</h2>
          <nav class="card links" [attr.aria-label]="g.title">
            @for (n of g.items; track n.path) {
              <a class="link" [routerLink]="n.path">
                <span>{{ n.label }}</span>
                <span class="chevron" aria-hidden="true">›</span>
              </a>
            }
          </nav>
        </section>
      }
    </div>
  `,
  styles: `
    section {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    h2 {
      margin: 0;
    }
    .links {
      display: flex;
      flex-direction: column;
      padding: 0;
    }
    .link {
      display: flex;
      align-items: center;
      justify-content: space-between;
      min-height: 48px;
      padding: 0 16px;
      color: var(--ink);
      font-size: var(--text-lg);
      text-decoration: none;
    }
    .link + .link {
      border-top: 1px solid var(--line);
    }
    .link:hover {
      background: var(--hover);
    }
    .chevron {
      font-size: var(--text-2xl);
      color: var(--ink-muted);
    }
  `,
})
export class ExplorePage {
  protected readonly groups: readonly { title: string; items: readonly NavItem[] }[] = [
    { title: 'Visões', items: OTHER_VIEWS },
    { title: 'Cadastros', items: CATALOGS },
    { title: 'O Cofre', items: [{ path: '/sistema', label: 'Sistema' }] },
  ];
}
