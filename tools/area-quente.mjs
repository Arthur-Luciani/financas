#!/usr/bin/env node
// A área quente (ADR-0051, item 3; plano docs/plan/piloto-ensina.md, etapa 2): conta as issues que mexeram em cada
// área do código na janela e sugere a quente, onde o piloto-discovery pede o mapa e a prova antes do "Em aberto".
// A sugestão é só um número: quem decide se a área é quente é o usuário.
//
//   node tools/area-quente.mjs [--dias <n>] [--ref <ref>] [--sem-github] [--json]
//
// Lê o `git log` de <ref> (padrão origin/main) nos últimos <n> dias (padrão 30): as issues citadas no corpo de cada
// commit (`Closes`, `Fixes`, `Resolves`, `Refs #N`) e os arquivos que ele mudou. A área é o contexto do back e o
// pacote abaixo da camada (`back/src/main/java/dev/financas/classification/domain/rule/…` → `classification` e
// `classification/rule`; os testes contam igual) e a pasta de primeiro nível de `front/src/app/` (`front/rule`). O
// resto (docs, tools, CI, os recursos do back fora de `dev/financas/` e o `front/src/app/api/`, gerado do contrato) não
// é área. Com o GitHub (`gh api`, uma consulta das issues com o rótulo `bug`), conta os bugs: a área com LIMIAR_DE_BUGS
// bugs ou mais é quente; sem nenhuma, sugere a de mais issues. Com --sem-github (ou se o `gh` falhar), sugere pela
// contagem de issues e diz que não viu os tipos.

import { execFileSync } from 'node:child_process';
import { readFileSync, realpathSync } from 'node:fs';
import { normalize } from 'node:path';
import { fileURLToPath } from 'node:url';

export const DIAS_PADRAO = 30;
export const REF_PADRAO = 'origin/main';
export const LIMIAR_DE_BUGS = 3;
/** A pasta do front gerada do contrato (ADR-0032): muda junto com a view do back e não é área de ninguém. */
const FRONT_GERADO = new Set(['api']);

const SEP_COMMIT = '\x1e';
const SEP_CAMPO = '\x1f';
const falha = (mensagem) => Object.assign(new Error(mensagem), { amigavel: true });

// ---------- funções puras ----------

