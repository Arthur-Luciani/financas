import { ChangeSet, ChangeCause } from '../api/types';
import type { TagTone } from './ui/tag';

const CAUSE_LABELS: Record<ChangeCause, string> = {
  TRANSACTION: 'Transação',
  ACCOUNTS: 'Contas e categorias',
  REVIEW: 'Revisão',
  RULES: 'Regras',
  PAYEES: 'Favorecidos',
  ANCHOR: 'Conferência de saldo',
  SYNC: 'Sincronização',
  MIGRATION: 'Migração do app antigo',
  DEMO: 'Dados da demonstração',
  ORDERS: 'Pedidos do email',
  UNDO: 'Desfazer',
};

/** "Revisão", "Sincronização"… */
export function causeLabel(b: ChangeSet): string {
  return CAUSE_LABELS[b.cause] ?? b.cause;
}

/** O tom da etiqueta: o que veio do banco neutro, decisão em destaque, o desfeito apagado. */
export function causeTone(b: ChangeSet): TagTone {
  if (b.undoneBy !== null) {
    return 'outline';
  }
  return b.cause === 'SYNC' || b.cause === 'ANCHOR' ? 'neutral' : 'accent';
}

/** Dá para desfazer: a alteração é de decisão e ainda não foi desfeita. */
export function canUndo(b: ChangeSet): boolean {
  return b.undoable && b.undoneBy === null;
}
