import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { AppMode } from './app-mode';

/** O modo do app (ADR-0024, item 5): a demonstração se anuncia; o Cofre real não muda. */
describe('AppMode', () => {
  let http: HttpTestingController;
  let mode: AppMode;

  beforeEach(() => {
    document.title = 'Cofre';
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    mode = TestBed.inject(AppMode);
  });

  afterEach(() => http.verify());

  it('com demo: true, é a demonstração e o título da aba diz isso', () => {
    mode.load();
    http.expectOne('/api/health').flush({ status: 'ok', version: '1.4.0', db: '6', memoryMb: 80, demo: true });

    expect(mode.demo()).toBe(true);
    expect(document.title).toBe('Cofre · Demonstração');
  });

  it('com demo: false, nada muda', () => {
    mode.load();
    http.expectOne('/api/health').flush({ status: 'ok', version: '1.4.0', db: '6', memoryMb: 80, demo: false });

    expect(mode.demo()).toBe(false);
    expect(document.title).toBe('Cofre');
  });

  it('sem o campo (um back mais antigo) ou com o health fora do ar, não é demonstração', () => {
    mode.load();
    http.expectOne('/api/health').flush({ status: 'ok' });
    expect(mode.demo()).toBe(false);

    mode.load();
    http.expectOne('/api/health').error(new ProgressEvent('error'));
    expect(mode.demo()).toBe(false);
    expect(document.title).toBe('Cofre');
  });
});
