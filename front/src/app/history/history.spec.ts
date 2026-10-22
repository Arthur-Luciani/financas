import { Batch } from '../api/types';
import { causeLabel, causeTone, canUndo } from './history';

function batch(over: Partial<Batch> = {}): Batch {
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
    expect(causeLabel(batch({ cause: 'TRANSACTION' }))).toBe('Transação');
    expect(causeLabel(batch({ cause: 'ACCOUNTS' }))).toBe('Contas e categorias');
    expect(causeLabel(batch({ cause: 'REVIEW' }))).toBe('Revisão');
    expect(causeLabel(batch({ cause: 'RULES' }))).toBe('Regras');
    expect(causeLabel(batch({ cause: 'PAYEES' }))).toBe('Favorecidos');
    expect(causeLabel(batch({ cause: 'ANCHOR' }))).toBe('Conferência de saldo');
    expect(causeLabel(batch({ cause: 'SYNC' }))).toBe('Sincronização');
    expect(causeLabel(batch({ cause: 'MIGRATION' }))).toBe('Migração do app antigo');
    expect(causeLabel(batch({ cause: 'DEMO' }))).toBe('Dados da demonstração');
    expect(causeLabel(batch({ cause: 'UNDO' }))).toBe('Desfazer');
  });

  it('o que vem do banco fica neutro; o desfeito, apagado', () => {
    expect(causeTone(batch({ cause: 'SYNC' }))).toBe('neutral');
    expect(causeTone(batch({ cause: 'REVIEW' }))).toBe('accent');
    expect(causeTone(batch({ undoneBy: 9 }))).toBe('outline');
  });

  it('só se desfaz o lote desfazível que ainda não foi desfeito', () => {
    expect(canUndo(batch())).toBe(true);
    expect(canUndo(batch({ undoneBy: 9 }))).toBe(false);
    expect(canUndo(batch({ cause: 'SYNC', undoable: false }))).toBe(false);
  });
});
