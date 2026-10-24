// O que dá para provar sem navegador nem demonstração no ar: os helpers das jornadas ponta a ponta (#174).
import assert from 'node:assert/strict';
import test from 'node:test';

import { lerArgumentos } from './e2e/rodar.mjs';
import { brl, doMesmoFavorecido, texto } from './e2e/suporte.mjs';

test('brl escreve o dinheiro como a tela: espaço normalizado, sinal de menos tipográfico', () => {
  assert.equal(brl(1234.5), 'R$ 1.234,50');
  assert.equal(brl(-70.54), '−R$ 70,54');
  assert.equal(brl(0), 'R$ 0,00');
  assert.equal(brl(1814.35, { sinal: true }), '+R$ 1.814,35');
  assert.equal(brl(-3, { sinal: true }), '−R$ 3,00');
  assert.equal(brl(-0.004), 'R$ 0,00', 'o sinal segue os centavos que a tela mostra');
});

test('texto junta quebras de linha e espaços sem quebra', () => {
  assert.equal(texto('Gasto do dia a dia\n R$ 6.421,64 '), 'Gasto do dia a dia R$ 6.421,64');
});

test('lerArgumentos separa opções com valor, opções soltas e arquivos', () => {
  assert.deepEqual(
    lerArgumentos(['--jar', 'a.jar', '--sem-build', 'x.e2e.mjs', '--porta', '7400', '--saida']),
    { opcoes: { jar: 'a.jar', 'sem-build': true, porta: '7400', saida: true }, arquivos: ['x.e2e.mjs'] },
  );
  assert.deepEqual(lerArgumentos([]), { opcoes: {}, arquivos: [] });
});

test('doMesmoFavorecido acha duas saídas pendentes do mesmo favorecido que dá para lembrar', () => {
  const pendente = (payeeName, amount, remember = true) => ({
    payeeName,
    remember,
    transaction: { entries: [{ role: 'FACT', amount }] },
  });
  const a = pendente('Padaria', -10);
  const b = pendente('Posto', -20);
  const c = pendente('Padaria', -30);
  assert.deepEqual(doMesmoFavorecido([a, b, c]), [a, c]);
  assert.deepEqual(doMesmoFavorecido([a, b]), []);
  assert.deepEqual(doMesmoFavorecido([a, pendente('Padaria', -5, false)]), []);
  assert.deepEqual(doMesmoFavorecido([a, pendente('Padaria', 15)]), [], 'uma entrada não dá base a uma saída');
});
