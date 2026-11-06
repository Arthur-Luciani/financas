#!/usr/bin/env node
// Os diagramas desenhados das docs (#454): cada modelo em tools/diagramas/<nome>.svg vira
// .github/readme/<nome>-claro.svg e <nome>-escuro.svg, trocando os marcadores %cor% pelas paletas abaixo.
// Um desenho só, duas versões: no Markdown, o <picture> escolhe pelo tema de quem vê.
// O diagrama com texto que muda de língua tem um <nome>.textos.json ao lado ({ "pt-BR": {...}, "en": {...} }):
// cada {{chave}} do modelo vira o texto da língua, e saem <nome>-<língua>-claro.svg e <nome>-<língua>-escuro.svg.
// O diagrama animado tem um <nome>.roteiro.mjs ao lado: a cena em passos (tools/diagramas/animacao.mjs). O gerador
// põe o CSS da animação no lugar de /* animação: gerada pelo roteiro */ e a duração do loop em %duracao%.
//
//   node tools/diagramas.mjs            # gera os SVGs
//   node tools/diagramas.mjs --checar   # falha se algum SVG gerado não bate com o modelo
//
// Só node:fs: roda no job `docs` do CI sem `npm ci`.

import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const RAIZ = resolve(dirname(fileURLToPath(import.meta.url)), '..');
export const PASTA_MODELOS = join(RAIZ, 'tools', 'diagramas');
export const PASTA_SAIDA = join(RAIZ, '.github', 'readme');

/** As cores do app (front/src/styles/tokens.css) e o escuro derivado delas: o Cofre não tem tema escuro. */
export const PALETAS = {
  claro: {
    bg: '#f6f2ea', surface: '#fffdf8', sunk: '#faf6ef', ink: '#241c19', soft: '#5f544d', muted: '#8a7f76',
    line: '#e2d9cc', line_strong: '#cbbfae', accent: '#6e2a27', accent_soft: '#f1e7e3', brass: '#b8914a',
    ok: '#2f5a44', ok_soft: '#e3ece6', hatch_a: '#a3978d', hatch_b: '#e4dcd1', bar: '#d9cfc1',
    err: '#8f4430', err_soft: '#fbf1ec',
  },
  escuro: {
    bg: '#1b1614', surface: '#25201d', sunk: '#211b19', ink: '#f1ebe1', soft: '#c9bfb4', muted: '#968a80',
    line: '#3a322d', line_strong: '#54493f', accent: '#d9837a', accent_soft: '#3a2523', brass: '#d8b26a',
    ok: '#7fbf9a', ok_soft: '#20302a', hatch_a: '#7d7168', hatch_b: '#3a322d', bar: '#4a403a',
    err: '#e0957f', err_soft: '#3a2420',
  },
};

/** Troca cada %nome% pelo valor; marcador sem valor é erro (cor esquecida numa das paletas). */
export function preencher(modelo, valores) {
  return modelo.replace(/%([a-z_]+)%/g, (_, nome) => {
    if (!(nome in valores)) throw new Error(`marcador %${nome}% sem valor`);
    return valores[nome];
  });
}

const XML = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' };

/** Troca cada {{chave}} pelo texto, escapado para XML; chave sem texto é erro (frase esquecida numa das línguas). */
export function traduzir(modelo, textos) {
  return modelo.replace(/\{\{([a-zA-Z0-9_]+)\}\}/g, (_, chave) => {
    if (!(chave in textos)) throw new Error(`texto {{${chave}}} sem valor`);
    return String(textos[chave]).replace(/[&<>"]/g, (c) => XML[c]);
  });
}

/** As línguas do <nome>.textos.json: todas com as mesmas chaves. Sem o arquivo, uma versão só, sem língua. */
function linguas(modelos, nome) {
  const caminho = join(modelos, nome.replace(/\.svg$/, '.textos.json'));
  if (!existsSync(caminho)) return { '': {} };
  const textos = JSON.parse(readFileSync(caminho, 'utf8'));
  const [primeira, ...outras] = Object.keys(textos);
  const chaves = Object.keys(textos[primeira]).sort().join();
  for (const lingua of outras) {
    if (Object.keys(textos[lingua]).sort().join() !== chaves) throw new Error(`${caminho}: "${lingua}" e "${primeira}" têm chaves diferentes`);
  }
  return textos;
}

export const MARCA_ANIMACAO = '/* animação: gerada pelo roteiro */';

/** O CSS da animação do roteiro, no lugar da marca; sem roteiro, o modelo como está. */
async function animar(modelos, nome, modelo) {
  const roteiro = join(modelos, nome.replace(/\.svg$/, '.roteiro.mjs'));
  if (!existsSync(roteiro)) return { modelo, duracao: {} };
  if (!modelo.includes(MARCA_ANIMACAO)) throw new Error(`${nome}: tem roteiro, mas falta ${MARCA_ANIMACAO} no <style>`);
  const { default: cena } = await import(pathToFileURL(roteiro).href);
  const { T, css } = cena();
  return { modelo: modelo.replace(MARCA_ANIMACAO, css), duracao: { duracao: String(T).replace('.', ',') } };
}

/** Os arquivos que os modelos geram: { caminho: conteúdo }. */
export async function gerar({ modelos = PASTA_MODELOS, saida = PASTA_SAIDA } = {}) {
  const arquivos = {};
  for (const nome of readdirSync(modelos).filter((n) => n.endsWith('.svg')).sort()) {
    const { modelo, duracao } = await animar(modelos, nome, readFileSync(join(modelos, nome), 'utf8'));
    for (const [lingua, textos] of Object.entries(linguas(modelos, nome))) {
      const traduzido = lingua ? traduzir(modelo, { ...textos, lingua }) : modelo;
      for (const [tema, cores] of Object.entries(PALETAS)) {
        const sufixo = lingua ? `-${lingua}-${tema}` : `-${tema}`;
        arquivos[join(saida, nome.replace(/\.svg$/, `${sufixo}.svg`))] = preencher(traduzido, { ...cores, ...duracao, tema });
      }
    }
  }
  return arquivos;
}

/** Os SVGs gerados que faltam ou não batem com o modelo, e os SVGs da saída que nenhum modelo gera mais (sobras). */
export async function desatualizados({ modelos = PASTA_MODELOS, saida = PASTA_SAIDA } = {}) {
  const arquivos = await gerar({ modelos, saida });
  const fora = Object.entries(arquivos)
    .filter(([caminho, conteudo]) => !existsSync(caminho) || readFileSync(caminho, 'utf8') !== conteudo)
    .map(([caminho]) => caminho);
  const sobras = existsSync(saida)
    ? readdirSync(saida).filter((n) => n.endsWith('.svg')).map((n) => join(saida, n)).filter((c) => !(c in arquivos))
    : [];
  return [...fora, ...sobras.map((c) => `${c} (sobra: apague)`)];
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  if (process.argv.includes('--checar')) {
    const fora = await desatualizados();
    if (fora.length) {
      console.error(`Desatualizado (rode node tools/diagramas.mjs):\n${fora.map((c) => `  ${c}`).join('\n')}`);
      process.exit(1);
    }
    console.log('Diagramas em dia.');
  } else {
    for (const [caminho, conteudo] of Object.entries(await gerar())) {
      mkdirSync(dirname(caminho), { recursive: true });
      writeFileSync(caminho, conteudo);
      console.log(`gerado ${caminho.slice(RAIZ.length + 1)}`);
    }
  }
}
