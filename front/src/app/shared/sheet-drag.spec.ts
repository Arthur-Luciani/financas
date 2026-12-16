import { CLOSE_FRACTION, FLICK_SPEED, closesOnRelease, releaseSpeed } from './sheet-drag';

/** A regra de fechar a folha puxada (#643): distância ou velocidade. */
describe('closesOnRelease', () => {
  const height = 600;

  it('soltar depois de um terço da altura fecha', () => {
    expect(closesOnRelease(height * CLOSE_FRACTION, height, 0)).toBe(true);
    expect(closesOnRelease(450, height, 0)).toBe(true);
  });

  it('soltar antes do limite, devagar, devolve a folha', () => {
    expect(closesOnRelease(height * CLOSE_FRACTION - 1, height, 0)).toBe(false);
    expect(closesOnRelease(80, height, FLICK_SPEED / 2)).toBe(false);
  });

  it('um movimento rápido para baixo fecha, mesmo curto', () => {
    expect(closesOnRelease(60, height, FLICK_SPEED)).toBe(true);
  });

  it('um toque que mal saiu do lugar não fecha, por mais rápido que seja', () => {
    expect(closesOnRelease(4, height, FLICK_SPEED * 3)).toBe(false);
  });

  it('subindo rápido não fecha', () => {
    expect(closesOnRelease(150, height, -FLICK_SPEED * 2)).toBe(false);
  });

  it('sem altura medida, não fecha', () => {
    expect(closesOnRelease(100, 0, 0)).toBe(false);
  });
});

describe('releaseSpeed', () => {
  it('a velocidade dos últimos 100 ms, em px/ms (positiva para baixo)', () => {
    const samples = [
      { y: 0, t: 0 },
      { y: 10, t: 200 },
      { y: 30, t: 260 },
      { y: 70, t: 300 },
    ];
    expect(releaseSpeed(samples)).toBeCloseTo(60 / 100);
  });

  it('com uma amostra só (ou nenhuma), é zero', () => {
    expect(releaseSpeed([])).toBe(0);
    expect(releaseSpeed([{ y: 5, t: 10 }])).toBe(0);
  });

  it('parado no fim (a última amostra velha), é zero', () => {
    expect(
      releaseSpeed(
        [
          { y: 0, t: 0 },
          { y: 50, t: 20 },
        ],
        500,
      ),
    ).toBe(0);
  });
});
