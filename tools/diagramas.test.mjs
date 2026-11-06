import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { PALETAS, desatualizados, gerar, preencher, traduzir } from './diagramas.mjs';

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

test('traduzir troca os textos, escapa o XML e recusa chave sem texto', () => {
  assert.equal(traduzir('<text>{{a}}</text>', { a: 'PR & "main" <x>' }), '<text>PR &amp; &quot;main&quot; &lt;x&gt;</text>');
  assert.throws(() => traduzir('{{falta}}', {}), /\{\{falta\}\} sem valor/);
});

test('com o .textos.json, cada língua gera as duas versões', () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos'));
  writeFileSync(join(pasta, 'modelos', 'b.svg'), '<svg fill="%bg%" lang="{{lingua}}">{{oi}}</svg>');
  writeFileSync(join(pasta, 'modelos', 'b.textos.json'), JSON.stringify({ 'pt-BR': { oi: 'olá' }, en: { oi: 'hi' } }));
  const arquivos = gerar({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') });
  const nomes = Object.keys(arquivos).map((c) => c.slice(join(pasta, 'saida').length + 1));
  assert.deepEqual(nomes, ['b-pt-BR-claro.svg', 'b-pt-BR-escuro.svg', 'b-en-claro.svg', 'b-en-escuro.svg']);
  assert.equal(arquivos[join(pasta, 'saida', 'b-en-claro.svg')], `<svg fill="${PALETAS.claro.bg}" lang="en">hi</svg>`);
});

test('línguas com chaves diferentes são erro', () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos'));
  writeFileSync(join(pasta, 'modelos', 'c.svg'), '{{oi}}');
  writeFileSync(join(pasta, 'modelos', 'c.textos.json'), JSON.stringify({ 'pt-BR': { oi: 'olá', tchau: 'tchau' }, en: { oi: 'hi' } }));
  assert.throws(() => gerar({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') }), /chaves diferentes/);
});

test('SVG na saída que nenhum modelo gera é sobra', () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos')); mkdirSync(join(pasta, 'saida'));
  writeFileSync(join(pasta, 'modelos', 'a.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'a-claro.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'a-escuro.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'velho-claro.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'print.png'), '');
  assert.deepEqual(desatualizados({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') }),
    [`${join(pasta, 'saida', 'velho-claro.svg')} (sobra: apague)`]);
});

test('nenhuma tag dos modelos repete um atributo (o navegador para de desenhar ali)', () => {
  const repetidos = [];
  for (const [caminho, conteudo] of Object.entries(gerar())) {
    for (const [tag] of conteudo.matchAll(/<[a-zA-Z][^<>]*>/g)) {
      const nomes = [...tag.matchAll(/\s([a-zA-Z:-]+)=/g)].map((m) => m[1]);
      const dup = nomes.find((n, i) => nomes.indexOf(n) !== i);
      if (dup) repetidos.push(`${caminho.split('/').pop()}: ${dup} em ${tag.slice(0, 60)}`);
    }
  }
  assert.deepEqual(repetidos, []);
});

test('os SVGs do repositório estão em dia com os modelos', () => {
  assert.deepEqual(desatualizados(), [], 'rode node tools/diagramas.mjs e commite o .github/readme/');
});
