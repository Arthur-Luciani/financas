import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { ColumnHead } from './column-head';

@Component({
  imports: [ColumnHead],
  template: `<app-column-head [columns]="columns" />`,
})
class Host {
  readonly columns = [{ label: 'Favorecido' }, { label: 'Transações', end: true }, { label: '' }];
}

describe('ColumnHead', () => {
  function setup() {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { head: el.querySelector('app-column-head')!, cells: [...el.querySelectorAll('app-column-head span')] };
  }

  it('escreve uma célula por coluna, inclusive as sem título', () => {
    const { cells } = setup();
    expect(cells.map((c) => c.textContent)).toEqual(['Favorecido', 'Transações', '']);
  });

  it('alinha à direita só a coluna marcada', () => {
    const { cells } = setup();
    expect(cells.map((c) => c.classList.contains('end'))).toEqual([false, true, false]);
  });

  it('fica escondido do leitor de tela', () => {
    expect(setup().head.getAttribute('aria-hidden')).toBe('true');
  });
});
