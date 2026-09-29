import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

/** Casca do app: barra lateral com os 3 passos do fechamento do mes + conteudo. */
@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  protected readonly steps = [
    { path: '/importar', step: 1, label: 'Importar', sub: 'Extrato em PDF' },
    { path: '/revisar', step: 2, label: 'Revisar', sub: 'Categorizar pendentes' },
    { path: '/mes', step: 3, label: 'Mês', sub: 'Para onde foi' },
  ];
}
