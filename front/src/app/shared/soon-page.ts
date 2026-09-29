import { Component, input } from '@angular/core';

/** Tela reservada para uma funcao que ainda vai chegar (titulo e texto vem da rota). */
@Component({
  selector: 'app-soon-page',
  template: `
    <div class="page">
      <div class="head">
        <h1>{{ title() }}</h1>
        <span class="tag">em breve</span>
      </div>
      <p class="lead">{{ text() }}</p>
      <div class="placeholder"></div>
    </div>
  `,
  styles: `
    .page {
      display: flex;
      flex-direction: column;
      gap: 22px;
    }
    .head {
      display: flex;
      align-items: baseline;
      gap: 12px;
    }
    .tag {
      font-size: 12px;
      color: var(--ink-muted);
      border: 1px solid rgba(36, 28, 25, 0.14);
      border-radius: var(--radius);
      padding: 2px 8px;
    }
    .lead {
      margin: 0;
    }
    .placeholder {
      height: 240px;
      border-radius: var(--radius);
      border: 1px solid var(--line);
      background: repeating-linear-gradient(135deg, var(--surface) 0 12px, #f3f0e8 12px 24px);
    }
  `,
})
export class SoonPage {
  readonly title = input.required<string>();
  readonly text = input.required<string>();
}
