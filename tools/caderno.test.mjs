import { strict as assert } from 'node:assert';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';

import {
  PASTA_MODELOS, PONTO_CONTEUDO, caminhoDoModelo, linhasForaDaPauta, medir, montar, opcoesDoProxy, problemasDaProva,
} from './caderno.mjs';

const RAIZ = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const EXEMPLOS = join(RAIZ, '.claude', 'skills', 'piloto-simulator', 'exemplos');
const MODELOS = ['mapa', 'debrief'];
const ler = (caminho) => readFileSync(caminho, 'utf8');
const modelo = (nome) => ler(join(PASTA_MODELOS, `${nome}.html`));
const amostra = (nome) => ({ conteudo: ler(join(EXEMPLOS, nome, 'conteudo.html')), prova: JSON.parse(ler(join(EXEMPLOS, nome, 'prova.json'))) });

function questao(id, extra = {}) {
  return {
    id, resumo: 'Resumo', enunciado: 'O que acontece se…', explicacao: '<p>Porque sim.</p>', certa: 'b',
    opcoes: [{ id: 'a', texto: 'A' }, { id: 'b', texto: 'B' }], fontes: ['Classifier.java:237'], ...extra,
  };
}
const prova = (questoes) => ({ id: '537-mapa-classificacao-1', area: 'classificação', commit: 'abc1234', questoes });

/** As partes fixas da página: os <style> e os <script> que não são o JSON da prova. */
function partesFixas(html) {
  return [...html.matchAll(/<style>[\s\S]*?<\/style>|<script>[\s\S]*?<\/script>/g)].map((m) => m[0]);
}

describe('montar', () => {
  for (const nome of MODELOS) {
    test(`o modelo ${nome} tem os dois pontos de encaixe e a amostra montada guarda o CSS e os scripts`, () => {
      const m = modelo(nome);
      assert.equal(m.split(PONTO_CONTEUDO).length, 2);
      assert.match(m, /<script type="application\/json" id="prova">/);
      const { conteudo, prova: p } = amostra(nome);
      const pagina = montar(m, conteudo, p);
      assert.deepEqual(partesFixas(pagina), partesFixas(m));
      assert.ok(partesFixas(m).length >= 3, 'o CSS, o script da prova e o do encaixe');
      // tirando o que entrou nos dois pontos, sobra o modelo
      const semConteudo = pagina.replace(conteudo.trim(), PONTO_CONTEUDO)
        .replace(/(<script type="application\/json" id="prova">)[\s\S]*?(<\/script>)/, '$1{}$2');
      assert.equal(semConteudo, m);
      const json = pagina.match(/<script type="application\/json" id="prova">([\s\S]*?)<\/script>/)[1];
      assert.deepEqual(JSON.parse(json), p);
    });
  }

  test('o JSON da prova não fecha a tag do script', () => {
    const p = prova([questao('q1', { enunciado: 'E se o texto trouxer </script><script>alert(1)</script>?' })]);
    const pagina = montar(modelo('mapa'), '<title>T</title>', p);
    const json = pagina.match(/<script type="application\/json" id="prova">([\s\S]*?)<\/script>/)[1];
    assert.doesNotMatch(json, /</);
    assert.deepEqual(JSON.parse(json), p);
  });

  test('recusa a prova sem id, sem questões, com mais de 5, sem a certa entre as opções ou sem fontes', () => {
    const casos = [
      [{ ...prova([questao('q1')]), id: undefined }, /não tem `id`/],
      [prova([]), /não tem `questoes`/],
      [{ id: 'x', commit: 'abc1234' }, /não tem `questoes`/],
      [prova(['q1', 'q2', 'q3', 'q4', 'q5', 'q6'].map((id) => questao(id))), /6 questões; o máximo é 5/],
      [prova([questao('q1', { certa: 'z' })]), /a questão "q1" não tem a `certa` entre as `opcoes`/],
      [prova([questao('q1', { fontes: [] })]), /a questão "q1" não tem `fontes`/],
      [prova([questao('q1', { fontes: undefined })]), /a questão "q1" não tem `fontes`/],
      [prova([questao('q1', { opcoes: [{ id: 'a', texto: 'A' }, { id: 'a', texto: 'B' }], certa: 'a' })]), /repete o `id` de uma opção/],
      [prova([questao('q1', { explicacao: '<p onclick="x()">Porque</p>' })]), /outra marcação além de p, b/],
      [prova([questao('q1', { explicacao: '<img src=x onerror=alert(1)>' })]), /outra marcação além de p, b/],
      [prova([questao('q1', { explicacao: '<style>.folha{gap:0}</style>' })]), /outra marcação além de p, b/],
    ];
    for (const [p, erro] of casos) assert.throws(() => montar(modelo('mapa'), '<title>T</title>', p), erro);
    assert.deepEqual(problemasDaProva(prova(['q1', 'q2', 'q3', 'q4', 'q5'].map((id) => questao(id)))), []);
    assert.deepEqual(problemasDaProva(prova([questao('q1', { explicacao: '<p>A <b>conta</b> fica,<br/> o <mark>nome</mark> não.</p>' })])), []);
  });

  test('recusa o conteúdo sem <title> ou com o que muda o visual ou roda código', () => {
    const p = prova([questao('q1')]);
    assert.throws(() => montar(modelo('mapa'), '<p>sem título</p>', p), /<title>/);
    for (const ruim of ['<script>x()</script>', '<style>p{}</style>', '<link rel="stylesheet" href="x.css">',
      '<img src="x" alt="">', '<p onclick="x()">a</p>', '<a href="javascript:x()">a</a>', '<iframe src="x"></iframe>']) {
      assert.throws(() => montar(modelo('mapa'), `<title>T</title>${ruim}`, p), /o visual e a prova são do modelo/, ruim);
    }
  });

  test('o proxy do ambiente vai ao Chromium com usuário e senha à parte e as exceções', () => {
    assert.deepEqual(opcoesDoProxy({}), {});
    assert.deepEqual(opcoesDoProxy({ HTTPS_PROXY: 'http://proxy:3128' }), { proxy: { server: 'http://proxy:3128' } });
    assert.deepEqual(opcoesDoProxy({ https_proxy: 'http://ana:s%40nha@proxy:3128', NO_PROXY: 'localhost,127.0.0.1' }),
      { proxy: { server: 'http://proxy:3128', username: 'ana', password: 's@nha', bypass: 'localhost,127.0.0.1' } });
  });

  test('o modelo pelo nome é o da skill; pelo caminho, o arquivo', () => {
    assert.equal(caminhoDoModelo('debrief'), join(PASTA_MODELOS, 'debrief.html'));
    assert.equal(caminhoDoModelo('outro/modelo.html'), resolve('outro/modelo.html'));
  });
});

