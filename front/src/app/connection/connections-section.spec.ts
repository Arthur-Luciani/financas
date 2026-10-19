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

/** A seção Conexão com o banco (Sistema): o aviso de "sem credencial" cita o arquivo de verdade. */
describe('seção Conexão com o banco', () => {
  function render(dataDir: string | null): HTMLElement {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    TestBed.inject(OverviewStore).connections.set([connection()]);
    if (dataDir !== null) {
      TestBed.inject(UpdateStore).status.set(updateStatus(dataDir));
    }
    const fixture = TestBed.createComponent(ConnectionsSection);
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('sem credencial, o aviso cita o pluggy.properties da pasta dos dados do Cofre instalado', () => {
    const alert = render('C:\\ProgramData\\Domus\\Cofre\\dados').querySelector('.alert')!;

    expect(alert.querySelector('.path')!.textContent).toBe('C:\\ProgramData\\Domus\\Cofre\\dados\\pluggy.properties');
    expect(alert.textContent).not.toContain('~/.financas');
  });

  it('no desenvolvimento, a pasta é a do dev', () => {
    const alert = render('/home/ana/.financas').querySelector('.alert')!;

    expect(alert.querySelector('.path')!.textContent).toBe('/home/ana/.financas/pluggy.properties');
  });

  it('enquanto a pasta não chegou, manda procurar o arquivo na pasta dos dados, sem caminho fixo', () => {
    const alert = render(null).querySelector('.alert')!;

    expect(alert.querySelector('.path')).toBeNull();
    expect(alert.textContent).toContain('pluggy.properties');
    expect(alert.textContent).toContain('pasta dos dados');
    expect(alert.textContent).not.toContain('~/.financas');
  });
});
