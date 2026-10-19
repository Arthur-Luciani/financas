import { SyncResult } from '../api/types';
import { pluggyPropertiesPath, statusTone, syncSummary } from './connections';

function result(over: Partial<SyncResult> = {}): SyncResult {
  return {
    connection: null as never,
    read: true,
    created: 0,
    revised: 0,
    removed: 0,
    anchors: [],
    removedFromJoined: [],
    batchId: null,
    ...over,
  };
}

describe('estado da conexão', () => {
  it('em dia em verde, erro e desatualizada em alerta, o resto neutro', () => {
    expect(statusTone('OK')).toBe('ok');
    expect(statusTone('LOGIN_ERROR')).toBe('warn');
    expect(statusTone('OUTDATED')).toBe('warn');
    expect(statusTone('UPDATING')).toBe('accent');
    expect(statusTone('NEW')).toBe('neutral');
  });
});

describe('caminho do pluggy.properties', () => {
  it('fica na pasta dos dados, com a barra do sistema de quem roda', () => {
    expect(pluggyPropertiesPath('C:\\ProgramData\\Domus\\Cofre\\dados')).toBe('C:\\ProgramData\\Domus\\Cofre\\dados\\pluggy.properties');
    expect(pluggyPropertiesPath('/home/ana/.financas')).toBe('/home/ana/.financas/pluggy.properties');
    expect(pluggyPropertiesPath('/home/ana/.financas/')).toBe('/home/ana/.financas/pluggy.properties');
  });

  it('sem a pasta, não inventa caminho', () => {
    expect(pluggyPropertiesPath(null)).toBeNull();
    expect(pluggyPropertiesPath(undefined)).toBeNull();
    expect(pluggyPropertiesPath('')).toBeNull();
  });
});

describe('resultado de sincronizar', () => {
  it('nada novo', () => {
    expect(syncSummary(result({ read: false }))).toEqual({ text: 'Nada novo no banco', detail: '' });
    expect(syncSummary(result())).toEqual({ text: 'Sincronizado', detail: 'Nenhuma mudança.' });
  });

  it('conta o que chegou, mudou e saiu, no singular e no plural', () => {
    expect(syncSummary(result({ created: 3, revised: 1, removed: 2 })).detail).toBe('3 novas, 1 revisada, 2 removidas.');
    expect(syncSummary(result({ created: 1 })).detail).toBe('1 nova.');
  });

  it('avisa quando o saldo não bate e quando o banco removeu algo que estava numa junção', () => {
    const r = result({
      created: 1,
      anchors: [{ accountId: 1, date: '2026-10-08', balance: 100, computed: 90, difference: 10, matches: false }],
      removedFromJoined: [55],
    });

    expect(syncSummary(r).detail).toBe(
      '1 nova. O saldo de 08/10 não bate (diferença de R$ 10,00). 1 lançamento removido pelo banco estava numa junção: confira.',
    );
  });
});
