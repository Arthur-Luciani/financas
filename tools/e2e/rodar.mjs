#!/usr/bin/env node
// Roda as jornadas ponta a ponta (#174) sobre a demonstração do jar da branch:
//
//   node tools/e2e/rodar.mjs [--jar caminho] [--sem-build] [--porta 7321] [--saida pasta] [arquivo.e2e.mjs…]
//
// Sobe a demo como o comprovar-pr.mjs (monta o jar com `mvn package -DskipTests`, a menos que haja --jar ou
// --sem-build), espera a semeadura, roda `node --test` nos arquivos *.e2e.mjs um por vez e encerra a demo.
// Pede `npm ci --prefix tools` e o Chromium do Playwright (`node tools/comprovar-pr.mjs checar`).

import { spawnSync } from 'node:child_process';
import { readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

import { encerrar, PORTA_PADRAO, subir } from '../comprovar-pr.mjs';

const PASTA = dirname(fileURLToPath(import.meta.url));

/** Separa as opções (`--chave valor`, `--chave`) dos arquivos. */
export function lerArgumentos(argv) {
  const opcoes = {};
  const arquivos = [];
  for (let i = 0; i < argv.length; i++) {
    if (!argv[i].startsWith('--')) { arquivos.push(argv[i]); continue; }
    const nome = argv[i].slice(2);
    const proximo = argv[i + 1];
    if (nome === 'sem-build' || proximo === undefined || proximo.startsWith('--')) opcoes[nome] = true;
    else { opcoes[nome] = proximo; i++; }
  }
  return { opcoes, arquivos };
}

/**
 * O health responde antes da semeadura da demonstração terminar: só depois dela o Início tem meses. Sem esperar,
 * a primeira jornada vê uma demo vazia. Sai daqui quando o `subir` esperar por ela (#233).
 */
export async function esperarSemeadura(base, { limiteMs = 60_000, consultar = (url) => fetch(url, { signal: AbortSignal.timeout(2000) }).then((r) => r.json()) } = {}) {
  const fim = Date.now() + limiteMs;
  while (Date.now() < fim) {
    try {
      const visao = await consultar(`${base}/api/overview`);
      // os meses vêm do sync e a fila de revisão, do cadastro que a semeadura grava depois dele
      if (visao.months?.length > 0 && visao.toReview?.length > 0) return visao;
    } catch { /* ainda subindo */ }
    await new Promise((ok) => setTimeout(ok, 500));
  }
  throw new Error(`A demonstração não terminou de semear em ${limiteMs / 1000}s.`);
}

async function principal(argv) {
  const { opcoes, arquivos } = lerArgumentos(argv);
  for (const nome of ['jar', 'porta', 'saida']) {
    if (nome in opcoes && opcoes[nome] === true) throw Object.assign(new Error(`A opção --${nome} pede um valor.`), { amigavel: true });
  }
  const porta = opcoes.porta ? Number(opcoes.porta) : PORTA_PADRAO;
  if (!Number.isInteger(porta) || porta < 1 || porta > 65_535) throw Object.assign(new Error(`Porta inválida: ${opcoes.porta}.`), { amigavel: true });
  const alvos = arquivos.length > 0
    ? arquivos.map((a) => resolve(a))
    : readdirSync(PASTA).filter((a) => a.endsWith('.e2e.mjs')).sort().map((a) => join(PASTA, a));
  const base = `http://127.0.0.1:${porta}`;
  try {
    await subir({ jar: opcoes.jar, semBuild: opcoes['sem-build'] === true, porta });
    await esperarSemeadura(base);
    const resultado = spawnSync(process.execPath, ['--test', '--test-concurrency=1', ...alvos], {
      stdio: 'inherit',
      env: { ...process.env, E2E_BASE: base, ...(opcoes.saida ? { E2E_SAIDA: resolve(opcoes.saida) } : {}) },
    });
    return resultado.status ?? 1;
  } finally {
    encerrar();
  }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  principal(process.argv.slice(2)).then(
    (codigo) => { process.exitCode = codigo; },
    (erro) => { console.error(erro.amigavel ? `Erro: ${erro.message}` : erro); process.exitCode = 1; },
  );
}
