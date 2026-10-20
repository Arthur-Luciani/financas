import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Pagination } from './pagination';

@Component({
  imports: [Pagination],
  template: `<app-pagination [total]="total()" [page]="page()" (pageChange)="page.set($event)" />`,
})
class Host {
  readonly total = signal(450);
  readonly page = signal(1);
}

describe('Pagination', () => {
  function setup() {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const labels = () => [...el.querySelectorAll('button, .gap')].map((b) => b.textContent!.trim());
    return { fixture, el, labels };
  }

  it('mostra ‹ 1 2 … 9 › na primeira página, com o anterior desligado', () => {
    const { el, labels } = setup();
    expect(labels()).toEqual(['‹', '1', '2', '…', '9', '›']);
    expect((el.querySelector('.step') as HTMLButtonElement).disabled).toBe(true);
    expect(el.querySelector('[aria-current="page"]')!.textContent!.trim()).toBe('1');
  });

  it('avança com o › e a página escolhida', () => {
    const { fixture, el, labels } = setup();
    (el.querySelectorAll('.step')[1] as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(fixture.componentInstance.page()).toBe(2);
    [...el.querySelectorAll('button')].find((b) => b.textContent!.trim() === '9')!.click();
    fixture.detectChanges();
    expect(fixture.componentInstance.page()).toBe(9);
    expect(labels()).toEqual(['‹', '1', '…', '8', '9', '›']);
    expect((el.querySelectorAll('.step')[1] as HTMLButtonElement).disabled).toBe(true);
  });

  it('não aparece com uma página só', () => {
    const { fixture, el } = setup();
    fixture.componentInstance.total.set(50);
    fixture.detectChanges();
    expect(el.querySelector('nav')).toBeNull();
  });
});
