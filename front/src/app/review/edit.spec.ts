import { describe, expect, it } from 'vitest';

import { EditInput, editChanged, editLines, editNotice, editTitle } from './edit';

describe('o efeito de mudar uma revisada (ADR-0033, item 5)', () => {
  const none = { along: [], staying: [], pending: [], defaultBefore: null, defaultAfter: null };
  const base: EditInput = {
    before: 'Mercado',
    after: 'Casa',
    payee: 'Primor',
    canRemember: true,
    wasRemembered: true,
    remember: true,
    preview: { ...none, defaultBefore: 'Mercado', defaultAfter: 'Casa' },
  };
  const texts = (i: EditInput) => editLines(i).map((l) => l.text);

  it('sem mudança, não há o que salvar', () => {
    const same = { ...base, after: 'Mercado' };

    expect(editChanged(same)).toBe(false);
    expect(editTitle(false)).toBe('Mude a categoria ou o Lembrar para ver o que muda.');
    expect(editChanged({ ...same, remember: false })).toBe(true);
    expect(editTitle(true)).toBe('Ao salvar:');
  });

  it('com "Sempre para", esta, as que saíram junto e a categoria padrão vão para a nova', () => {
    const lines = editLines({ ...base, preview: { ...base.preview, along: ['2026-09-03', '2026-09-08'] } });

    expect(lines).toEqual([
      { done: true, text: 'Esta: Mercado → Casa', side: '' },
      { done: true, text: 'As 2 que saíram junto (03/09, 08/09) também vão para Casa', side: '' },
      { done: true, text: 'Categoria padrão de Primor: Mercado → Casa; as próximas vêm em Casa', side: '' },
      { done: false, text: 'Nada mais já classificado muda.', side: '' },
    ]);
  });

  it('uma só que saiu junto, no singular', () => {
    expect(texts({ ...base, preview: { ...base.preview, along: ['2026-09-03'] } })).toContain(
      'A que saiu junto (03/09) também vai para Casa',
    );
  });

  it('de "Só esta" para "Sempre para", leva as pendentes e cria a categoria padrão', () => {
    const lines = texts({
      ...base,
      wasRemembered: false,
      after: 'Mercado',
      preview: { ...none, pending: ['2026-09-10'], defaultAfter: 'Mercado' },
    });

    expect(lines).toEqual([
      'Esta continua em Mercado',
      '1 pendente de Primor também (10/09)',
      'As próximas de Primor vêm em Mercado',
      'Nada mais já classificado muda.',
    ]);
  });

  it('as do lote que não seguem o cadastro ficam onde estão', () => {
    expect(texts({ ...base, preview: { ...base.preview, staying: ['2026-09-03'] } })).toContain(
      'A que saiu junto (03/09) continua onde está',
    );
  });

  it('para "Só esta", o favorecido perde a categoria padrão e as que saíram junto ficam', () => {
    const lines = texts({
      ...base,
      remember: false,
      preview: { ...none, staying: ['2026-09-03', '2026-09-08'], defaultBefore: 'Mercado' },
    });

    expect(lines).toEqual([
      'Esta: Mercado → Casa',
      'Primor deixa de ter categoria padrão: as próximas voltam para a revisão',
      'As 2 que saíram junto (03/09, 08/09) continuam onde estão',
      'Nada mais já classificado muda.',
    ]);
  });

  it('de "Só esta" para outra categoria, só esta', () => {
    expect(texts({ ...base, wasRemembered: false, remember: false, preview: none })).toEqual([
      'Esta: Mercado → Casa',
      'Na próxima de Primor, eu pergunto de novo.',
      'Nada mais já classificado muda.',
    ]);
  });

  it('sem favorecido, só fala desta', () => {
    expect(texts({ ...base, canRemember: false, wasRemembered: false, remember: false, preview: none })).toEqual([
      'Esta: Mercado → Casa',
      'Nada mais já classificado muda.',
    ]);
  });

  describe('o aviso depois de salvar', () => {
    const notice = {
      name: 'Compra do mês',
      before: 'Mercado',
      after: 'Casa',
      payee: 'Primor',
      remember: true,
      along: 0,
      left: 0,
      droppedDefault: false,
    };

    it('com "Sempre para", a categoria padrão e as que foram junto', () => {
      expect(editNotice({ ...notice, along: 2, left: 1 })).toBe(
        'Compra do mês: Mercado → Casa. Categoria padrão de Primor: Casa. Mudei também 2 que saíram junto. Levou junto 1 pendente.',
      );
    });

    it('com "Só esta", diz quando o favorecido perde a categoria padrão', () => {
      expect(editNotice({ ...notice, remember: false, droppedDefault: true })).toBe(
        'Compra do mês: Mercado → Casa. Primor não tem mais categoria padrão.',
      );
      expect(editNotice({ ...notice, after: 'Mercado', remember: false })).toBe('Compra do mês: Mercado.');
    });
  });
});
