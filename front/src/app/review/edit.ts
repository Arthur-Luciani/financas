import { formatDayMonth } from '../shared/format';

/**
 * "Ao salvar": o efeito de mudar uma revisada (ADR-0033, item 5), em linhas. As transações e a conta da
 * regra do favorecido vêm da prévia do back (`/api/review/{id}/edit/preview`), com os mesmos critérios da mudança.
 */

/** Uma linha: ✓ o que a escolha faz, · o que fica como está. */
export interface EffectLine {
  done: boolean;
  text: string;
  /** à direita: quantas, ou "daqui para frente" */
  side: string;
}

/** A prévia do back, com as datas (`yyyy-MM-dd`) e as categorias já em texto. */
export interface EditPreviewText {
  /** as do mesmo lote de revisão que ficam onde estão */
  staying: string[];
  ruleBefore: string | null;
}

export interface EditInput {
  /** a categoria desta hoje */
  before: string;
  /** a categoria escolhida */
  after: string;
  payee: string;
  /** a transação tem favorecido */
  hasPayee: boolean;
  preview: EditPreviewText;
}

/** Mudou a categoria: há o que salvar. */
export function editChanged(i: Pick<EditInput, 'before' | 'after'>): boolean {
  return i.after !== i.before;
}

export function editTitle(changed: boolean): string {
  return changed ? 'Ao salvar:' : 'Mude a categoria para ver o que muda.';
}

export function editLines(i: EditInput): EffectLine[] {
  const on = (text: string): EffectLine => ({ done: true, text, side: '' });
  const off = (text: string): EffectLine => ({ done: false, text, side: '' });
  const dates = (list: string[]) => list.map(formatDayMonth).join(', ');
  const { staying, ruleBefore } = i.preview;
  const lines = [i.after !== i.before ? on(`Esta: ${i.before} → ${i.after}`) : off(`Esta continua em ${i.before}`)];
  if (i.hasPayee) {
    if (ruleBefore !== null) {
      lines.push(off(`A regra de ${i.payee} continua levando para ${ruleBefore}`));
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
}

/** O aviso depois de salvar: "Compra do mês: Mercado → Casa. Só esta." */
export function editNotice(i: EditNoticeInput): string {
  return `${i.name}: ${i.after === i.before ? i.after : `${i.before} → ${i.after}`}. Só esta.`;
}

function stayingText(staying: string[], dates: string): string {
  return staying.length === 1
    ? `A que saiu junto (${dates}) continua onde está`
    : `As ${staying.length} que saíram junto (${dates}) continuam onde estão`;
}