/** As issues citadas no corpo de um commit, sem repetir: `Closes #1`, `Refs #2, #3`, `fixes: #4`. */
export function issuesDoCorpo(corpo) {
  const issues = new Set();
  for (const m of corpo.matchAll(/\b(?:closes|closed|close|fixes|fixed|fix|resolves|resolved|resolve|refs)\b:?\s*((?:#\d+(?:\s*(?:,|e|and)\s*)?)+)/gi)) {
    for (const n of m[1].matchAll(/#(\d+)/g)) issues.add(Number(n[1]));
  }
  return [...issues];
}

/**
 * As áreas de um arquivo: o contexto do back e, se o arquivo está num pacote abaixo da camada, `contexto/pacote`;
 * no front, `front/<pasta>`. O que não é área devolve [].
 */
export function areasDoArquivo(caminho) {
  const back = caminho.match(/^back\/src\/(?:main|test)\/(?:java|resources)\/dev\/financas\/([^/]+)\/(.+)$/);
  if (back) {
    const [, contexto, resto] = back;
    if (!resto.includes('/')) return [contexto];
    const partes = resto.split('/');
    // contexto/<camada>/<pacote>/Arquivo: o pacote só conta se o arquivo está dentro dele
    return partes.length >= 3 ? [contexto, `${contexto}/${partes[1]}`] : [contexto];
  }
  const front = caminho.match(/^front\/src\/app\/([^/]+)\/.+$/);
  if (front && !FRONT_GERADO.has(front[1])) return [`front/${front[1]}`];
  return [];
}

/** O `git log` no formato de `lerCommits` em commits: `{ sha, issues, arquivos }`. */
export function lerLog(saida) {
  return saida
    .split(SEP_COMMIT)
    .filter((bloco) => bloco.trim())
    .map((bloco) => {
      const [sha, corpo = '', arquivos = ''] = bloco.split(SEP_CAMPO);
      return {
        sha: sha.trim(),
        issues: issuesDoCorpo(corpo),
        arquivos: arquivos.split('\n').map((l) => l.trim()).filter(Boolean),
      };
    });
}

/** As issues distintas por área: `Map<área, Set<issue>>`. Commit sem issue citada não conta. */
export function contarPorArea(commits) {
  const porArea = new Map();
  for (const { issues, arquivos } of commits) {
    if (!issues.length) continue;
    const areas = new Set(arquivos.flatMap(areasDoArquivo));
    for (const area of areas) {
      if (!porArea.has(area)) porArea.set(area, new Set());
      for (const n of issues) porArea.get(area).add(n);
    }
  }
  return porArea;
}

/**
 * A tabela e a sugestão. `tipos` é o `Set` das issues com o rótulo `bug`, ou null sem o GitHub. As linhas vêm da de
 * mais bugs (ou mais issues) para a de menos; empate pelo nome.
 */
export function avaliar(porArea, tipos = null, limiar = LIMIAR_DE_BUGS) {
  const linhas = [...porArea].map(([area, issues]) => {
    const lista = [...issues].sort((a, b) => a - b);
    const bugs = tipos ? lista.filter((n) => tipos.has(n)).length : null;
    return { area, issues: lista.length, bugs, lista };
  });
  linhas.sort((a, b) => (b.bugs ?? 0) - (a.bugs ?? 0) || b.issues - a.issues || a.area.localeCompare(b.area));
  const quentes = tipos ? linhas.filter((l) => l.bugs >= limiar).map((l) => l.area) : [];
  let sugestao = null;
  let motivo;
  if (!linhas.length) {
    motivo = 'nenhum commit da janela cita uma issue num arquivo de área';
  } else if (quentes.length) {
    sugestao = quentes[0];
    motivo = `${linhas[0].bugs} bugs na janela, e o limiar é ${limiar}`;
  } else {
    const maior = [...linhas].sort((a, b) => b.issues - a.issues || a.area.localeCompare(b.area))[0];
    sugestao = maior.area;
    motivo = tipos
      ? `nenhuma área chegou a ${limiar} bugs; é a de mais issues, com ${maior.issues}`
      : `sem o GitHub, não vi os tipos das issues; é a de mais issues, com ${maior.issues}`;
  }
  return { linhas, quentes, sugestao, motivo, viuTipos: Boolean(tipos), limiar };
}

/** A saída em Markdown: a tabela e a linha da sugestão. */
export function markdown({ linhas, quentes, sugestao, motivo, viuTipos }, { dias, ref }) {
  const saida = [`Área quente: ${ref}, últimos ${dias} dias.`, ''];
  if (linhas.length) {
    saida.push('| Área | Issues | Bugs | As issues |', '|---|---|---|---|');
    for (const l of linhas) {
      saida.push(`| \`${l.area}\` | ${l.issues} | ${viuTipos ? l.bugs : '?'} | ${l.lista.map((n) => `#${n}`).join(', ')} |`);
    }
    saida.push('');
  }
  if (!sugestao) saida.push(`Sugestão: nenhuma (${motivo}).`);
  else if (quentes.length) saida.push(`Sugestão: \`${sugestao}\` é quente (${motivo}).${quentes.length > 1 ? ` Também: ${quentes.slice(1).map((a) => `\`${a}\``).join(', ')}.` : ''}`);
  else saida.push(`Sugestão: \`${sugestao}\` (${motivo}).`);
  saida.push('A decisão de a área ser quente é do usuário.');
  return saida.join('\n');
}

// ---------- o que fala com o Git e o GitHub ----------

const executar = (comando, args, opcoes = {}) =>
  execFileSync(comando, args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], maxBuffer: 64 * 1024 * 1024, ...opcoes });

/** O começo da janela: `dias` antes de `agora`, em segundos (o `%ct` do Git). */
export const inicioDaJanela = (dias, agora = Date.now()) => Math.floor(agora / 1000) - dias * 86_400;

/**
 * Os commits de `ref` desde `inicio` (segundos) e se o clone raso cortou a janela: há um commit da borda do clone
 * (o `.git/shallow`) mais novo que o começo dela, então pode faltar commit antes dele.
 */
export function lerCommits({ ref = REF_PADRAO, inicio, exec = executar, cwd } = {}) {
  let saida;
  try {
    saida = exec('git', ['-c', 'core.quotePath=false', 'log', `--since=@${inicio}`, '--no-merges',
      `--format=${SEP_COMMIT}%H${SEP_CAMPO}%b${SEP_CAMPO}`, '--name-only', '--end-of-options', ref, '--'], { cwd });
  } catch (erro) {
    throw falha(`não consegui ler o git log de ${ref}: ${(erro.stderr || erro.message || '').toString().trim()}`);
  }
  return { commits: lerLog(saida), cortada: janelaCortada(inicio, { exec, cwd }) };
}

function janelaCortada(inicio, { exec, cwd }) {
  try {
    if (exec('git', ['rev-parse', '--is-shallow-repository'], { cwd }).trim() !== 'true') return false;
    const arquivo = exec('git', ['rev-parse', '--path-format=absolute', '--git-path', 'shallow'], { cwd }).trim();
    const bordas = readFileSync(arquivo, 'utf8').split('\n').map((l) => l.trim()).filter(Boolean);
    if (!bordas.length) return false;
    const datas = exec('git', ['show', '-s', '--format=%ct', ...bordas], { cwd }).split('\n').filter(Boolean).map(Number);
    return datas.some((d) => d > inicio);
  } catch {
    return false; // sem como saber, não avisa
  }
}

/**
 * As issues com o rótulo `bug` (uma consulta paginada do `gh api`, que traz também as fechadas); null se o `gh`
 * falhar (a saída diz que não viu os tipos).
 */
export function lerBugs({ exec = executar, cwd } = {}) {
  try {
    const saida = exec('gh', ['api', 'repos/{owner}/{repo}/issues?state=all&labels=bug&per_page=100', '--paginate', '--jq', '.[].number'], { cwd });
    return new Set(saida.split('\n').map((l) => l.trim()).filter(Boolean).map(Number));
  } catch {
    return null;
  }
}

export function argumentos(argv) {
  const opcoes = { dias: DIAS_PADRAO, ref: REF_PADRAO, github: true, json: false };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--dias') {
      opcoes.dias = Number(argv[++i]);
      if (!Number.isInteger(opcoes.dias) || opcoes.dias < 1) throw falha('--dias pede um número inteiro de dias, 1 ou mais');
    } else if (a === '--ref') {
      opcoes.ref = argv[++i];
      if (!opcoes.ref) throw falha('--ref pede um commit ou branch');
    } else if (a === '--sem-github') opcoes.github = false;
    else if (a === '--json') opcoes.json = true;
    else throw falha(`argumento desconhecido: ${a} (uso: node tools/area-quente.mjs [--dias <n>] [--ref <ref>] [--sem-github] [--json])`);
  }
  return opcoes;
}

export function principal(argv, { exec = executar, cwd, agora = Date.now(), escrever = (t) => process.stdout.write(`${t}\n`), avisar = (t) => process.stderr.write(`${t}\n`) } = {}) {
  const opcoes = argumentos(argv);
  const { commits, cortada } = lerCommits({ ref: opcoes.ref, inicio: inicioDaJanela(opcoes.dias, agora), exec, cwd });
  if (cortada) avisar(`Aviso: o clone raso não chega ao começo da janela; a contagem sai menor (git fetch --shallow-since="${opcoes.dias + 15} days ago" origin traz o resto).`);
  const porArea = contarPorArea(commits);
  const tipos = opcoes.github ? lerBugs({ exec, cwd }) : null;
  if (opcoes.github && !tipos) avisar('Aviso: o gh api falhou; a sugestão vai pela contagem de issues, sem os tipos.');
  const resultado = avaliar(porArea, tipos);
  escrever(opcoes.json
    ? JSON.stringify({ ref: opcoes.ref, dias: opcoes.dias, cortada, ...resultado }, null, 2)
    : markdown(resultado, opcoes));
  return 0;
}

const caminhoReal = (c) => { try { return realpathSync.native(c).toLowerCase(); } catch { return normalize(c).toLowerCase(); } };
if (process.argv[1] && caminhoReal(process.argv[1]) === caminhoReal(fileURLToPath(import.meta.url))) {
  try {
    process.exitCode = principal(process.argv.slice(2));
  } catch (erro) {
    console.error(erro.amigavel ? `Erro: ${erro.message}` : erro);
    process.exitCode = 1;
  }
}
