import { formatBrl, formatDateTime, formatMoney, formatMoneyRaw, formatSignedBrl, maskAmounts, parseMoney } from './format';
import { valuesHidden } from './privacy';

describe('formato de dinheiro', () => {
  afterEach(() => valuesHidden.set(false));

  it('formata sem sinal, no padrão brasileiro', () => {
    expect(formatMoney(-14250.5)).toBe('14.250,50');
    expect(formatBrl(9.9)).toBe('R$ 9,90');
  });

  it('com sinal quando o sinal importa (saldo negativo, diferença)', () => {
    expect(formatSignedBrl(-10)).toBe('−R$ 10,00');
    expect(formatSignedBrl(1234.5)).toBe('R$ 1.234,50');
    expect(formatSignedBrl(0)).toBe('R$ 0,00');
  });

  it('data e hora de um instante, no fuso local', () => {
    expect(formatDateTime('2026-10-10T12:34:56Z')).toMatch(/^10\/10 às \d{2}:34$/);
  });

  it('entende o que o usuário digita', () => {
    expect(parseMoney('55')).toBe(55);
    expect(parseMoney('55,90')).toBe(55.9);
    expect(parseMoney('3.500')).toBe(3500);
    expect(parseMoney('1.234,50')).toBe(1234.5);
    expect(parseMoney('R$ 60')).toBe(60);
    expect(parseMoney('')).toBeNull();
    expect(parseMoney('abc')).toBeNaN();
  });

  describe('com os valores escondidos', () => {
    beforeEach(() => valuesHidden.set(true));

    it('troca o valor por pontos, mas campo e busca seguem com o número', () => {
      expect(formatMoney(55)).toBe('••••');
      expect(formatBrl(55)).toBe('R$ ••••');
      expect(formatMoneyRaw(55)).toBe('55,00');
      expect(formatSignedBrl(-55)).toBe('−R$ ••••');
    });

    it('esconde valores dentro de textos prontos (histórico, registro de origem)', () => {
      expect(maskAmounts('Regra de Pessoa: R$ 55,00 → Futebol')).toBe('Regra de Pessoa: R$ •••• → Futebol');
      expect(maskAmounts('064571 9,90- 28.467,70')).toBe('064571 ••••- ••••');
    });
  });

  it('sem esconder, o texto pronto fica igual', () => {
    expect(maskAmounts('R$ 55,00')).toBe('R$ 55,00');
  });
});