describe('o script da prova no modelo', () => {
  for (const nome of MODELOS) {
    test(`${nome}: grava prova/<id da questão> com os cinco campos e avisa quando não dá para guardar`, () => {
      const m = modelo(nome);
      assert.match(m, /db\.doc\('prova\/' \+ id\)\.set\(\{ escolha: s\.escolha, certeza: s\.certeza, porque: s\.porque, entregueEm: s\.entregueEm, destino: s\.destino \}\)/);
      assert.match(m, /fila\[id\] \|\| Promise\.resolve\(\)/, 'uma escrita por vez em cada documento');
      assert.match(m, /Resposta vista só nesta tela/);
      assert.match(m, /nao_sabia: 'eu não sabia', estranho: 'o sistema está estranho'/);
      assert.match(m, /\['chute', 'acho', 'sei'\]/);
    });
  }

  test('os dois modelos têm o mesmo script da prova, o mesmo encaixe e o mesmo CSS de base', () => {
    const [mapa, debrief] = MODELOS.map((n) => partesFixas(modelo(n)));
    assert.equal(mapa[1], debrief[1]);
    assert.equal(mapa[2], debrief[2]);
    const base = mapa[0].slice(0, mapa[0].indexOf('/* várias perguntas */'));
    assert.ok(debrief[0].startsWith(base));
  });
});

describe('linhasForaDaPauta', () => {
  const texto = (pe, extra = {}) => ({ elemento: 'p', texto: 't', linha: 1, pe, tipo: 'texto', ...extra });

  test('o pé na pauta passa, com tolerância de 1 px para cada lado', () => {
    assert.deepEqual(linhasForaDaPauta([texto(60), texto(90.9), texto(119.1), texto(30)], 30), []);
  });

  test('acusa o pé fora da pauta, com o desvio até a pauta mais perto', () => {
    const fora = linhasForaDaPauta([texto(64.4), texto(88.5), texto(61.01)], 30);
    assert.deepEqual(fora.map((l) => [l.pe, l.desvio]), [[64.4, 4.4], [88.5, 1.5], [61.01, 1.01]]);
  });

  test('ignora o que não é texto: caixa, post-it, desenho, controle', () => {
    const outros = ['caixa', 'postit', 'desenho', 'controle'].map((tipo) => texto(47, { tipo }));
    assert.deepEqual(linhasForaDaPauta(outros, 30), []);
    assert.equal(linhasForaDaPauta([...outros, texto(47)], 30).length, 1);
  });

  test('outra altura de pauta', () => {
    assert.deepEqual(linhasForaDaPauta([texto(48), texto(50)], 24).map((l) => l.pe), [50]);
  });
});

async function temChromium() {
  try {
    const { chromium } = await import('playwright');
    return existsSync(chromium.executablePath());
  } catch { return false; }
}
const semChromium = !(await temChromium()) && 'sem o Chromium do Playwright (npm ci --prefix tools && npx --prefix tools playwright install chromium)';

