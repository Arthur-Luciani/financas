import { formatPayload } from './source-record';

describe('como veio do banco', () => {
  const payload = '{"id":"tx-1","description":"PIX ENVIADO","amount":-60.5,"balance":1234.56,"paymentData":{"receiver":{"name":"Pessoa"}}}';

  it('o JSON da fonte, indentado', () => {
    expect(formatPayload(payload, false)).toBe(
      [
        '{',
        '  "id": "tx-1",',
        '  "description": "PIX ENVIADO",',
        '  "amount": -60.5,',
        '  "balance": 1234.56,',
        '  "paymentData": {',
        '    "receiver": {',
        '      "name": "Pessoa"',
        '    }',
        '  }',
        '}',
      ].join('\n'),
    );
  });

  it('com os valores escondidos, troca os valores em reais por pontos', () => {
    const hidden = formatPayload(payload, true);

    expect(hidden).toContain('"amount": "••••"');
    expect(hidden).toContain('"balance": "••••"');
    expect(hidden).toContain('"id": "tx-1"');
    expect(hidden).not.toContain('60.5');
  });

  it('aceita o JSON já lido (a API manda o objeto)', () => {
    expect(formatPayload({ amount: -60.5, id: 'tx-1' }, false)).toBe(['{', '  "amount": -60.5,', '  "id": "tx-1"', '}'].join('\n'));
    expect(formatPayload({ amount: -60.5 }, true)).toContain('"amount": "••••"');
  });

  it('o que não é JSON volta como veio', () => {
    expect(formatPayload('linha do extrato', false)).toBe('linha do extrato');
  });
});
