import { tipShift } from './tip';

/** O balão da dica "?" fica inteiro na tela, no celular (360 e 412 px). */
describe('tipShift', () => {
  it('não mexe quando o balão já cabe', () => {
    expect(tipShift({ left: 300, right: 316 }, 'end', 1200)).toBe(0);
    expect(tipShift({ left: 40, right: 56 }, 'start', 1200)).toBe(0);
  });

  it('alinhado ao início, perto da borda direita: puxa para a esquerda até a folga', () => {
    // 360 px: o balão (270) sairia de 177 a 447 e passaria da folga de 12 px
    const shift = tipShift({ left: 180, right: 196 }, 'start', 360);
    expect(shift).toBe(-99);
    expect(180 - 3 + shift + 270).toBe(360 - 12);
  });

  it('alinhado ao fim, perto da borda esquerda: empurra para a direita até a folga', () => {
    const shift = tipShift({ left: 20, right: 36 }, 'end', 412);
    expect(36 + 3 - 270 + shift).toBe(12);
  });

  it('em tela mais estreita que o balão, ele encolhe e ocupa a largura útil', () => {
    // 260 px: o balão tem 236 e, de ponta a ponta, só cabe encostado nas duas folgas
    const shift = tipShift({ left: 200, right: 216 }, 'start', 260);
    expect(200 - 3 + shift).toBe(12);
    expect(200 - 3 + shift + 236).toBe(260 - 12);
  });
});
