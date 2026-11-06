import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { PALETAS, desatualizados, gerar, preencher } from './diagramas.mjs';

test('preencher troca os marcadores e recusa marcador sem valor', () => {
  assert.equal(preencher('fill="%bg%" %tema%', { bg: '#fff', tema: 'claro' }), 'fill="#fff" claro');
  assert.throws(() => preencher('%nada%', {}), /%nada% sem valor/);
});

test('as duas paletas têm as mesmas cores', () => {
  assert.deepEqual(Object.keys(PALETAS.claro).sort(), Object.keys(PALETAS.escuro).sort());
});

test('cada modelo gera a versão clara e a escura', () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos'));
  writeFileSync(join(pasta, 'modelos', 'a.svg'), '<svg fill="%bg%"/>');
  const arquivos = gerar({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') });
  assert.deepEqual(Object.values(arquivos), [`<svg fill="${PALETAS.claro.bg}"/>`, `<svg fill="${PALETAS.escuro.bg}"/>`]);
  assert.deepEqual(Object.keys(arquivos).map((c) => c.slice(join(pasta, 'saida').length + 1)), ['a-claro.svg', 'a-escuro.svg']);
});

test('os SVGs do repositório estão em dia com os modelos', () => {
  assert.deepEqual(desatualizados(), [], 'rode node tools/diagramas.mjs e commite o .github/readme/');
});
