import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { PALETAS, desatualizados, gerar, preencher, traduzir } from './diagramas.mjs';
import { animacao, bezier } from './diagramas/animacao.mjs';

test('preencher troca os marcadores e recusa marcador sem valor', () => {
  assert.equal(preencher('fill="%bg%" %tema%', { bg: '#fff', tema: 'claro' }), 'fill="#fff" claro');
  assert.throws(() => preencher('%nada%', {}), /%nada% sem valor/);
});

test('as duas paletas têm as mesmas cores', () => {
  assert.deepEqual(Object.keys(PALETAS.claro).sort(), Object.keys(PALETAS.escuro).sort());
});

test('cada modelo gera a versão clara e a escura', async () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos'));
  writeFileSync(join(pasta, 'modelos', 'a.svg'), '<svg fill="%bg%"/>');
  const arquivos = await gerar({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') });
  assert.deepEqual(Object.values(arquivos), [`<svg fill="${PALETAS.claro.bg}"/>`, `<svg fill="${PALETAS.escuro.bg}"/>`]);
  assert.deepEqual(Object.keys(arquivos).map((c) => c.slice(join(pasta, 'saida').length + 1)), ['a-claro.svg', 'a-escuro.svg']);
});

test('traduzir troca os textos, escapa o XML e recusa chave sem texto', () => {
  assert.equal(traduzir('<text>{{a}}</text>', { a: 'PR & "main" <x>' }), '<text>PR &amp; &quot;main&quot; &lt;x&gt;</text>');
  assert.throws(() => traduzir('{{falta}}', {}), /\{\{falta\}\} sem valor/);
});

test('com o .textos.json, cada língua gera as duas versões', async () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos'));
  writeFileSync(join(pasta, 'modelos', 'b.svg'), '<svg fill="%bg%" lang="{{lingua}}">{{oi}}</svg>');
  writeFileSync(join(pasta, 'modelos', 'b.textos.json'), JSON.stringify({ 'pt-BR': { oi: 'olá' }, en: { oi: 'hi' } }));
  const arquivos = await gerar({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') });
  const nomes = Object.keys(arquivos).map((c) => c.slice(join(pasta, 'saida').length + 1));
  assert.deepEqual(nomes, ['b-pt-BR-claro.svg', 'b-pt-BR-escuro.svg', 'b-en-claro.svg', 'b-en-escuro.svg']);
  assert.equal(arquivos[join(pasta, 'saida', 'b-en-claro.svg')], `<svg fill="${PALETAS.claro.bg}" lang="en">hi</svg>`);
});

test('línguas com chaves diferentes são erro', async () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos'));
  writeFileSync(join(pasta, 'modelos', 'c.svg'), '{{oi}}');
  writeFileSync(join(pasta, 'modelos', 'c.textos.json'), JSON.stringify({ 'pt-BR': { oi: 'olá', tchau: 'tchau' }, en: { oi: 'hi' } }));
  await assert.rejects(() => gerar({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') }), /chaves diferentes/);
});

test('SVG na saída que nenhum modelo gera é sobra', async () => {
  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos')); mkdirSync(join(pasta, 'saida'));
  writeFileSync(join(pasta, 'modelos', 'a.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'a-claro.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'a-escuro.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'velho-claro.svg'), '<svg/>');
  writeFileSync(join(pasta, 'saida', 'print.png'), '');
  assert.deepEqual(await desatualizados({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') }),
    [`${join(pasta, 'saida', 'velho-claro.svg')} (sobra: apague)`]);
});

test('nenhuma tag dos modelos repete um atributo (o navegador para de desenhar ali)', async () => {
  const repetidos = [];
  for (const [caminho, conteudo] of Object.entries(await gerar())) {
    for (const [tag] of conteudo.matchAll(/<[a-zA-Z][^<>]*>/g)) {
      const nomes = [...tag.matchAll(/\s([a-zA-Z:-]+)=/g)].map((m) => m[1]);
      const dup = nomes.find((n, i) => nomes.indexOf(n) !== i);
      if (dup) repetidos.push(`${caminho.split('/').pop()}: ${dup} em ${tag.slice(0, 60)}`);
    }
  }
  assert.deepEqual(repetidos, []);
});

test('os SVGs do repositório estão em dia com os modelos', async () => {
  assert.deepEqual(await desatualizados(), [], 'rode node tools/diagramas.mjs e commite o .github/readme/');
});

test('a animação anda a velocidade fixa, e o modelo com roteiro recebe o CSS no lugar da marca', async () => {
  const cena = animacao({ velocidade: 100, inicio: 0, nos: { a: [0, 0, 10, 10], b: [200, 0, 10, 10] }, raios: { p: 4 } });
  const caminho = cena.cam('p', 'a', [], 'b');
  assert.deepEqual(caminho, [[4, 0], [196, 0]]);         // a borda, mais o raio + 2 px para dentro
  cena.mv('p', caminho);
  assert.equal(Math.round(cena.t * 100) / 100, 1.92);    // 192 px a 100 px/s
  cena.aparece('x');
  const { T, css } = cena.css({ folga: 0.08 });
  assert.equal(T, 2);
  assert.match(css, /@keyframes p \{/);
  assert.match(css, /\.anim \.x \{ animation: x 2s linear infinite; \}/);
  assert.deepEqual(bezier([0, 0], [0, 0], [10, 10], [10, 10], 2), [[0, 0], [5, 5], [10, 10]]);

  const pasta = mkdtempSync(join(tmpdir(), 'diagramas-'));
  mkdirSync(join(pasta, 'modelos'));
  writeFileSync(join(pasta, 'modelos', 'd.svg'), '<!-- %duracao% s --><style>/* animação: gerada pelo roteiro */</style>');
  writeFileSync(join(pasta, 'modelos', 'd.roteiro.mjs'),
    `import { animacao } from ${JSON.stringify(new URL('./diagramas/animacao.mjs', import.meta.url).href)};
     export default () => { const c = animacao({ velocidade: 100, inicio: 0 }); c.mv('p', [[0, 0], [100, 0]]); return c.css({ folga: 0 }); };`);
  const [claro] = Object.values(await gerar({ modelos: join(pasta, 'modelos'), saida: join(pasta, 'saida') }));
  assert.match(claro, /^<!-- 1 s --><style>\.anim \.p \{ animation: p 1s/);
});