describe('medir', { skip: semChromium }, () => {
  for (const nome of MODELOS) {
    test(`a amostra do ${nome}, montada pelo modelo, não tem linha fora da pauta em 1440×900 nem em 390×844`, async () => {
      const pasta = mkdtempSync(join(tmpdir(), 'caderno-'));
      try {
        const { conteudo, prova: p } = amostra(nome);
        const pagina = join(pasta, `${nome}.html`);
        writeFileSync(pagina, montar(modelo(nome), conteudo, p));
        const resultado = await medir(pagina, { fotos: join(pasta, 'fotos') });
        assert.deepEqual(resultado.map((r) => r.viewport), ['1440×900', '390×844']);
        for (const r of resultado) {
          assert.ok(r.linhas > 40, `${r.viewport}: mediu ${r.linhas} linhas`);
          assert.deepEqual(r.fora, [], `${r.viewport}: ${JSON.stringify(r.fora)}`);
        }
        const legendas = JSON.parse(ler(join(pasta, 'fotos', 'legendas.json')));
        assert.deepEqual(legendas.map((l) => l.arquivo), [`${nome}-pc.png`, `${nome}-celular.png`]);
        for (const { arquivo } of legendas) assert.ok(existsSync(join(pasta, 'fotos', arquivo)));
      } finally {
        rmSync(pasta, { recursive: true, force: true });
      }
    });
  }

  test('o script da prova grava a resposta entregue antes do banco, uma escrita por vez, e sem banco avisa', async () => {
    const { chromium } = await import('playwright');
    const pasta = mkdtempSync(join(tmpdir(), 'caderno-'));
    const navegador = await chromium.launch();
    try {
      const { conteudo, prova: p } = amostra('mapa');
      const pagina = join(pasta, 'prova.html');
      writeFileSync(pagina, montar(modelo('mapa'), conteudo, p));
      const responder = async (aba) => {
        await aba.click('#regra-muda-op-a');
        await aba.click('[data-q="regra-muda"][data-c="sei"]');
        await aba.click('#regra-muda-go');
      };

      // o banco chega 300 ms depois; cada escrita demora 100 ms
      const comBanco = await navegador.newPage();
      await comBanco.addInitScript(() => {
        window.gravados = [];
        const banco = { doc: (caminho) => ({
          get: async () => ({ exists: false, data: () => undefined }),
          set: (dados) => new Promise((ok) => setTimeout(() => { window.gravados.push({ caminho, ...dados }); ok(); }, 100)),
        }) };
        window.claude = { use: () => new Promise((ok) => setTimeout(() => ok(banco), 300)) };
      });
      await comBanco.goto(`file://${pagina}`);
      await responder(comBanco);
      await comBanco.waitForFunction(() => window.gravados.length === 1);
      await comBanco.click('[data-q="regra-muda"][data-d="nao_sabia"]');
      await comBanco.click('[data-q="regra-muda"][data-d="estranho"]');
      await comBanco.waitForFunction(() => window.gravados.length === 3);
      const gravados = await comBanco.evaluate(() => window.gravados);
      assert.deepEqual(gravados.map((g) => [g.caminho, g.escolha, g.certeza]), Array(3).fill(['prova/regra-muda', 'a', 'sei']));
      assert.ok(gravados[0].entregueEm);
      assert.deepEqual(Object.keys(gravados[0]).sort(), ['caminho', 'certeza', 'destino', 'entregueEm', 'escolha', 'porque']);
      assert.equal(gravados.at(-1).destino, 'estranho');
      assert.equal(await comBanco.textContent('#regra-muda-msg'), 'Resposta guardada.');

      const semBanco = await navegador.newPage();
      await semBanco.goto(`file://${pagina}`);
      await responder(semBanco);
      assert.equal(await semBanco.textContent('#regra-muda-msg'), 'Resposta vista só nesta tela: aqui não dá para guardar.');
    } finally {
      await navegador.close();
      rmSync(pasta, { recursive: true, force: true });
    }
  });

  test('acusa o parágrafo que saiu da pauta', async () => {
    const pasta = mkdtempSync(join(tmpdir(), 'caderno-'));
    try {
      const { conteudo, prova: p } = amostra('mapa');
      const torto = conteudo.replace('<p class="tese">', '<p class="tese" style="padding-top: 7px">');
      const pagina = join(pasta, 'torto.html');
      writeFileSync(pagina, montar(modelo('mapa'), torto, p));
      const resultado = await medir(pagina);
      for (const r of resultado) assert.ok(r.fora.some((l) => l.elemento === 'p.tese'), `${r.viewport}: ${JSON.stringify(r.fora)}`);
    } finally {
      rmSync(pasta, { recursive: true, force: true });
    }
  });
});
