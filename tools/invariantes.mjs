#!/usr/bin/env node
// As invariantes para o agente (ADR-0051, item 4; plano docs/plan/piloto-ensina.md, etapa 5): a lista dos testes de
// propriedade do back, tirada dos próprios testes, que a skill `etapa` lê antes de implementar e o `conferir-contrato`
// compara entre a base e o commit da etapa. Gerada na hora, nunca commitada: o build é o que garante que ela é verdade.
//
//   node tools/invariantes.mjs [<área>] [--ref <commit>] [--json]
//   node tools/invariantes.mjs [<área>] --comparar <base> <sha> [--json]
//
// Invariante é o método `@Property` do jqwik em `back/src/test/java/dev/financas/` (os outros testes não entram). De
// cada uma: a classe, o arquivo, a linha do método, o nome em palavras (`balancesOfAllAccountsSumToZero` → "balances
// of all accounts sum to zero") e o Javadoc do método, ou o da classe quando o método não tem. A área é a do
// `area-quente.mjs` (o contexto, `ledger`, ou o pacote abaixo da camada, `ledger/transaction`) e filtra a lista.
// Sem --ref, lê a árvore de trabalho; com --ref, os arquivos daquele commit (`git grep` e `git show`, sem mexer na
// árvore). O --comparar lê os dois lados como o `git diff <base>...<sha>`: a base é o merge-base dos dois, e a saída
// diz as invariantes que sumiram (ou mudaram de nome: o nome velho some), as novas e as de Javadoc mudado.
// Um `@Property` que não anota um método é erro: a extração pediria outra regra (o "Parar se" da etapa 5).

