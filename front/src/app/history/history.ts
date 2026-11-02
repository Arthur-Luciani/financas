import { Batch, ChangeCause } from '../api/types';
import type { TagTone } from '../shared/ui/tag';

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
export function causeLabel(b: Batch): string {
  return CAUSE_LABELS[b.cause] ?? b.cause;
}

/** O tom da etiqueta: o que veio do banco neutro, decisão em destaque, o desfeito apagado. */
export function causeTone(b: Batch): TagTone {
  if (b.undoneBy !== null) {
    return 'outline';
  }
  return b.cause === 'SYNC' || b.cause === 'ANCHOR' ? 'neutral' : 'accent';
}

/** Dá para desfazer: o lote é de decisão e ainda não foi desfeito. */
export function canUndo(b: Batch): boolean {
  return b.undoable && b.undoneBy === null;
}
