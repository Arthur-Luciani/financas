import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Column, ColumnHead } from './column-head';

@Component({
  imports: [ColumnHead],
  template: `<app-column-head [columns]="columns" />`,
})
class Host {
  readonly columns: Column[] = [{ label: 'Favorecido' }, { label: 'Transações', end: true, hide: 'medium' }, { label: '', hide: 'narrow' }];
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

  it('marca a coluna que some na lista média ou na estreita, como a célula da linha (#476)', () => {
    const { cells } = setup();
    expect(cells.map((c) => [c.classList.contains('hide-medium'), c.classList.contains('hide-narrow')])).toEqual([
      [false, false],
      [true, false],
      [false, true],
    ]);
  });

  it('fica escondido do leitor de tela', () => {
    expect(setup().head.getAttribute('aria-hidden')).toBe('true');
  });
});