import { execFileSync } from 'node:child_process';
import { readdirSync, readFileSync, realpathSync } from 'node:fs';
import { basename, dirname, join, normalize, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { areasDoArquivo } from './area-quente.mjs';

export const PASTA_DOS_TESTES = 'back/src/test/java/dev/financas/';
const RAIZ_PADRAO = dirname(dirname(fileURLToPath(import.meta.url)));
const falha = (mensagem) => Object.assign(new Error(mensagem), { amigavel: true });

// ---------- funções puras ----------

/** O nome do método em palavras minúsculas: `undoingAChangeSet` → "undoing a change set". */
export function palavras(nome) {
  return nome
    .replace(/_+/g, ' ')
    .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
    .replace(/([A-Z]+)([A-Z][a-z])/g, '$1 $2')
    .replace(/\s+/g, ' ')
    .trim()
    .toLowerCase();
}

/** O texto de um bloco `/** … *\/` numa linha só, sem os asteriscos, as tags de bloco (`@see`, `@param`) e o HTML. */
export function limparJavadoc(bloco) {
  const linhas = bloco
    .replace(/^\s*\/\*\*/, '')
    .replace(/\*\/\s*$/, '')
    .split(/\r?\n/)
    .map((l) => l.replace(/^\s*\*(?!\/) ?/, '').trim());
  const ate = linhas.findIndex((l) => /^@\w/.test(l));
  return (ate === -1 ? linhas : linhas.slice(0, ate))
    .join(' ')
    .replace(/\{@(?:code|literal)\s+([^}]*)\}/g, '`$1`')
    .replace(/\{@link(?:plain)?\s+([^\s}]+)(?:\s+([^}]*))?\}/g, (_, alvo, rotulo) => rotulo || alvo.replace(/^#/, ''))
    .replace(/<\/?(?:p|br|em|i|b|strong|code|ul|ol|li)\s*\/?>/gi, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

/** O Javadoc logo antes da linha `indice` (pulando linhas em branco e de anotação), ou null. */
function javadocAntes(linhas, indice) {
  let i = indice - 1;
  while (i >= 0 && (!linhas[i].trim() || /^\s*@/.test(linhas[i]))) i--;
  if (i < 0 || !linhas[i].trim().endsWith('*/')) return null;
  let inicio = i;
  while (inicio >= 0 && !linhas[inicio].includes('/*')) inicio--;
  if (inicio < 0 || !linhas[inicio].includes('/**')) return null;
  const texto = limparJavadoc(linhas.slice(inicio, i + 1).join('\n').slice(linhas[inicio].indexOf('/**')));
  return texto || null;
}

/** Pula as anotações do começo de `texto` (com os argumentos entre parênteses, mesmo em várias linhas). */
function semAnotacoes(texto) {
  let resto = texto;
  for (;;) {
    const m = resto.match(/^\s*@[\w.]+\s*/);
    if (!m) return resto;
    resto = resto.slice(m[0].length);
    if (resto.startsWith('(')) {
      let nivel = 0;
      let i = 0;
      for (; i < resto.length; i++) {
        if (resto[i] === '(') nivel++;
        else if (resto[i] === ')' && --nivel === 0) break;
      }
      resto = resto.slice(i + 1);
    }
  }
}

const ANOTACAO_PROPERTY = /^\s*@(?:net\.jqwik\.api\.)?Property(?![\w.])/;
const METODO = /^\s*(?:(?:public|protected|private|static|final|synchronized)\s+)*(?:<[^>]*>\s*)?[\w.$]+(?:\s*<[^;{}()]*>)?(?:\s*\[\s*\])*\s+(\w+)\s*\(/;

/**
 * As invariantes de um arquivo Java: `{ arquivo, classe, metodo, linha, nome, javadoc, javadocDe }`, com `javadocDe`
 * `metodo`, `classe` ou null (nenhum dos dois). Um `@Property` que não anota um método é erro.
 */
export function extrair(arquivo, fonte) {
  const linhas = fonte.split(/\r?\n/);
  const classe = basename(arquivo, '.java');
  const declaracao = linhas.findIndex((l) => new RegExp(`^\\s*(?:(?:public|final|abstract)\\s+)*(?:class|record|interface)\\s+${classe}\\b`).test(l));
  const javadocDaClasse = declaracao === -1 ? null : javadocAntes(linhas, declaracao);
  const invariantes = [];
  linhas.forEach((linha, i) => {
    if (!ANOTACAO_PROPERTY.test(linha)) return;
    const depois = linhas.slice(i, i + 30).join('\n');
    const m = semAnotacoes(depois).match(METODO);
    if (!m || /\b(?:class|record|interface|enum)\b/.test(semAnotacoes(depois).slice(0, m.index + m[0].length))) {
      throw falha(`${arquivo}:${i + 1}: o @Property não anota um método; a lista das invariantes só sabe ler @Property num método`);
    }
    const metodo = m[1];
    const offset = depois.length - semAnotacoes(depois).length + m.index + m[0].lastIndexOf(metodo);
    const linhaDoMetodo = i + depois.slice(0, offset).split('\n').length;
    const doMetodo = javadocAntes(linhas, i);
    invariantes.push({
      arquivo,
      classe,
      metodo,
      linha: linhaDoMetodo,
      nome: palavras(metodo),
      javadoc: doMetodo ?? javadocDaClasse,
      javadocDe: doMetodo ? 'metodo' : javadocDaClasse ? 'classe' : null,
    });
  });
  return invariantes;
}

/** A área mais específica do arquivo (`ledger/transaction`, ou `ledger`), ou `?` fora de um contexto. */
export const areaDe = (arquivo) => areasDoArquivo(arquivo).at(-1) ?? '?';

/** As invariantes da área (contexto ou pacote), ou todas sem área. */
export const filtrar = (invariantes, area) => (area ? invariantes.filter((inv) => areasDoArquivo(inv.arquivo).includes(area)) : invariantes);

/** As áreas que têm invariante, em ordem: os contextos e os pacotes. */
export const areasComInvariante = (invariantes) => [...new Set(invariantes.flatMap((inv) => areasDoArquivo(inv.arquivo)))].sort();

const ordem = (a, b) => areaDe(a.arquivo).localeCompare(areaDe(b.arquivo)) || a.arquivo.localeCompare(b.arquivo) || a.linha - b.linha;
const chave = (inv) => `${inv.classe}.${inv.metodo}`;

/** Lado a lado: as que sumiram (ou mudaram de nome), as novas e as de Javadoc mudado, pela classe e o método. */
export function comparar(antes, depois) {
  const porChave = (lista) => new Map(lista.map((inv) => [chave(inv), inv]));
  const a = porChave(antes);
  const d = porChave(depois);
  return {
    sumiram: [...a.values()].filter((inv) => !d.has(chave(inv))).sort(ordem),
    novas: [...d.values()].filter((inv) => !a.has(chave(inv))).sort(ordem),
    javadocMudou: [...d.values()]
      .filter((inv) => a.has(chave(inv)) && a.get(chave(inv)).javadoc !== inv.javadoc)
      .sort(ordem)
      .map((inv) => ({ antes: a.get(chave(inv)), depois: inv })),
  };
}

const item = (inv) => {
  const doc = inv.javadoc ? ` — ${inv.javadocDe === 'classe' ? '(Javadoc da classe) ' : ''}${inv.javadoc}` : ' — (sem Javadoc)';
  return [`- **${inv.nome}**${doc}`, `  \`${chave(inv)}\`, \`${inv.arquivo}:${inv.linha}\``];
};

/** A lista em Markdown, uma seção por área. */
export function markdown(invariantes, { origem, area = null, todas = invariantes } = {}) {
  const saida = [`Invariantes (os \`@Property\` do jqwik) de ${origem}${area ? `, área \`${area}\`` : ''}: ${invariantes.length}.`];
  if (!invariantes.length) {
    const areas = areasComInvariante(todas);
    saida.push('', area
      ? `Nenhuma invariante na área \`${area}\`. As áreas com invariante: ${areas.map((x) => `\`${x}\``).join(', ') || 'nenhuma'}.`
      : 'Nenhum teste de propriedade.');
    return saida.join('\n');
  }
  let atual = null;
  for (const inv of [...invariantes].sort(ordem)) {
    if (areaDe(inv.arquivo) !== atual) {
      atual = areaDe(inv.arquivo);
      saida.push('', `## ${atual}`, '');
    }
    saida.push(...item(inv));
  }
  return saida.join('\n');
}

