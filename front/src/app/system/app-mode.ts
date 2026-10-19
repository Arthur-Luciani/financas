import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';

/** O que o `GET /api/health` diz (só o que a tela usa). */
interface Health {
  /** `true` só no perfil de demonstração, com dados fictícios (ADR-0024) */
  demo?: boolean;
}

/**
 * Em que modo o app está. Na demonstração (perfil `demo` do back; ADR-0024, item 5) a casca mostra a faixa
 * "Demonstração: dados fictícios" e o título da aba muda, para ninguém confundir a demo com o Cofre real.
 */
@Injectable({ providedIn: 'root' })
export class AppMode {
  static readonly DEMO_TITLE = 'Cofre · Demonstração';

  private readonly http = inject(HttpClient);

  readonly demo = signal(false);

  /** Lê o modo na subida; sem resposta, é o Cofre de sempre. */
  load(): void {
    this.http.get<Health>('/api/health').subscribe({
      next: (health) => this.apply(health.demo === true),
      error: () => this.apply(false),
    });
  }

  private apply(demo: boolean): void {
    this.demo.set(demo);
    if (demo) {
      document.title = AppMode.DEMO_TITLE;
    }
  }
}
