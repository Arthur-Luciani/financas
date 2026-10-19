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

  it('sem credencial, o aviso cita o arquivo que o back lê', () => {
    const alert = render({ credentialsFile: 'C:\\ProgramData\\Domus\\Cofre\\dados\\pluggy.properties' }).querySelector('.alert')!;

    expect(alert.querySelector('.path')!.textContent).toBe('C:\\ProgramData\\Domus\\Cofre\\dados\\pluggy.properties');
    expect(alert.textContent).not.toContain('~/.financas');
  });

  it('o arquivo vale sem reiniciar; só as variáveis de ambiente pedem subir o Cofre de novo', () => {
    const text = render({ credentialsFile: '/x/pluggy.properties' }).querySelector('.alert')!.textContent!;

    expect(text).toContain('na próxima sincronização');
    expect(text.match(/suba o Cofre de novo/g)).toHaveLength(1);
    expect(text).toContain('PLUGGY_CLIENT_SECRET (e suba o Cofre de novo)');
    expect(text).toContain('ao recarregar a tela');
  });

  it('o arquivo configurado fora da pasta dos dados vale mais que a pasta do banco', () => {
    const alert = render({ credentialsFile: '/home/ana/.financas/pluggy.properties' }, '/srv/cofre/dados').querySelector('.alert')!;

    expect(alert.querySelector('.path')!.textContent).toBe('/home/ana/.financas/pluggy.properties');
    expect(alert.textContent).not.toContain('/srv/cofre/dados');
  });

  it('com a credencial configurada, sem aviso', () => {
    expect(render({ credentials: 'CONFIGURED' }).querySelector('.alert')).toBeNull();
  });
});