/** O --comparar em Markdown. */
export function markdownDaComparacao({ sumiram, novas, javadocMudou }, { base, sha, mergeBase, total, area = null }) {
  const saida = [`Invariantes de \`${base}\` (o merge-base \`${mergeBase.slice(0, 7)}\`) contra \`${sha}\`${area ? `, área \`${area}\`` : ''}.`];
  if (!sumiram.length && !novas.length && !javadocMudou.length) {
    saida.push('', `Sem diferença: as ${total} invariantes continuam, com o mesmo nome e o mesmo Javadoc.`);
    return saida.join('\n');
  }
  if (sumiram.length) saida.push('', `### Sumiram ou mudaram de nome (${sumiram.length})`, '', ...sumiram.flatMap(item));
  if (novas.length) saida.push('', `### Novas (${novas.length})`, '', ...novas.flatMap(item));
  if (javadocMudou.length) {
    saida.push('', `### Javadoc mudou (${javadocMudou.length})`, '');
    for (const { antes, depois } of javadocMudou) {
      saida.push(`- **${depois.nome}**: \`${chave(depois)}\`, \`${depois.arquivo}:${depois.linha}\``,
        `  - antes: ${antes.javadoc ?? '(sem Javadoc)'}`, `  - depois: ${depois.javadoc ?? '(sem Javadoc)'}`);
    }
  }
  return saida.join('\n');
}

// ---------- o que lê os arquivos e o Git ----------

const executar = (comando, args, opcoes = {}) =>
  execFileSync(comando, args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], maxBuffer: 64 * 1024 * 1024, ...opcoes });

const git = (exec, cwd, args) => {
  try {
    return exec('git', args, { cwd });
  } catch (erro) {
    if (erro.status === 1 && args[0] === 'grep') return ''; // o git grep sem achado sai com 1
    throw falha(`git ${args.join(' ')}: ${(erro.stderr || erro.message || '').toString().trim()}`);
  }
};

