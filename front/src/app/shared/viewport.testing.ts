import { Provider, WritableSignal, signal } from '@angular/core';

import { Viewport } from './viewport';

/**
 * Um `Viewport` de teste: `phone` é um sinal que o teste muda a qualquer momento (o de verdade só lê o
 * `matchMedia` ao nascer). Use `providers: [fake.provider]` e `fake.phone.set(true)`.
 */
export function fakeViewport(phone = false): { phone: WritableSignal<boolean>; provider: Provider } {
  const value = signal(phone);
  return { phone: value, provider: { provide: Viewport, useValue: { phone: value.asReadonly() } } };
}
