import {
  endOfMonth,
  formatAgo,
  formatBrl,
  formatCnpj,
  formatDateTime,
  formatMoney,
  formatMoneyRaw,
  formatSignedBrl,
  maskAmounts,
  parseMoney,
} from './format';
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

  it('há quanto tempo: minutos, horas e, depois de um dia, a data', () => {
    const now = new Date('2026-10-16T15:00:00Z');
    expect(formatAgo('2026-10-16T14:59:30Z', now)).toBe('agora há pouco');
    expect(formatAgo('2026-10-16T14:57:00Z', now)).toBe('há 3 min');
    expect(formatAgo('2026-10-16T12:10:00Z', now)).toBe('há 2 h');
    expect(formatAgo('2026-10-14T12:34:00Z', now)).toMatch(/^em 14\/10 às \d{2}:34$/);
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

describe('formatCnpj', () => {
  it('põe a máscara no CNPJ de 14 dígitos e deixa o resto como veio', () => {
    expect(formatCnpj('12345678000190')).toBe('12.345.678/0001-90');
    expect(formatCnpj('12345678901')).toBe('12345678901');
    expect(formatCnpj('***456789**')).toBe('***456789**');
  });
});

describe('último dia do mês', () => {
  it('sabe o último dia de cada mês', () => {
    expect(endOfMonth('2026-02')).toBe('2026-02-28');
    expect(endOfMonth('2028-02')).toBe('2028-02-29');
    expect(endOfMonth('2026-08')).toBe('2026-08-31');
  });
});
