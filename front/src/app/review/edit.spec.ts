import { describe, expect, it } from 'vitest';

import { EditInput, editChanged, editLines, editNotice, editTitle } from './edit';

describe('o efeito de mudar uma revisada (ADR-0033, item 5)', () => {
  const base: EditInput = {
    before: 'Mercado',
    after: 'Casa',
    payee: 'Primor',
    hasPayee: true,
    preview: { staying: [], ruleBefore: null },
  };
  const texts = (i: EditInput) => editLines(i).map((l) => l.text);

  it('sem mudança, não há o que salvar', () => {
    expect(editChanged({ before: 'Mercado', after: 'Mercado' })).toBe(false);
    expect(editTitle(false)).toBe('Mude a categoria para ver o que muda.');
    expect(editChanged(base)).toBe(true);
    expect(editTitle(true)).toBe('Ao salvar:');
  });

  it('com regra do favorecido, só esta muda e a regra continua', () => {
    expect(editLines({ ...base, preview: { staying: [], ruleBefore: 'Mercado' } })).toEqual([
      { done: true, text: 'Esta: Mercado → Casa', side: '' },
      { done: false, text: 'A regra de Primor continua levando para Mercado', side: '' },
      { done: false, text: 'Nada mais já classificado muda.', side: '' },
    ]);
  });

  it('sem regra do favorecido, a próxima volta a perguntar', () => {
    expect(texts(base)).toEqual(['Esta: Mercado → Casa', 'Na próxima de Primor, eu pergunto de novo.', 'Nada mais já classificado muda.']);
  });

  it('as do mesmo lote ficam onde estão', () => {
    expect(texts({ ...base, preview: { staying: ['2026-09-03'], ruleBefore: null } })).toContain(
      'A que saiu junto (03/09) continua onde está',
    );
    expect(texts({ ...base, preview: { staying: ['2026-09-03', '2026-09-08'], ruleBefore: null } })).toContain(
      'As 2 que saíram junto (03/09, 08/09) continuam onde estão',
    );
  });

  it('sem favorecido, só fala desta', () => {
    expect(texts({ ...base, hasPayee: false })).toEqual(['Esta: Mercado → Casa', 'Nada mais já classificado muda.']);
  });

  it('o aviso depois de salvar termina em "Só esta."', () => {
    const notice = { name: 'Compra do mês', before: 'Mercado', after: 'Casa' };

    expect(editNotice(notice)).toBe('Compra do mês: Mercado → Casa. Só esta.');
    expect(editNotice({ ...notice, after: 'Mercado' })).toBe('Compra do mês: Mercado. Só esta.');
  });
});
