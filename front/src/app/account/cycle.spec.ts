import { Cycle } from '../api/types';
import { cycleView, formatDayTime } from './cycle';

/** Um instante local (o Início fala no fuso do navegador). */
function at(day: number, hour: number, minute: number): string {
  return new Date(2026, 9, day, hour, minute).toISOString();
}

const NOW = new Date(2026, 9, 10, 15, 0);

function cycle(over: Partial<Cycle> = {}): Cycle {
  return {
    state: 'PENDING',
    batchId: 7,
    lastNewsAt: at(10, 9, 12),
    lastSyncAt: at(10, 9, 12),
    arrived: 9,
    classified: 7,
    leftForYou: 2,
    missing: 2,
    learned: [],
    learnedTotal: 3,
    ...over,
  };
}

describe('o ciclo do Início', () => {
  it('a hora diz hoje, ontem ou o dia', () => {
    expect(formatDayTime(at(10, 9, 12), NOW)).toBe('hoje, 09:12');
    expect(formatDayTime(at(9, 21, 4), NOW)).toBe('ontem, 21:04');
    expect(formatDayTime(at(3, 8, 0), NOW)).toBe('03/10, 08:00');
  });

  it('com pendência: chegaram, classifiquei, faltam', () => {
    const v = cycleView(cycle(), NOW, null);
    expect(v.when).toBe('Hoje, 09:12');
    expect(v.headline).toBe('Chegaram 9 transações hoje. Classifiquei 7 sozinho. Faltam 2 para você.');
    expect(v.arrivedHint).toBe('transações do banco');
    expect(v.classifiedHint).toBe('sozinho, com o que já sei');
    expect(v.pending).toBe(true);
  });

  it('no singular, e quando não classifiquei nenhuma', () => {
    const v = cycleView(cycle({ arrived: 1, classified: 0, leftForYou: 1, missing: 1, lastNewsAt: at(9, 21, 4) }), NOW, null);
    expect(v.headline).toBe('Chegou 1 transação ontem. Não soube classificar sozinho. Falta 1 para você.');
    expect(v.arrivedHint).toBe('transação do banco');
  });

  it('em dia: classifiquei todas, e o mês completo', () => {
    const v = cycleView(cycle({ state: 'UP_TO_DATE', classified: 9, leftForYou: 0, missing: 0 }), NOW, 'agosto');
    expect(v.headline).toBe('Chegaram 9 transações hoje e classifiquei todas. Agosto está completo.');
    expect(v.classifiedHint).toBe('todas, com o que já sei');
    expect(v.pending).toBe(false);
  });

  it('em dia depois de você conferir o resto', () => {
    const v = cycleView(cycle({ state: 'UP_TO_DATE', missing: 0 }), NOW, null);
    expect(v.headline).toBe('Chegaram 9 transações hoje. Classifiquei 7 sozinho e você conferiu o resto.');
  });

  it('nada novo: a hora da última novidade', () => {
    const v = cycleView(cycle({ state: 'NOTHING_NEW', lastNewsAt: at(9, 21, 4), missing: 0, classified: 9, leftForYou: 0 }), NOW, 'agosto');
    expect(v.headline).toBe('Nada novo do banco desde ontem, 21:04. Agosto está completo.');
    expect(v.when).toBe('Hoje, 09:12');
    expect(v.arrived).toBe(0);
    expect(v.arrivedHint).toBe('última novidade ontem, 21:04');
    expect(v.classified).toBeNull();
    expect(v.classifiedHint).toBe('nada para classificar');
  });

  it('o aprendido da semana no singular e no plural', () => {
    expect(cycleView(cycle({ learnedTotal: 1 }), NOW, null).learnedHint).toBe('coisa nesta semana →');
    expect(cycleView(cycle({ learnedTotal: 3 }), NOW, null).learnedHint).toBe('coisas nesta semana →');
  });
});
