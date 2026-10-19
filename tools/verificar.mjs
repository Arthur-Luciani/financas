#!/usr/bin/env node
// Verificador determinístico das docs e do processo (ADR-0026, issue #46).
// Confere estrutura e ligações, nunca o conteúdo. Sem dependências: só o Node (>= 20).
//
//   node tools/verificar.mjs                 # repositório (offline)
//   node tools/verificar.mjs --corrigir      # ajusta status e issue nas tabelas a partir dos cabeçalhos
//   node tools/verificar.mjs --base origin/main   # + migrações Flyway publicadas não editadas
//   node tools/verificar.mjs --pr            # + o PR do evento do GitHub Actions (CI)
//   node tools/verificar.mjs --hook          # hook PreToolUse do Claude Code (lê o JSON do stdin)
//   --avisar                                 # relata, mas sai com 0 (só para rodar à mão)

import { execFileSync } from 'node:child_process';
import { existsSync, readdirSync, readFileSync, realpathSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, normalize, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

export const STATUS_FASE = ['nao-iniciada', 'em-andamento', 'concluida', 'bloqueada'];
export const STATUS_ADR = ['proposto', 'aceito', 'substituido-em-parte', 'substituido'];
export const EMOJI_STATUS = { '⬜': 'nao-iniciada', '🟡': 'em-andamento', '✅': 'concluida', '⛔': 'bloqueada' };
const STATUS_EMOJI = Object.fromEntries(Object.entries(EMOJI_STATUS).map(([e, s]) => [s, e]));
export const SECOES_FASE = ['Objetivo', 'Escopo', 'Fora do escopo', 'Checklist', 'Critério de pronto', 'Handoff'];
export const RAIZ_DOCS = ['README.md', 'dominio.md', 'operacao.md', 'adr', 'plan', 'estudos', 'prototipos'];
// Os mesmos tipos do job pr-title do ci.yml (que confere o título no CI; aqui, só no hook).
export const TIPOS_COMMIT = ['feat', 'fix', 'docs', 'refactor', 'test', 'chore', 'perf', 'build', 'ci'];
const PREFIXOS_BRANCH = ['feat/', 'fix/', 'docs/', 'refactor/', 'test/', 'chore/', 'perf/', 'build/', 'ci/', 'claude/'];
const PASTAS_IGNORADAS = new Set(['.git', 'node_modules', 'target', 'build', 'dist', '.angular', 'amostras']);
const MIGRACOES = 'back/src/main/resources/db/cofre';
const ARQUIVO_FASE = /^([A-Z]\d+)-.+\.md$/;
const ARQUIVO_ADR = /^(\d{4})-.+\.md$/;

// ---------- utilidades ----------

const achado = (regra, arquivo, linha, mensagem) => ({ regra, arquivo, linha, mensagem });
const lerTexto = (caminho) => readFileSync(caminho, 'utf8').replace(/\r\n/g, '\n');
const posix = (caminho) => caminho.split(sep).join('/');

/** Cabeçalho YAML simples: `chave: valor`, inteiros e listas `[a, b]`. */
export function lerCabecalho(texto) {
  if (!texto.startsWith('---\n')) return null;
  const fim = texto.indexOf('\n---\n', 4);
  if (fim < 0) return null;
  const dados = {};
  for (const linha of texto.slice(4, fim).split('\n')) {
    const m = linha.match(/^([a-z][\w-]*):\s*(.*?)\s*(#.*)?$/);
    if (!m) continue;
    let valor = m[2];
    if (/^\[.*\]$/.test(valor)) {
      valor = valor.slice(1, -1).split(',').map((v) => v.trim()).filter(Boolean)
        .map((v) => (/^\d+$/.test(v) ? Number(v) : v));
    } else if (/^\d+$/.test(valor)) {
      valor = Number(valor);
    }
    dados[m[1]] = valor;
  }
  return { dados, linhas: texto.slice(0, fim + 5).split('\n').length - 1 };
}

/** Seções `## ` com o número da linha (1-based) e o corpo até a próxima `## `. */
export function secoes(texto) {
  const linhas = texto.split('\n');
  const lista = [];
  let foraDeCodigo = true;
  linhas.forEach((l, i) => {
    if (l.startsWith('```')) foraDeCodigo = !foraDeCodigo;
    if (foraDeCodigo && l.startsWith('## ')) lista.push({ titulo: l.slice(3).trim(), linha: i + 1 });
  });
  return lista.map((s, i) => ({
    ...s,
    corpo: linhas.slice(s.linha, i + 1 < lista.length ? lista[i + 1].linha - 1 : linhas.length),
  }));
}

/** Âncora no jeito do GitHub: minúsculas, sem pontuação, espaço vira hífen. */
export function ancora(titulo) {
  return titulo.trim().toLowerCase()
    .replace(/`/g, '')
    .replace(/[^\p{L}\p{N}\s_-]/gu, '')
    .replace(/\s/g, '-');
}

function ancorasDe(texto) {
  const vistas = new Map();
  const lista = new Set();
  let foraDeCodigo = true;
  for (const l of texto.split('\n')) {
    if (l.startsWith('```')) foraDeCodigo = !foraDeCodigo;
    const m = foraDeCodigo && l.match(/^#{1,6}\s+(.+?)\s*#*\s*$/);
    if (!m) continue;
    const base = ancora(m[1].replace(/\[([^\]]*)\]\([^)]*\)/g, '$1'));
    const n = vistas.get(base) ?? 0;
    lista.add(n === 0 ? base : `${base}-${n}`);
    vistas.set(base, n + 1);
  }
  return lista;
}

function arquivosMd(raiz, pasta = raiz) {
  const lista = [];
  for (const nome of readdirSync(pasta)) {
    if (PASTAS_IGNORADAS.has(nome)) continue;
    const caminho = join(pasta, nome);
    if (statSync(caminho).isDirectory()) lista.push(...arquivosMd(raiz, caminho));
    else if (nome.endsWith('.md')) lista.push(posix(relative(raiz, caminho)));
  }
  return lista.sort();
}

const celulasDe = (l) => l.trim().slice(1, -1).split('|').map((c) => c.trim());

/** Tabelas markdown: o cabeçalho (nomes das colunas) e as linhas, com as células já separadas. */
function tabelas(texto) {
  const lista = [];
  let atual = null;
  texto.split('\n').forEach((l, i) => {
    if (!/^\|.*\|\s*$/.test(l)) { atual = null; return; }
    if (!atual) { atual = { colunas: celulasDe(l), linhas: [] }; lista.push(atual); return; }
    if (/^\|[\s|:-]+\|\s*$/.test(l)) return;
    atual.linhas.push({ linha: i + 1, celulas: celulasDe(l), texto: l });
  });
  return lista;
}

/** As linhas de todas as tabelas que têm estas colunas. */
const linhasDeTabelasCom = (texto, ...colunas) => tabelas(texto)
  .filter((tb) => colunas.every((c) => tb.colunas.includes(c)))
  .flatMap((tb) => tb.linhas.map((l) => ({ ...l, coluna: (nome) => tb.colunas.indexOf(nome) })));

const numeroDeIssue = (celula) => celula.match(/#(\d+)/)?.[1];
const EMOJI_NO_INICIO = new RegExp(`^(${Object.keys(EMOJI_STATUS).join('|')})\uFE0F?`, 'u');
const emojiDoStatus = (celula) => celula.match(EMOJI_NO_INICIO)?.[1];
/** Troca só o emoji do começo da célula; o texto livre depois dele fica. */
const trocarEmoji = (celula, status) => STATUS_EMOJI[status] + celula.replace(EMOJI_NO_INICIO, '');
const remontar = (celulas) => `| ${celulas.join(' | ')} |`;

function decodificar(texto) {
  try { return decodeURIComponent(texto); } catch { return texto; }
}

// ---------- regras do repositório ----------

export function verificarRaizDocs(raiz) {
  const pasta = join(raiz, 'docs');
  if (!existsSync(pasta)) return [];
  return readdirSync(pasta).filter((n) => !RAIZ_DOCS.includes(n))
    .map((n) => achado('docs/raiz', `docs/${n}`, 1,
      `"${n}" solto na raiz de docs/; o lugar é uma das pastas (${RAIZ_DOCS.filter((r) => !r.includes('.')).join(', ')}) ou docs/README.md diz por quê`));
}

/** Marcadores de conflito de merge (`<<<<<<<` e `>>>>>>>` no começo da linha) esquecidos num .md, fora de blocos de código. */
export function verificarConflitos(raiz) {
  const achados = [];
  for (const arquivo of arquivosMd(raiz)) {
    let emCodigo = false;
    readFileSync(join(raiz, arquivo), 'utf8').split(/\r?\n/).forEach((linha, i) => {
      if (/^\s*(```|~~~)/.test(linha)) emCodigo = !emCodigo;
      else if (!emCodigo && /^(<{7}|>{7})( |$)/.test(linha)) {
        achados.push(achado('conflito', arquivo, i + 1, 'marcador de conflito de merge esquecido; resolva o conflito'));
      }
    });
  }
  return achados;
}

export function verificarLinks(raiz) {
  const achados = [];
  const cacheAncoras = new Map();
  for (const arquivo of arquivosMd(raiz)) {
    const linhas = lerTexto(join(raiz, arquivo)).split('\n');
    let foraDeCodigo = true;
    linhas.forEach((original, i) => {
      if (original.startsWith('```')) { foraDeCodigo = !foraDeCodigo; return; }
      if (!foraDeCodigo) return;
      const l = original.replace(/`[^`]*`/g, '');
      for (const m of l.matchAll(/\]\(([^)\s]+)(?:\s+"[^"]*")?\)/g)) {
        const alvo = m[1];
        if (/^[a-z][\w+.-]*:/i.test(alvo)) continue; // http:, https:, mailto:
        const [caminho, frag] = alvo.split('#');
        const destino = caminho ? normalize(join(raiz, dirname(arquivo), decodificar(caminho))) : join(raiz, arquivo);
        if (!destino.startsWith(normalize(raiz))) continue;
        if (!existsSync(destino)) {
          achados.push(achado('links', arquivo, i + 1, `link para "${alvo}", que não existe`));
          continue;
        }
        if (frag && destino.endsWith('.md')) {
          if (!cacheAncoras.has(destino)) cacheAncoras.set(destino, ancorasDe(lerTexto(destino)));
          if (!cacheAncoras.get(destino).has(decodificar(frag))) {
            achados.push(achado('links', arquivo, i + 1, `link para "${alvo}": a âncora "#${frag}" não existe`));
          }
        }
      }
    });
  }
  return achados;
}

export function verificarAdrs(raiz) {
  const pasta = join(raiz, 'docs/adr');
  if (!existsSync(pasta)) return [];
  const achados = [];
  const adrs = readdirSync(pasta).filter((n) => ARQUIVO_ADR.test(n)).sort()
    .map((nome) => ({ nome, numero: Number(nome.slice(0, 4)), arquivo: `docs/adr/${nome}`, texto: lerTexto(join(pasta, nome)) }));
  const numeros = new Set(adrs.map((a) => a.numero));
  const vistos = new Set();
  for (const a of adrs) {
    if (vistos.has(a.numero)) achados.push(achado('adr/numeracao', a.arquivo, 1, `outro ADR já usa o número ${a.nome.slice(0, 4)}`));
    vistos.add(a.numero);
  }
  const maior = Math.max(0, ...numeros);
  for (let n = 1; n <= maior; n++) {
    if (!numeros.has(n)) achados.push(achado('adr/numeracao', 'docs/adr', 1, `falta o ADR ${String(n).padStart(4, '0')} (numeração sem buracos)`));
  }
  adrs.forEach((a) => {
    const cab = lerCabecalho(a.texto);
    if (!cab) { achados.push(achado('adr/cabecalho', a.arquivo, 1, 'sem cabeçalho YAML (status)')); return; }
    a.status = cab.dados.status;
    if (!STATUS_ADR.includes(a.status)) {
      achados.push(achado('adr/cabecalho', a.arquivo, 2, `status "${a.status ?? ''}" fora da lista (${STATUS_ADR.join(', ')})`));
    }
    const por = cab.dados['substituido-por'];
    if (String(a.status).startsWith('substituido') && !(Array.isArray(por) && por.length)) {
      achados.push(achado('adr/substituido', a.arquivo, 2, `status "${a.status}" pede "substituido-por: [N]"`));
    }
    if (por !== undefined && !String(a.status).startsWith('substituido')) {
      achados.push(achado('adr/substituido', a.arquivo, 2, `"substituido-por" só vale com status substituido ou substituido-em-parte`));
    }
    for (const n of Array.isArray(por) ? por : []) {
      if (!numeros.has(n) || n === a.numero) achados.push(achado('adr/substituido', a.arquivo, 2, `substituido-por aponta para o ADR ${n}, que não existe`));
    }
  });
  const indice = join(pasta, 'README.md');
  if (!existsSync(indice)) return [...achados, achado('adr/indice', 'docs/adr/README.md', 1, 'sem o índice dos ADRs')];
  const linhas = linhasDeTabelasCom(lerTexto(indice), 'ADR', 'Status');
  for (const a of adrs) {
    const linha = linhas.find((l) => l.texto.includes(`](${a.nome})`));
    if (!linha) { achados.push(achado('adr/indice', 'docs/adr/README.md', 1, `o ADR ${a.nome.slice(0, 4)} não está no índice`)); continue; }
    const rotulo = { aceito: 'Aceito', proposto: 'Proposto', 'substituido-em-parte': 'Substituído em parte', substituido: 'Substituído' }[a.status];
    const celula = linha.celulas[linha.coluna('Status')] ?? '';
    if (rotulo && !(celula === rotulo || celula.startsWith(`${rotulo} por`))) {
      achados.push(achado('adr/indice', 'docs/adr/README.md', linha.linha, `o índice diz "${celula}" para o ADR ${a.nome.slice(0, 4)}, mas o cabeçalho diz "${a.status}"`));
    }
  }
  return achados;
}

/** Lê os planos (docs/plan/<pasta>/README.md) e as fases (docs/plan/<pasta>/X1-*.md). */
export function lerPlanos(raiz) {
  const pasta = join(raiz, 'docs/plan');
  if (!existsSync(pasta)) return [];
  return readdirSync(pasta).filter((n) => statSync(join(pasta, n)).isDirectory()).sort().map((nome) => {
    const dir = join(pasta, nome);
    const readme = join(dir, 'README.md');
    const plano = { nome, arquivo: `docs/plan/${nome}/README.md`, existe: existsSync(readme), fases: [] };
    if (plano.existe) { plano.texto = lerTexto(readme); plano.cabecalho = lerCabecalho(plano.texto); }
    for (const f of readdirSync(dir).filter((n) => ARQUIVO_FASE.test(n)).sort()) {
      const texto = lerTexto(join(dir, f));
      plano.fases.push({ nome: f, id: f.match(ARQUIVO_FASE)[1], arquivo: `docs/plan/${nome}/${f}`, texto, cabecalho: lerCabecalho(texto) });
    }
    return plano;
  });
}

/** Plano ou fase aberta precisa de issue; quando há `issue:`, é um número. */
function verificarIssueDoCabecalho(regra, arquivo, dados, oQue) {
  if (dados.issue !== undefined && typeof dados.issue !== 'number') {
    return [achado(regra, arquivo, 2, `"issue:" precisa ser o número, sem "#" (em YAML, "# …" é comentário)`)];
  }
  if (dados.status !== 'concluida' && dados.issue === undefined) return [achado(regra, arquivo, 2, `${oQue} aberta sem "issue:"`)];
  return [];
}

export function verificarPlanos(raiz, planos = lerPlanos(raiz)) {
  const achados = [];
  const ids = new Set(planos.flatMap((p) => p.fases.map((f) => f.id)));
  for (const p of planos) {
    if (!p.existe) { achados.push(achado('plano/cabecalho', p.arquivo, 1, 'o plano não tem README.md')); continue; }
    const d = p.cabecalho?.dados;
    if (!d) achados.push(achado('plano/cabecalho', p.arquivo, 1, 'sem cabeçalho YAML (issue, status)'));
    else {
      if (!STATUS_FASE.includes(d.status)) achados.push(achado('plano/cabecalho', p.arquivo, 2, `status "${d.status ?? ''}" fora da lista (${STATUS_FASE.join(', ')})`));
      achados.push(...verificarIssueDoCabecalho('plano/cabecalho', p.arquivo, d, 'plano (o épico)'));
    }
    for (const f of p.fases) achados.push(...verificarFase(f, ids));
    achados.push(...verificarTabelaDoPlano(p).achados);
  }
  achados.push(...verificarIndiceDosPlanos(raiz, planos).achados);
  return achados;
}

export function verificarFase(f, ids = new Set([f.id])) {
  const achados = [];
  const d = f.cabecalho?.dados;
  if (!d) achados.push(achado('fase/cabecalho', f.arquivo, 1, 'sem cabeçalho YAML (fase, issue, status)'));
  else {
    if (d.fase !== f.id) achados.push(achado('fase/cabecalho', f.arquivo, 2, `"fase: ${d.fase ?? ''}" não bate com o nome do arquivo (${f.id})`));
    if (!STATUS_FASE.includes(d.status)) achados.push(achado('fase/cabecalho', f.arquivo, 2, `status "${d.status ?? ''}" fora da lista (${STATUS_FASE.join(', ')})`));
    achados.push(...verificarIssueDoCabecalho('fase/cabecalho', f.arquivo, d, 'fase (a sub-issue)'));
    for (const dep of Array.isArray(d.depende) ? d.depende : []) {
      if (!ids.has(String(dep))) achados.push(achado('fase/cabecalho', f.arquivo, 2, `depende de "${dep}", que não é fase de nenhum plano`));
    }
  }
  const lista = secoes(f.texto);
  const titulos = lista.map((s) => s.titulo);
  let ultima = -1;
  for (const s of SECOES_FASE) {
    const pos = titulos.indexOf(s);
    if (pos < 0) achados.push(achado('fase/secoes', f.arquivo, 1, `falta a seção "## ${s}"`));
    else if (pos < ultima) achados.push(achado('fase/secoes', f.arquivo, lista[pos].linha, `"## ${s}" fora de ordem (${SECOES_FASE.join(' → ')})`));
    else ultima = pos;
  }
  const checklist = lista.find((s) => s.titulo === 'Checklist');
  const handoff = lista.find((s) => s.titulo === 'Handoff');
  if (d?.status === 'concluida') {
    checklist?.corpo.forEach((l, i) => {
      if (/^\s*- \[ \]/.test(l)) achados.push(achado('fase/concluida', f.arquivo, checklist.linha + 1 + i, 'fase concluída com item do checklist em aberto'));
    });
    const preenchido = handoff?.corpo.some((l) => /^\s*- \S/.test(l));
    if (handoff && !preenchido) achados.push(achado('fase/concluida', f.arquivo, handoff.linha, 'fase concluída com o Handoff vazio'));
  }
  if (handoff) achados.push(...verificarPendencias(f.arquivo, handoff));
  return achados;
}

/** Cada item de "Pendências descobertas" termina com o destino: → #N, → resolvida (…) ou → descartada (…). */
export function verificarPendencias(arquivo, handoff) {
  const achados = [];
  const corpo = handoff.corpo;
  const inicio = corpo.findIndex((l) => l.startsWith('**Pendências descobertas**'));
  if (inicio < 0) return achados;
  const itens = [];
  for (let i = inicio + 1; i < corpo.length; i++) {
    const l = corpo[i];
    if (l.startsWith('**')) break;
    if (/^-(\s|$)/.test(l)) itens.push({ linha: handoff.linha + 1 + i, texto: l.slice(1) });
    else if (/^\s+\S/.test(l) && itens.length) itens.at(-1).texto += ` ${l.trim()}`;
    else if (l.trim() !== '') break; // parágrafo depois da lista
  }
  for (const item of itens) {
    const t = item.texto.trim();
    if (t === '' || /^Nenhuma\.?$/.test(t)) continue;
    if (!/→\s*(\[?#\d+|resolvida|descartada)/.test(t)) {
      achados.push(achado('fase/pendencias', arquivo, item.linha, 'pendência sem destino: termine com "→ #N", "→ resolvida (onde)" ou "→ descartada (por quê)"'));
    }
  }
  return achados;
}

/** Tabela de status do README do plano (colunas Arquivo e Status): status e issue batem com o cabeçalho de cada fase. */
export function verificarTabelaDoPlano(p, corrigir = false) {
  const achados = [];
  if (!p.existe) return { achados, texto: p.texto };
  const linhasTexto = p.texto.split('\n');
  for (const linha of linhasDeTabelasCom(p.texto, 'Arquivo', 'Status')) {
    const fase = p.fases.find((f) => linha.celulas[linha.coluna('Arquivo')]?.includes(`](${f.nome})`));
    const d = fase?.cabecalho?.dados;
    if (!d) continue;
    const celulas = [...linha.celulas];
    const posStatus = linha.coluna('Status');
    const statusCelula = celulas[posStatus];
    if (STATUS_EMOJI[d.status] && EMOJI_STATUS[emojiDoStatus(statusCelula)] !== d.status) {
      if (corrigir) celulas[posStatus] = trocarEmoji(statusCelula, d.status);
      else achados.push(achado('plano/tabela', p.arquivo, linha.linha, `${fase.id}: a tabela diz "${statusCelula}", o cabeçalho da fase diz "${d.status}"`));
    }
    const posIssue = linha.coluna('Issue');
    if (posIssue >= 0 && typeof d.issue === 'number' && Number(numeroDeIssue(celulas[posIssue])) !== d.issue) {
      if (corrigir) celulas[posIssue] = linkDeIssue(d.issue);
      else achados.push(achado('plano/tabela', p.arquivo, linha.linha, `${fase.id}: a tabela aponta para "${celulas[posIssue]}", o cabeçalho da fase diz issue ${d.issue}`));
    }
    if (corrigir) linhasTexto[linha.linha - 1] = remontar(celulas);
  }
  return { achados, texto: linhasTexto.join('\n') };
}

/** docs/plan/README.md: todo plano listado, com o status do cabeçalho dele. */
export function verificarIndiceDosPlanos(raiz, planos, corrigir = false) {
  const arquivo = 'docs/plan/README.md';
  const caminho = join(raiz, arquivo);
  if (!existsSync(caminho)) return { achados: planos.length ? [achado('plano/indice', arquivo, 1, 'sem o índice dos planos')] : [], texto: null };
  const achados = [];
  const texto = lerTexto(caminho);
  const linhasTexto = texto.split('\n');
  const linhas = linhasDeTabelasCom(texto, 'Pasta', 'Status');
  for (const p of planos.filter((x) => x.existe)) {
    const linha = linhas.find((l) => [`](${p.nome}/README.md)`, `](${p.nome}/)`].some((s) => l.celulas[l.coluna('Pasta')]?.includes(s)));
    if (!linha) { achados.push(achado('plano/indice', arquivo, 1, `o plano "${p.nome}" não está no índice`)); continue; }
    const status = p.cabecalho?.dados.status;
    const posStatus = linha.coluna('Status');
    const celula = linha.celulas[posStatus];
    if (STATUS_EMOJI[status] && EMOJI_STATUS[emojiDoStatus(celula)] !== status) {
      if (corrigir) {
        const celulas = [...linha.celulas];
        celulas[posStatus] = trocarEmoji(celula, status);
        linhasTexto[linha.linha - 1] = remontar(celulas);
      } else achados.push(achado('plano/indice', arquivo, linha.linha, `${p.nome}: o índice diz "${celula}", o cabeçalho do plano diz "${status}"`));
    }
  }
  return { achados, texto: linhasTexto.join('\n') };
}

/** Migração Flyway publicada não é editada: só arquivos novos em db/cofre em relação à base. */
export function verificarMigracoes(raiz, base) {
  let saida;
  try {
    saida = execFileSync('git', ['diff', '--name-status', `${base}...HEAD`, '--', MIGRACOES], { cwd: raiz, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] });
  } catch {
    return [{ ...achado('migracoes', MIGRACOES, 1, `não deu para comparar com "${base}" (git fetch da base?)`), aviso: true }];
  }
  return saida.split('\n').filter(Boolean).map((l) => l.split('\t'))
    .filter(([tipo]) => !tipo.startsWith('A'))
    .map(([tipo, ...arquivos]) => achado('migracoes', arquivos.at(-1), 1,
      `migração publicada ${tipo.startsWith('D') ? 'apagada' : tipo.startsWith('R') ? 'renomeada' : 'editada'}: mudança de schema é migração nova (CLAUDE.md)`));
}

// ---------- PR ----------

/** O PR diz de onde veio, o título segue Conventional Commits e a branch tem o prefixo do tipo. */
export function verificarPr({ titulo = '', corpo = '', branch = '' }, { conferirTitulo = true, conferirCorpo = true } = {}) {
  if (branch.startsWith('release-please--')) return [];
  const achados = [];
  const tipos = TIPOS_COMMIT.join('|');
  if (conferirTitulo && !new RegExp(`^(${tipos})(\\([^()]+\\))?!?: \\S`, 'u').test(titulo)) {
    achados.push(achado('pr/titulo', 'PR', 0, `título "${titulo}" fora de Conventional Commits (${TIPOS_COMMIT.join(', ')})`));
  }
  if (conferirCorpo && !issuesDoCorpo(corpo).length) {
    achados.push(achado('pr/issue', 'PR', 0, 'o corpo do PR não diz de que issue veio: "Closes #N" (ou "Refs #N" se só avança parte dela)'));
  }
  if (branch && !PREFIXOS_BRANCH.some((p) => branch.startsWith(p))) {
    achados.push(achado('pr/branch', 'PR', 0, `branch "${branch}" sem o prefixo do tipo (${PREFIXOS_BRANCH.join(', ')})`));
  }
  return achados;
}

/**
 * O PR de um `gh pr create` na linha do Bash: título, corpo e branch, quando dá para saber pela
 * própria linha. null se a linha não abre PR; cada campo, null se não dá para saber (sem `--head`, a
 * branch é a atual; `--fill`, título por variável, `--body-file -`). O corpo num heredoc dentro de
 * `"$(cat <<'EOF' … EOF)"` é lido; o de `--body-file arquivo`, pelo `lerArquivo`.
 */
export function lerGhPrCreate(comando, { lerArquivo = () => null } = {}) {
  const inicio = comando.search(/(?:^|[\s;&|(])gh\s+pr\s+create\b/);
  if (inicio < 0) return null;
  const palavras = palavrasDoShell(comando.slice(inicio).replace(/^[\s;&|(]/, ''));
  let titulo, corpo, branch;
  for (let k = 3; k < palavras.length; k++) {
    const palavra = palavras[k];
    if (palavra === null) continue;
    const igual = palavra.startsWith('--') ? palavra.indexOf('=') : -1;
    const opcao = igual > 0 ? palavra.slice(0, igual) : palavra;
    const valor = () => (igual > 0 ? palavra.slice(igual + 1) : palavras[++k] ?? null);
    if (opcao === '--title' || opcao === '-t') titulo = valor();
    else if (opcao === '--body' || opcao === '-b') corpo = valor();
    else if (opcao === '--body-file' || opcao === '-F') {
      const arquivo = valor();
      corpo = arquivo === null || arquivo === '-' ? null : lerArquivo(arquivo);
    } else if (opcao === '--head' || opcao === '-H') branch = valor();
  }
  return { titulo: titulo ?? null, corpo: corpo ?? null, branch: branch ?? null };
}

/**
 * As palavras de um comando do shell até o fim dele (quebra de linha, `;`, `|`, `&` ou o começo de
 * um heredoc), com as aspas resolvidas; null na palavra que depende de variável ou de outro comando.
 * A exceção é `$(cat <<'EOF' … EOF)`, que vira o texto do heredoc.
 */
function palavrasDoShell(texto) {
  const palavras = [];
  let atual = '', tem = false, desconhecida = false, i = 0;
  const fechar = () => {
    if (tem) palavras.push(desconhecida ? null : atual);
    atual = ''; tem = false; desconhecida = false;
  };
  const substituir = () => {
    const s = substituicao(texto, i);
    if (s.texto === null) desconhecida = true; else atual += s.texto;
    i = s.fim;
  };
  while (i < texto.length) {
    const c = texto[i];
    if ('\n;|&'.includes(c) || texto.startsWith('<<', i)) break;
    if (c === ' ' || c === '\t') { fechar(); i++; continue; }
    tem = true;
    if (c === '\\') {
      if (texto[i + 1] !== '\n') atual += texto[i + 1] ?? '';
      i += 2;
    } else if (c === "'") {
      const fim = texto.indexOf("'", i + 1);
      if (fim < 0) { desconhecida = true; break; }
      atual += texto.slice(i + 1, fim);
      i = fim + 1;
    } else if (c === '"') {
      i++;
      while (i < texto.length && texto[i] !== '"') {
        if (texto[i] === '\\' && '"\\$`\n'.includes(texto[i + 1])) {
          if (texto[i + 1] !== '\n') atual += texto[i + 1];
          i += 2;
        } else if (texto.startsWith('$(', i)) {
          substituir();
        } else {
          if (texto[i] === '`' || (texto[i] === '$' && /[\w{]/.test(texto[i + 1] ?? ''))) desconhecida = true;
          atual += texto[i++];
        }
      }
      i++;
    } else if (texto.startsWith('$(', i)) {
      substituir();
    } else {
      if (c === '`' || (c === '$' && /[\w{]/.test(texto[i + 1] ?? ''))) desconhecida = true;
      atual += c;
      i++;
    }
  }
  fechar();
  return palavras;
}

/** O `$(…)` que começa em `i`: o texto, se for `cat <<EOF` (o heredoc), e onde termina. */
function substituicao(texto, i) {
  const m = /^\$\(\s*cat\s+<<-?\s*(['"]?)(\w+)\1[ \t]*\n/.exec(texto.slice(i));
  if (m) {
    const comeco = i + m[0].length;
    const resto = texto.slice(comeco);
    const fim = resto.search(new RegExp(`^${m[2]}[ \\t]*$`, 'm'));
    if (fim < 0) return { texto: null, fim: texto.length };
    const depois = texto.indexOf(')', comeco + fim + m[2].length);
    return { texto: resto.slice(0, fim), fim: depois < 0 ? texto.length : depois + 1 };
  }
  let nivel = 0;
  for (let k = i + 1; k < texto.length; k++) {
    if (texto[k] === '(') nivel++;
    else if (texto[k] === ')' && --nivel === 0) return { texto: null, fim: k + 1 };
  }
  return { texto: null, fim: texto.length };
}

/** A branch em que a pasta está; null fora de um repositório ou com o HEAD solto (o CI). */
function branchAtual(pasta) {
  try {
    const nome = execFileSync('git', ['rev-parse', '--abbrev-ref', 'HEAD'], { cwd: pasta, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
    return nome && nome !== 'HEAD' ? nome : null;
  } catch {
    return null;
  }
}

export function issuesDoCorpo(corpo) {
  const semComentarios = corpo.replace(/<!--[\s\S]*?-->/g, '');
  return [...semComentarios.matchAll(/\b(?:close[sd]?|fix(?:e[sd])?|resolve[sd]?|refs?)\s*:?\s+(?:[\w.-]+\/[\w.-]+)?#(\d+)/gi)].map((m) => Number(m[1]));
}

async function verificarIssuesNoGitHub(numeros) {
  const token = process.env.GITHUB_TOKEN;
  const repo = process.env.GITHUB_REPOSITORY;
  if (!token || !repo) return [];
  const achados = [];
  for (const n of numeros) {
    try {
      const r = await fetch(`https://api.github.com/repos/${repo}/issues/${n}`, {
        headers: { Authorization: `Bearer ${token}`, Accept: 'application/vnd.github+json', 'User-Agent': 'verificar-cofre' },
      });
      if (r.status === 404) achados.push(achado('pr/issue', 'PR', 0, `a issue #${n} citada no corpo não existe`));
      else if (r.ok && (await r.json()).pull_request) achados.push(achado('pr/issue', 'PR', 0, `#${n} é um PR, não uma issue`));
      else if (!r.ok) achados.push({ ...achado('pr/issue', 'PR', 0, `não deu para conferir a issue #${n} (HTTP ${r.status})`), aviso: true });
    } catch (e) {
      achados.push({ ...achado('pr/issue', 'PR', 0, `não deu para conferir a issue #${n} (${e.message})`), aviso: true });
    }
  }
  return achados;
}

// ---------- execução ----------

let raizCache;
function raizDoRepo() {
  raizCache ??= normalize(join(dirname(fileURLToPath(import.meta.url)), '..'));
  return raizCache;
}

function linkDeIssue(n) {
  const repo = process.env.GITHUB_REPOSITORY ?? 'Arthur-Luciani/financas';
  return `[#${n}](https://github.com/${repo}/issues/${n})`;
}

export function verificarRepositorio(raiz) {
  return [
    ...verificarRaizDocs(raiz),
    ...verificarConflitos(raiz),
    ...verificarAdrs(raiz),
    ...verificarPlanos(raiz),
    ...verificarLinks(raiz),
  ];
}

export function corrigirTabelas(raiz) {
  const planos = lerPlanos(raiz);
  const mudados = [];
  for (const p of planos) {
    const { texto } = verificarTabelaDoPlano(p, true);
    if (p.existe && texto !== p.texto) { writeFileSync(join(raiz, p.arquivo), texto); mudados.push(p.arquivo); }
  }
  const indice = verificarIndiceDosPlanos(raiz, planos, true);
  const caminho = join(raiz, 'docs/plan/README.md');
  if (indice.texto !== null && indice.texto !== lerTexto(caminho)) { writeFileSync(caminho, indice.texto); mudados.push('docs/plan/README.md'); }
  return mudados;
}

function formatar(achados, avisar) {
  const nivel = avisar ? 'aviso' : 'erro';
  return achados.map((a) => `${a.aviso ? 'aviso' : nivel}  ${a.arquivo}${a.linha ? `:${a.linha}` : ''}  [${a.regra}] ${a.mensagem}`).join('\n');
}

function anotacoesGitHub(achados, avisar) {
  for (const a of achados) {
    const tipo = avisar || a.aviso ? 'warning' : 'error';
    const local = a.arquivo === 'PR' ? '' : ` file=${a.arquivo},line=${a.linha || 1},`;
    console.log(`::${tipo}${local || ' '}title=${a.regra}::${a.mensagem}`);
  }
}

async function lerStdin() {
  if (process.stdin.isTTY) return '';
  let dados = '';
  for await (const parte of process.stdin) dados += parte;
  return dados;
}

/** Hook PreToolUse do Claude Code: avisa (additionalContext) ou nega (permissionDecision). */
async function executarHook(raiz, avisar) {
  let entrada = {};
  try { entrada = JSON.parse(await lerStdin() || '{}'); } catch { /* sem entrada: só o repositório */ }
  const ferramenta = entrada.tool_name ?? '';
  const input = entrada.tool_input ?? {};
  const pasta = entrada.cwd ?? raiz;
  const comando = ferramenta === 'Bash' ? input.command ?? '' : '';
  const lerArquivo = (arquivo) => { try { return readFileSync(resolve(pasta, arquivo), 'utf8'); } catch { return null; } };
  const ghPr = ferramenta === 'Bash' ? lerGhPrCreate(comando, { lerArquivo }) : null;
  if (ferramenta === 'Bash' && !ghPr && !/\bgit\s+push\b/.test(comando)) return 0;
  const achados = verificarRepositorio(raiz);
  if (/create_pull_request/.test(ferramenta)) {
    achados.push(...verificarPr({ titulo: input.title, corpo: input.body, branch: input.head }));
  }
  if (ghPr) {
    // o que não dá para ler na linha (corpo de --body-file -, título por variável) fica para o CI
    achados.push(...verificarPr(
      { titulo: ghPr.titulo ?? '', corpo: ghPr.corpo ?? '', branch: ghPr.branch ?? branchAtual(pasta) ?? '' },
      { conferirTitulo: ghPr.titulo !== null, conferirCorpo: ghPr.corpo !== null },
    ));
  }
  if (!achados.length) return 0;
  const texto = `Verificador (tools/verificar.mjs, ADR-0026) achou ${achados.length} problema(s):\n${formatar(achados, avisar)}`;
  const saida = avisar
    ? { systemMessage: `Verificador: ${achados.length} aviso(s) antes de ${ferramenta === 'Bash' && !ghPr ? 'git push' : 'abrir o PR'}`,
        hookSpecificOutput: { hookEventName: 'PreToolUse', additionalContext: `${texto}\nCorrija no mesmo PR (ou diga ao usuário por que não).` } }
    : { hookSpecificOutput: { hookEventName: 'PreToolUse', permissionDecision: 'deny', permissionDecisionReason: `${texto}\nCorrija e tente de novo.` } };
  console.log(JSON.stringify(saida));
  return 0;
}

async function principal(argv) {
  const opcoes = new Set(argv.filter((a) => a.startsWith('--')));
  const valor = (nome) => { const i = argv.indexOf(nome); return i >= 0 ? argv[i + 1] : undefined; };
  const avisar = opcoes.has('--avisar');
  const raiz = raizDoRepo();

  if (opcoes.has('--hook')) return executarHook(raiz, avisar);

  if (opcoes.has('--corrigir')) {
    const mudados = corrigirTabelas(raiz);
    console.log(mudados.length ? `Tabelas ajustadas: ${mudados.join(', ')}` : 'Tabelas já batiam com os cabeçalhos.');
  }

  const achados = verificarRepositorio(raiz);
  const base = valor('--base');
  if (base) achados.push(...verificarMigracoes(raiz, base));

  if (opcoes.has('--pr')) {
    const evento = process.env.GITHUB_EVENT_PATH && JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));
    const pr = evento?.pull_request;
    if (pr) {
      const doPr = verificarPr({ titulo: pr.title, corpo: pr.body ?? '', branch: pr.head?.ref ?? '' }, { conferirTitulo: false });
      achados.push(...doPr);
      if (!pr.head?.ref?.startsWith('release-please--')) achados.push(...(await verificarIssuesNoGitHub(issuesDoCorpo(pr.body ?? ''))));
    }
  }

  if (process.env.GITHUB_ACTIONS) anotacoesGitHub(achados, avisar);
  if (!achados.length) { console.log('Verificador: nada a apontar.'); return 0; }
  console.log(formatar(achados, avisar));
  const erros = achados.filter((a) => !a.aviso).length;
  console.log(`\n${achados.length} achado(s)${avisar ? ' (só avisos: --avisar)' : ''}.`);
  return erros && !avisar ? 1 : 0;
}

const caminhoReal = (c) => { try { return realpathSync.native(c).toLowerCase(); } catch { return normalize(c).toLowerCase(); } };
if (process.argv[1] && caminhoReal(process.argv[1]) === caminhoReal(fileURLToPath(import.meta.url))) {
  principal(process.argv.slice(2)).then((codigo) => { process.exitCode = codigo; });
}
