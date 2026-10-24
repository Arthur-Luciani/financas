import { formatDayMonth } from '../shared/format';
import { EffectLine } from './effect';

/**
 * "Ao salvar": o efeito de mudar uma revisada (ADR-0033, item 5), em linhas. As transações e a categoria
 * padrão vêm da prévia do back (`/api/review/{id}/edit/preview`), com os mesmos critérios da mudança.
 */

/** A prévia do back, com as datas (`yyyy-MM-dd`) e as categorias já em texto. */
export interface EditPreviewText {
  /** as do mesmo lote de revisão que vão junto */
  along: string[];
  /** as do mesmo lote de revisão que ficam onde estão */
  staying: string[];
  /** as pendentes que saem da fila junto */
  pending: string[];
  defaultBefore: string | null;
  defaultAfter: string | null;
}

export interface EditInput {
  /** a categoria desta hoje */
  before: string;
  /** a categoria escolhida */
  after: string;
  payee: string;
  /** dá para lembrar a categoria (tem favorecido) */
  canRemember: boolean;
  /** a decisão era "Sempre para" (inclusive a que saiu junto) */
  wasRemembered: boolean;
  /** "Sempre para", depois de salvar */
  remember: boolean;
  preview: EditPreviewText;
}

/** Mudou a categoria ou o Lembrar: há o que salvar. */
export function editChanged(i: Pick<EditInput, 'before' | 'after' | 'wasRemembered' | 'remember'>): boolean {
  return i.after !== i.before || i.remember !== i.wasRemembered;
}

export function editTitle(changed: boolean): string {
  return changed ? 'Ao salvar:' : 'Mude a categoria ou o Lembrar para ver o que muda.';
}

export function editLines(i: EditInput): EffectLine[] {
  const on = (text: string): EffectLine => ({ done: true, text, side: '' });
  const off = (text: string): EffectLine => ({ done: false, text, side: '' });
  const dates = (list: string[]) => list.map(formatDayMonth).join(', ');
  const { along, staying, pending, defaultBefore } = i.preview;
  const moved = i.after !== i.before;
  const lines = [moved ? on(`Esta: ${i.before} → ${i.after}`) : off(`Esta continua em ${i.before}`)];
  if (i.canRemember && i.remember) {
    if (along.length > 0) {
      const one = along.length === 1;
      lines.push(
        moved || !i.wasRemembered
          ? on(
              `${one ? 'A que saiu junto' : `As ${along.length} que saíram junto`} (${dates(along)}) ${one ? 'também vai' : 'também vão'} para ${i.after}`,
            )
          : off(`${one ? 'A que saiu junto continua' : 'As que saíram junto continuam'} em ${i.before}`),
      );
    }
    if (staying.length > 0) {
      lines.push(off(stayingText(staying, dates(staying))));
    }
    if (pending.length > 0) {
      lines.push(on(`${pending.length} ${pending.length === 1 ? 'pendente' : 'pendentes'} de ${i.payee} também (${dates(pending)})`));
    }
    if (defaultBefore === null) {
      lines.push(on(`As próximas de ${i.payee} vêm em ${i.after}`));
    } else if (defaultBefore !== i.after) {
      lines.push(on(`Categoria padrão de ${i.payee}: ${defaultBefore} → ${i.after}; as próximas vêm em ${i.after}`));
    } else {
      lines.push(off(`A categoria padrão de ${i.payee} continua ${i.after}`));
    }
  } else if (i.canRemember) {
    if (defaultBefore !== null && i.preview.defaultAfter === null) {
      lines.push(on(`${i.payee} deixa de ter categoria padrão: as próximas voltam para a revisão`));
    } else if (defaultBefore !== null) {
      lines.push(off(`A categoria padrão de ${i.payee} continua ${defaultBefore}`));
    } else {
      lines.push(off(`Na próxima de ${i.payee}, eu pergunto de novo.`));
    }
    if (staying.length > 0) {
      lines.push(off(stayingText(staying, dates(staying))));
    }
  }
  lines.push(off('Nada mais já classificado muda.'));
  return lines;
}

export interface EditNoticeInput {
  name: string;
  before: string;
  after: string;
  payee: string;
  remember: boolean;
  /** quantas do mesmo lote foram junto */
  along: number;
  /** quantas pendentes saíram da fila junto */
  left: number;
  /** o favorecido perdeu a categoria padrão */
  droppedDefault: boolean;
}

/** O aviso depois de salvar: "Compra do mês: Mercado → Casa. Categoria padrão de Primor: Casa." */
export function editNotice(i: EditNoticeInput): string {
  let text = `${i.name}: ${i.after === i.before ? i.after : `${i.before} → ${i.after}`}.`;
  if (i.remember) {
    text += ` Categoria padrão de ${i.payee}: ${i.after}.`;
    if (i.along > 0) {
      text += ` Mudei também ${i.along} que ${i.along === 1 ? 'saiu' : 'saíram'} junto.`;
    }
    if (i.left > 0) {
      text += ` Levou junto ${i.left} ${i.left === 1 ? 'pendente' : 'pendentes'}.`;
    }
  } else if (i.droppedDefault) {
    text += ` ${i.payee} não tem mais categoria padrão.`;
  }
  return text;
}

function stayingText(staying: string[], dates: string): string {
  return staying.length === 1
    ? `A que saiu junto (${dates}) continua onde está`
    : `As ${staying.length} que saíram junto (${dates}) continuam onde estão`;
}
