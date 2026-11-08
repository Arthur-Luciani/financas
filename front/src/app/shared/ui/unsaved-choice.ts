import { Component, input, output } from '@angular/core';

/**
 * A pergunta do painel com alteração não salva (#488): o aviso e os três caminhos, salvar e seguir, descartar ou
 * continuar editando. O painel da transação e o do favorecido a mostram no pé quando o `SidePanels` espera (`waiting`)
 * e quando a ação seguinte pede o rascunho salvo; quem decide o que cada botão faz é o painel.
 */
@Component({
  selector: 'app-unsaved-choice',
  host: { '[class]': '"choice-" + size()' },
  template: `
    <span class="switch-note" role="alert">{{ message() }}</span>
    <button type="button" class="btn" [class.btn-small]="size() === 'small'" [disabled]="!canSave()" (click)="save.emit()">
      {{ saveLabel() }}
    </button>
    <button type="button" class="btn btn-ghost" [class.btn-small]="size() === 'small'" (click)="discard.emit()">Descartar</button>
    <button type="button" class="btn btn-ghost" [class.btn-small]="size() === 'small'" (click)="stay.emit()">Continuar editando</button>
  `,
  styles: `
    :host {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 10px;
      flex: 1;
      min-width: 0;
    }
    .switch-note {
      flex: 1 0 100%;
      font-size: var(--text-sm);
      color: var(--ink);
    }
    :host(.choice-large) .btn {
      padding: 10px 18px;
      font-size: var(--text-lg);
    }
  `,
})
export class UnsavedChoice {
  /** o aviso: "Há alterações não salvas nesta transação." */
  readonly message = input.required<string>();
  /** o botão que salva e segue: "Salvar e ir" */
  readonly saveLabel = input('Salvar e ir');
  readonly canSave = input(true);
  /** `large` no pé do painel da transação, `small` no do favorecido (os botões de cada pé) */
  readonly size = input<'small' | 'large'>('small');
  readonly save = output();
  readonly discard = output();
  readonly stay = output();
}
