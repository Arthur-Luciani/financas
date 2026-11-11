import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { ChangeSet, ChangeSetPage } from '../api/types';
import { HistorySection } from './history-section';

const TOTAL = 120;

function changeSet(id: number): ChangeSet {
  return {
    id,
    at: '2026-10-09T12:00:00Z',
    cause: 'TRANSACTION',
    summary: `Alteração ${id}`,
    changeCount: 1,
    undoes: null,
    undoneBy: null,
    undoable: true,
  };
}

/** Uma página do back: as alterações TOTAL..1, do mais novo para o mais velho, até `upTo`. */
function pageOf(params: URLSearchParams): ChangeSetPage {
  const newest = params.has('upTo') ? Number(params.get('upTo')) : TOTAL;
  const offset = Number(params.get('offset'));
  const limit = Number(params.get('limit'));
  const ids = Array.from({ length: newest }, (_, i) => newest - i).slice(offset, offset + limit);
  return { total: newest, newest, changeSets: ids.map(changeSet) };
}

describe('Histórico paginado', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  const requested: string[] = [];

  async function open(url: string): Promise<HTMLElement> {
    await harness.navigateByUrl(url, HistorySection);
    for (let i = 0; i < 3; i++) {
      for (const req of http.match((r) => r.url === '/api/history')) {
        requested.push(req.request.urlWithParams);
        req.flush(pageOf(req.request.params as unknown as URLSearchParams));
      }
      await harness.fixture.whenStable();
      harness.detectChanges();
    }
    return harness.routeNativeElement!;
  }

  beforeEach(async () => {
    requested.length = 0;
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'sistema', component: HistorySection }])],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  it('pede 50 alterações por vez, mostra o total e a paginação', async () => {
    const el = await open('/sistema');
    expect(requested[0]).toContain('limit=50');
    expect(requested[0]).toContain('offset=0');
    expect(el.querySelectorAll('.changeSet').length).toBe(50);
    expect(el.querySelector('.total')!.textContent).toContain('120 alterações');
    expect([...el.querySelectorAll('app-pagination button')].map((b) => b.textContent!.trim())).toEqual(['‹', '1', '2', '3', '›']);
  });

  it('a página vem da URL e as alterações antigas ficam alcançáveis', async () => {
    const el = await open('/sistema?pagina=3');
    expect(requested[0]).toContain('offset=100');
    expect(el.querySelectorAll('.changeSet').length).toBe(20);
    expect(el.textContent).toContain('Alteração 1');
  });
});
