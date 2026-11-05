#!/usr/bin/env node
// O CI não testa de novo o código que já passou (#448, docs/operacao.md "O que o CI roda"). Dois commits com os
// mesmos arquivos têm a mesma árvore (`git rev-parse HEAD^{tree}`): o PR final de uma entrega, o merge na main e
// um push que só refaz o que outro PR testou costumam cair numa árvore que um CI verde já testou. Esse CI deixa
// um artefato `testado-<árvore>` (job `registrar`); este script o procura pela API, que busca no repositório
// inteiro (o cache do GitHub, não: ele é separado por branch). O merge do PR de versão do release-please também
// pula, porque só muda a versão e o CHANGELOG. Sem dependências; as decisões são funções puras (ja-testado.test.mjs).
//
//   node tools/ja-testado.mjs procurar    # job ja-testado do CI: escreve pular, arvore e motivo no GITHUB_OUTPUT

import { execFileSync } from 'node:child_process';
import { appendFileSync, realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

export const PREFIXO = 'testado-';
export const WORKFLOW_CI = '.github/workflows/ci.yml';

/** Os arquivos que o PR de versão do release-please muda (release-please-config.json: o pom e o package do front). */
export const ARQUIVOS_DE_VERSAO = [
  'CHANGELOG.md',
  '.release-please-manifest.json',
  'back/pom.xml',
  'front/package.json',
  'front/package-lock.json',
];

export const nomeDoArtefato = (arvore) => `${PREFIXO}${arvore}`;

/**
 * Se o commit é o merge do PR de versão: o título que o release-please dá (`chore(main): release X.Y.Z`, com o
 * `(#N)` do squash) e nenhum arquivo além dos da versão. Os dois juntos: um PR comum que só mexe no pom não pula.
 */
export function soVersao({ titulo, arquivos }) {
  return (
    /^chore\(main\): release \d+\.\d+\.\d+\b/.test(titulo) &&
    arquivos.length > 0 &&
    arquivos.every((a) => ARQUIVOS_DE_VERSAO.includes(a))
  );
}

/**
 * Entre os artefatos com o nome da árvore, o de um CI verde: não expirado e de uma execução do workflow CI que
 * terminou em `success`. `execucoes` traz cada execução pelo id (o que a API devolve em /actions/runs/{id}).
 * Devolve a execução, ou null.
 */
export function execucaoQueTestou({ arvore, artefatos, execucoes }) {
  for (const a of artefatos) {
    if (a.name !== nomeDoArtefato(arvore) || a.expired) continue;
    const run = execucoes.get(a.workflow_run?.id);
    if (run && run.path === WORKFLOW_CI && run.conclusion === 'success') return run;
  }
  return null;
}

/** A decisão do job: pular (e por quê) ou rodar tudo. */
export function decidir({ evento, titulo = '', arquivos = [], testadaPor = null }) {
  if (evento === 'push' && soVersao({ titulo, arquivos })) {
    return { pular: true, motivo: 'o commit só muda a versão e o CHANGELOG (PR do release-please)' };
  }
  if (testadaPor) {
    return { pular: true, motivo: `a mesma árvore passou no CI ${testadaPor.html_url}` };
  }
  return { pular: false, motivo: 'árvore ainda não testada' };
}

// ---------- o que fala com o git e o GitHub ----------

async function api(ctx, caminho) {
  const r = await ctx.fetch(`https://api.github.com/repos/${ctx.repo}${caminho}`, {
    headers: { authorization: `Bearer ${ctx.token}`, accept: 'application/vnd.github+json' },
  });
  if (!r.ok) throw new Error(`GET ${caminho}: ${r.status}`);
  return r.json();
}

/** Procura a execução verde que testou a árvore (artefatos com o nome e, para cada um, a execução dele). */
export async function procurarNoGitHub({ arvore, fetch, repo, token }) {
  const ctx = { fetch, repo, token };
  const { artifacts = [] } = await api(ctx, `/actions/artifacts?name=${nomeDoArtefato(arvore)}&per_page=20`);
  const execucoes = new Map();
  for (const a of artifacts) {
    const id = a.workflow_run?.id;
    if (id && !a.expired && !execucoes.has(id)) execucoes.set(id, await api(ctx, `/actions/runs/${id}`));
  }
  return execucaoQueTestou({ arvore, artefatos: artifacts, execucoes });
}

const git = (...args) => execFileSync('git', args, { encoding: 'utf8' }).trim();

function arquivosDoUltimoCommit() {
  try {
    return git('diff', '--name-only', 'HEAD~1', 'HEAD').split('\n').filter(Boolean);
  } catch {
    return []; // sem o pai (fetch-depth 1): não dá para dizer que só mudou a versão
  }
}

export async function executar({ ambiente = process.env, fetch = globalThis.fetch, log = console.log } = {}) {
  const arvore = git('rev-parse', 'HEAD^{tree}');
  const evento = ambiente.GITHUB_EVENT_NAME;
  const titulo = evento === 'push' ? git('log', '-1', '--format=%s') : '';
  const arquivos = evento === 'push' ? arquivosDoUltimoCommit() : [];
  let testadaPor = null;
  if (!soVersao({ titulo, arquivos })) {
    try {
      testadaPor = await procurarNoGitHub({ arvore, fetch, repo: ambiente.GITHUB_REPOSITORY, token: ambiente.GITHUB_TOKEN });
    } catch (e) {
      // na dúvida, roda tudo: um erro da API nunca pula teste
      log(`::warning::Não deu para procurar a árvore no GitHub (${e.message}); o CI roda inteiro.`);
    }
  }
  const { pular, motivo } = decidir({ evento, titulo, arquivos, testadaPor });
  log(`Árvore ${arvore}: ${pular ? 'pula' : 'roda'}, ${motivo}.`);
  if (ambiente.GITHUB_OUTPUT) appendFileSync(ambiente.GITHUB_OUTPUT, `pular=${pular}\narvore=${arvore}\n`);
  if (ambiente.GITHUB_STEP_SUMMARY && pular) {
    appendFileSync(ambiente.GITHUB_STEP_SUMMARY, `Os testes não rodam de novo: ${motivo}.\n`);
  }
  return { pular, arvore, motivo };
}

const principal = process.argv[1] && realpathSync(process.argv[1]) === fileURLToPath(import.meta.url);
if (principal) {
  if (process.argv[2] !== 'procurar') {
    console.error('Uso: node tools/ja-testado.mjs procurar');
    process.exit(2);
  }
  await executar();
}
