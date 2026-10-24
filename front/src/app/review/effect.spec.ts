import { describe, expect, it } from 'vitest';

import { effectLines, effectTitle, elsewhere, elsewhereText } from './effect';

describe('o efeito antes do clique (ADR-0033, item 6)', () => {
  const base = { target: 'Saúde › Farmácia', payee: 'Drogasil', canRemember: true, remember: true, here: 0, elsewhere: [] };

  it('o título acompanha a categoria sob o mouse', () => {
    expect(effectTitle('Saúde › Farmácia')).toBe('Ao escolher Saúde › Farmácia:');
    expect(effectTitle(null)).toBe('Ao escolher a categoria:');
  });

  it('com "Sempre para", as pendentes daqui e de outros meses, as próximas e nada já classificado', () => {
    const lines = effectLines({ ...base, here: 2, elsewhere: [{ month: 'julho', count: 1 }] });

    expect(lines).toEqual([
      { done: true, text: 'Esta transação vai para Saúde › Farmácia', side: '1' },
      { done: true, text: 'Pendentes de Drogasil também (2 aqui na fila, 1 em julho)', side: '3' },
      { done: true, text: 'As próximas de Drogasil vêm em Saúde › Farmácia', side: 'daqui para frente' },
      { done: false, text: 'Nada já classificado muda.', side: '' },
    ]);
  });

  it('sem pendentes iguais, não fala delas', () => {
    expect(effectLines(base).map((l) => l.text)).not.toContain(expect.stringContaining('Pendentes'));
  });

  it('com "Só esta", pergunta de novo e as iguais ficam na fila', () => {
    const lines = effectLines({ ...base, remember: false, target: null, elsewhere: [{ month: 'julho', count: 1 }] });

    expect(lines).toEqual([
      { done: true, text: 'Esta transação vai para a categoria escolhida', side: '1' },
      { done: false, text: 'Na próxima de Drogasil, eu pergunto de novo.', side: '' },
      { done: false, text: 'As outras pendentes de Drogasil continuam na fila.', side: '' },
    ]);
  });

  it('sem favorecido, só esta', () => {
    expect(effectLines({ ...base, canRemember: false, remember: false, payee: '' }).map((l) => l.text)).toEqual([
      'Esta transação vai para Saúde › Farmácia',
    ]);
  });

  it('o nome e o fora da rotina valem só para esta', () => {
    const texts = effectLines({ ...base, name: 'Remédio da gripe', extraordinary: true }).map((l) => l.text);

    expect(texts).toContain('O nome “Remédio da gripe” vale só para esta transação.');
    expect(texts).toContain('Fora da rotina vale só para esta transação.');
  });

  it('agrupa as de outros meses, na ordem, com o ano quando é outro', () => {
    const list = elsewhere(['2026-07-03', '2026-09-01', '2026-07-20', '2025-12-10', '2026-08-02'], '2026-08');

    expect(list).toEqual([
      { month: 'dezembro de 2025', count: 1 },
      { month: 'julho', count: 2 },
      { month: 'setembro', count: 1 },
    ]);
    expect(elsewhereText(list)).toBe('1 de dezembro de 2025, 2 de julho e 1 de setembro');
    expect(elsewhereText([])).toBe('');
  });
});
