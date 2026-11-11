import { ChangeSet } from '../api/types';
import { causeLabel, causeTone, canUndo } from './history';

function changeSet(over: Partial<ChangeSet> = {}): ChangeSet {
  return {
    id: 1,
    at: '2026-10-10T12:00:00Z',
    cause: 'TRANSACTION',
    summary: '',
    changeCount: 1,
    undoes: null,
    undoneBy: null,
    undoable: true,
    ...over,
  };
}

describe('histórico', () => {
  it('rótulo de cada causa', () => {
    expect(causeLabel(changeSet({ cause: 'TRANSACTION' }))).toBe('Transação');
    expect(causeLabel(changeSet({ cause: 'ACCOUNTS' }))).toBe('Contas e categorias');
    expect(causeLabel(changeSet({ cause: 'REVIEW' }))).toBe('Revisão');
    expect(causeLabel(changeSet({ cause: 'RULES' }))).toBe('Regras');
    expect(causeLabel(changeSet({ cause: 'PAYEES' }))).toBe('Favorecidos');
    expect(causeLabel(changeSet({ cause: 'ANCHOR' }))).toBe('Conferência de saldo');
    expect(causeLabel(changeSet({ cause: 'SYNC' }))).toBe('Sincronização');
    expect(causeLabel(changeSet({ cause: 'MIGRATION' }))).toBe('Migração do app antigo');
    expect(causeLabel(changeSet({ cause: 'DEMO' }))).toBe('Dados da demonstração');
    expect(causeLabel(changeSet({ cause: 'UNDO' }))).toBe('Desfazer');
  });

  it('o que vem do banco fica neutro; o desfeito, apagado', () => {
    expect(causeTone(changeSet({ cause: 'SYNC' }))).toBe('neutral');
    expect(causeTone(changeSet({ cause: 'REVIEW' }))).toBe('accent');
    expect(causeTone(changeSet({ undoneBy: 9 }))).toBe('outline');
  });

  it('só se desfaz a alteração desfazível que ainda não foi desfeita', () => {
    expect(canUndo(changeSet())).toBe(true);
    expect(canUndo(changeSet({ undoneBy: 9 }))).toBe(false);
    expect(canUndo(changeSet({ cause: 'SYNC', undoable: false }))).toBe(false);
  });
});
