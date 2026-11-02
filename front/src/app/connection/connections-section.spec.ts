import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { Connection, UpdateStatus } from '../api/types';
import { OverviewStore } from '../overview/overview-store';
import { UpdateStore } from '../system/update-store';
import { ConnectionsSection } from './connections-section';

function connection(over: Partial<Connection> = {}): Connection {
  return {
    id: 1,
    source: 'PLUGGY',
    itemId: 'item-1',
    status: 'NEW',
    statusLabel: 'nova',
    statusDetail: null,
    lastSyncAt: null,
    sourceUpdatedAt: null,
    credentials: 'MISSING',
    credentialsFile: '/home/ana/.financas/pluggy.properties',
    stoppedForHours: null,
    accounts: [],
    ...over,
  };
}

function updateStatus(dataDir: string): UpdateStatus {
  return {
    current: '1.1.0',
    available: null,
    notes: [],
    check: 'DISABLED',
    state: 'IDLE',
    reason: null,
    last: null,
    tokenFile: '',
    checkedAt: null,
    dataDir,
  };
}

/** A seção Conexão com o banco (Sistema): o aviso de "sem credencial" leva à seção Configuração. */
describe('seção Conexão com o banco', () => {
  function render(over: Partial<Connection>, dataDir: string | null = null): HTMLElement {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    TestBed.inject(OverviewStore).connections.set([connection(over)]);
    if (dataDir !== null) {
      TestBed.inject(UpdateStore).status.set(updateStatus(dataDir));
    }
    const fixture = TestBed.createComponent(ConnectionsSection);
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('sem credencial, o aviso manda para a seção Configuração, sem ensinar o arquivo', () => {
    const alert = render({ credentialsFile: 'C:\\ProgramData\\Domus\\Cofre\\dados\\pluggy.properties' }).querySelector('.alert')!;

    expect(alert.querySelector('a')!.getAttribute('href')).toBe('/sistema#configuracao');
    expect(alert.textContent).not.toContain('pluggy.properties');
    expect(alert.textContent).not.toContain('PLUGGY_CLIENT');
  });

  it('com a credencial configurada, sem aviso', () => {
    expect(render({ credentials: 'CONFIGURED' }).querySelector('.alert')).toBeNull();
  });

  it('o link para o Meu Pluggy está sempre visível e abre em outra aba', () => {
    const link = render({ credentials: 'CONFIGURED' }).querySelector<HTMLAnchorElement>('.meu-pluggy a')!;

    expect(link.getAttribute('href')).toBe('https://meu.pluggy.ai');
    expect(link.getAttribute('target')).toBe('_blank');
    expect(link.getAttribute('rel')).toContain('noopener');
  });

  it('a fonte parada mostra há quanto tempo, o que fazer e o link; em dia, nada disso', () => {
    const stopped = render({ credentials: 'CONFIGURED', stoppedForHours: 74 }).querySelector<HTMLElement>('.stopped')!;

    expect(stopped.textContent).toContain('há 3 dias');
    expect(stopped.textContent).toContain('clique em "Atualizar"');
    expect(stopped.textContent).toContain('Sincronizar agora');
    expect(stopped.querySelector('a')!.getAttribute('href')).toBe('https://meu.pluggy.ai');
    TestBed.resetTestingModule();
    expect(render({ credentials: 'CONFIGURED', stoppedForHours: null }).querySelector('.stopped')).toBeNull();
  });
});