/** As invariantes da árvore de trabalho em `raiz`. */
export function lerArvore(raiz = RAIZ_PADRAO) {
  const pasta = join(raiz, PASTA_DOS_TESTES);
  let nomes;
  try {
    nomes = readdirSync(pasta, { recursive: true });
  } catch {
    return [];
  }
  return nomes
    .filter((n) => String(n).endsWith('.java'))
    .flatMap((n) => {
      const fonte = readFileSync(join(pasta, String(n)), 'utf8');
      if (!fonte.includes('Property')) return [];
      return extrair(relative(raiz, join(pasta, String(n))).split(sep).join('/'), fonte);
    });
}

/** As invariantes do commit `ref`, sem mexer na árvore: o `git grep` acha os arquivos, e o `git show` os lê. */
export function lerCommit(ref, { exec = executar, cwd = RAIZ_PADRAO } = {}) {
  const commit = git(exec, cwd, ['rev-parse', '--verify', '--end-of-options', `${ref}^{commit}`]).trim();
  const achados = git(exec, cwd, ['-c', 'core.quotePath=false', 'grep', '-l', '-F', '-e', 'Property', commit, '--', PASTA_DOS_TESTES]);
  return achados
    .split('\n')
    .map((l) => l.trim())
    .filter((l) => l.endsWith('.java'))
    .map((l) => l.slice(commit.length + 1))
    .flatMap((arquivo) => extrair(arquivo, git(exec, cwd, ['show', `${commit}:${arquivo}`])));
}

export function argumentos(argv) {
  const opcoes = { area: null, ref: null, comparar: null, json: false };
  const uso = 'uso: node tools/invariantes.mjs [<área>] [--ref <commit> | --comparar <base> <sha>] [--json]';
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--ref') {
      opcoes.ref = argv[++i];
      if (!opcoes.ref || opcoes.ref.startsWith('--')) throw falha('--ref pede um commit ou branch');
    } else if (a === '--comparar') {
      const [base, sha] = [argv[++i], argv[++i]];
      if (!base || !sha || base.startsWith('--') || sha.startsWith('--')) throw falha('--comparar pede a base e o commit');
      opcoes.comparar = { base, sha };
    } else if (a === '--json') opcoes.json = true;
    else if (a.startsWith('--') || opcoes.area) throw falha(`argumento desconhecido: ${a} (${uso})`);
    else opcoes.area = a.replace(/\/+$/, '');
  }
  if (opcoes.ref && opcoes.comparar) throw falha(`--ref e --comparar não andam juntos (${uso})`);
  return opcoes;
}

export function principal(argv, { exec = executar, cwd = RAIZ_PADRAO, escrever = (t) => process.stdout.write(`${t}\n`) } = {}) {
  const opcoes = argumentos(argv);
  if (opcoes.comparar) {
    const { base, sha } = opcoes.comparar;
    const mergeBase = git(exec, cwd, ['merge-base', '--end-of-options', base, sha]).trim();
    const antes = filtrar(lerCommit(mergeBase, { exec, cwd }), opcoes.area);
    const depois = filtrar(lerCommit(sha, { exec, cwd }), opcoes.area);
    const resultado = comparar(antes, depois);
    escrever(opcoes.json
      ? JSON.stringify({ base, sha, mergeBase, area: opcoes.area, total: antes.length, ...resultado }, null, 2)
      : markdownDaComparacao(resultado, { base, sha, mergeBase, total: antes.length, area: opcoes.area }));
    return 0;
  }
  const todas = opcoes.ref ? lerCommit(opcoes.ref, { exec, cwd }) : lerArvore(cwd);
  const lista = filtrar(todas, opcoes.area).sort(ordem);
  escrever(opcoes.json
    ? JSON.stringify({ ref: opcoes.ref, area: opcoes.area, invariantes: lista.map((inv) => ({ ...inv, area: areaDe(inv.arquivo) })) }, null, 2)
    : markdown(lista, { origem: opcoes.ref ? `\`${opcoes.ref}\`` : 'a árvore de trabalho', area: opcoes.area, todas }));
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
