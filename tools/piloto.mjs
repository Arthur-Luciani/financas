#!/usr/bin/env node
// A orquestração do Piloto (ADR-0037, issue #299, docs/operacao.md "O Piloto"): decide quando uma etapa entra na
// entrega, marca o [x], dispara a próxima sessão, abre o PR final e acha o que caiu. Sem LLM e sem dependências:
// as decisões são funções puras (testadas em piloto.test.mjs); `executar` só lê o GitHub, chama estas funções e escreve.
//
//   node tools/piloto.mjs        # no workflow piloto.yml: lê o evento de GITHUB_EVENT_PATH / GITHUB_EVENT_NAME

import { readFileSync, realpathSync } from 'node:fs';
import { basename, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';
import { TIPOS_COMMIT, citacoesDoCorpo, lerContratos } from './verificar.mjs';

export const MILESTONE = 'Piloto';
export const RESERVA_HORAS = 6;
export const PARADO_HORAS = 2;
const HORA = 3600_000;

const MARCADOR_ETAPA = /<!--\s*piloto:etapa (\d+)\s*-->/;
const MARCADOR_RESERVA = /<!--\s*piloto:reserva etapa=(\d+)\s*-->/;
const MARCADOR_PARADA = /<!--\s*piloto:parada etapa=(\d+)\s*-->/;
const MARCADOR_PARECER = /<!--\s*conferir-contrato:\s*(aprovado|reprovado)\s+sha=([0-9a-f]{7,40})\s*-->/;
const MARCADOR_DESENHO = /<!--\s*conferir-desenho:\s*(ok|diferencas)\s+sha=([0-9a-f]{7,40})\s*-->/;
const ITEM = /^(\s*[-*]\s+\[)([ xX])(\]\s)/;

// ---------- o checklist da issue ----------

/**
 * Os itens do checklist "## Etapas" ou "### Etapas" do corpo (o formulário de melhoria gera `###`), com a linha e se
 * estão feitos, na ordem. A seção termina como no `secaoDoCorpo`: no próximo título de nível igual ou mais alto.
 */
function itensDasEtapas(corpo) {
  const linhas = corpo.split('\n');
  const itens = [];
  let nivel = 0; // 0 fora da seção; 2 ou 3 dentro dela
  linhas.forEach((linha, i) => {
    const titulo = /^(#{2,3})(?!#)\s/.exec(linha);
    if (titulo && (nivel === 0 || titulo[1].length <= nivel)) {
      nivel = /^#{2,3}\s+Etapas\s*$/.test(linha) ? titulo[1].length : 0;
      return;
    }
    const m = nivel > 0 && ITEM.exec(linha);
    if (m) itens.push({ linha: i, feito: m[2] !== ' ' });
  });
  return { linhas, itens };
}

/** O número (de 1) do primeiro item sem [x] do checklist "Etapas" (`##` ou `###`); null se não há. */
export function etapaDaVez(corpo) {
  const { itens } = itensDasEtapas(corpo ?? '');
  const i = itens.findIndex((item) => !item.feito);
  return i < 0 ? null : i + 1;
}

/** O corpo com o item k em [x]; idempotente, e não toca em mais nada. */
export function marcarEtapa(corpo, k) {
  const { linhas, itens } = itensDasEtapas(corpo);
  const item = itens[k - 1];
  if (!item) return corpo;
  linhas[item.linha] = linhas[item.linha].replace(ITEM, '$1x$3');
  return linhas.join('\n');
}

// ---------- o contrato da issue ----------

const TIPOS_DA_ISSUE = ['bug', 'melhoria', 'manutenção', 'ideia'];

/**
 * O texto da seção `## nome` ou `### nome` do corpo (o formulário do GitHub gera `###`); null se a seção não existe.
 * Termina no próximo título de nível igual ou mais alto: a `##` no próximo `##`, a `###` no próximo `##` ou `###`.
 */
function secaoDoCorpo(corpo, nome) {
  const linhas = corpo.split('\n');
  const titulo = new RegExp(`^(#{2,3})\\s+${nome}\\s*$`);
  const inicio = linhas.findIndex((l) => titulo.test(l));
  if (inicio < 0) return null;
  const nivel = titulo.exec(linhas[inicio])[1].length;
  const maisAlto = new RegExp(`^#{2,${nivel}}(?!#)\\s`);
  const fim = linhas.findIndex((l, i) => i > inicio && maisAlto.test(l));
  return linhas.slice(inicio + 1, fim < 0 ? undefined : fim).join('\n');
}

/**
 * O que o vigia exige de uma issue do milestone antes de disparar (processo.md, item 3): só o que se confere por
 * máquina. `rotulos` são os nomes dos rótulos. Devolve as faltas, uma por problema, para o comentário na issue.
 * Qualquer estado de item conta no checklist: com tudo em [x] a issue é uma entrega esperando o PR final.
 */
export function contratoDaIssue({ corpo, rotulos }) {
  const faltas = [];
  if (!itensDasEtapas(corpo ?? '').itens.length) faltas.push('`## Etapas` (ou `### Etapas`) com ao menos um item do checklist (`- [ ] …`)');
  const pronto = (secaoDoCorpo(corpo ?? '', 'Pronto quando') ?? '').replace(/<!--[\s\S]*?-->|_No response_/g, '').trim();
  if (!pronto) faltas.push('`## Pronto quando` com o critério verificável');
  const emAberto = secaoDoCorpo(corpo ?? '', 'Em aberto')?.replace(/_No response_/g, '').trim();
  if (emAberto && !/^(nada|nenhum[a]?|sem pend[eê]ncias?|[—–-]+$)/i.test(emAberto)) faltas.push('`## Em aberto` sem decisão pendente (vazio ou "Nada")');
  const tipos = (rotulos ?? []).filter((r) => TIPOS_DA_ISSUE.includes(r));
  if (tipos.includes('ideia')) faltas.push('a `ideia` não entra no Piloto: ela termina numa decisão, não numa implementação');
  else if (tipos.length !== 1) faltas.push('exatamente um rótulo de tipo (`bug`, `melhoria` ou `manutenção`)');
  return { valido: faltas.length === 0, faltas };
}

// ---------- o plano ----------

/** O plano de contrato (raiz de docs/plan/) cuja linha `Issue:` cita #n; null sem plano (issue de uma etapa). */
export function planoDaIssue(arquivos, n) {
  for (const { caminho, texto } of arquivos) {
    if (!/^docs\/plan\/[^/]+\.md$/.test(caminho)) continue;
    const contrato = lerContratos(texto);
    if (contrato.ehContrato && contrato.issue === n) return { caminho, texto, nome: basename(caminho, '.md'), contrato };
  }
  return null;
}

export const nomeDaEntrega = (n, nomeDoPlano) => `entrega/${n}-${nomeDoPlano}`;

/** O texto do gatilho de API: a skill `etapa` lê o número dele. */
export const textoDoDisparo = (n) => `Issue #${n}`;

// ---------- o portão ----------

const AUTORES_DE_CONFIANCA = ['OWNER', 'MEMBER', 'COLLABORATOR'];

/** Só comentário de quem tem acesso ao repositório vale como parecer (a sessão comenta como o usuário). */
export const deConfianca = (comentarios) => comentarios.filter((c) => AUTORES_DE_CONFIANCA.includes(c.author_association));

/** O match do último comentário que tem o marcador. */
function ultimoMarcador(comentarios, regex) {
  for (let i = comentarios.length - 1; i >= 0; i--) {
    const m = regex.exec(comentarios[i].body ?? '');
    if (m) return m;
  }
  return null;
}

/** O parecer vale para o SHA que ele cita (completo ou abreviado em ao menos 7 caracteres). */
const mesmoSha = (parecer, head) => !!parecer && !!head && head.startsWith(parecer);

/**
 * Os portões do merge automático de um PR de etapa na entrega (ADR-0037, item 5), na ordem; o motivo é o primeiro
 * que falha. `daSessao` diz se quem resolve é a sessão (CI vermelho, parecer, conflito) e não o usuário ou o tempo:
 * é o que o vigia usa para retomar um PR parado. `etapaDaVez` é o número da etapa da vez na issue.
 */
export function portao({ pr, etapaDaVez: vez, ci, comentarios = [], contrato }) {
  const nao = (motivo, daSessao = false) => ({ merge: false, motivo, daSessao });
  if (!pr.base?.ref?.startsWith('entrega/')) return nao('a base do PR não é uma branch entrega/*: na main o merge é do usuário');
  const k = Number(MARCADOR_ETAPA.exec(pr.body ?? '')?.[1]);
  if (!k) return nao('o corpo do PR não tem o marcador <!-- piloto:etapa k -->');
  if (k !== vez) return nao(`o PR é da etapa ${k}, mas a vez é da etapa ${vez ?? 'nenhuma'}`);
  if (!contrato) return nao(`o plano não tem o contrato da etapa ${k}`);
  if (pr.mergeable_state === 'dirty') return nao('conflito com a entrega', true);

  if (!ci?.run) return nao('o CI ainda não rodou para o SHA atual');
  if (ci.run.status !== 'completed') return nao('o CI ainda está rodando');
  if (ci.run.conclusion !== 'success') return nao(`o CI terminou em ${ci.run.conclusion}`, true);
  const checks = ci.checks ?? [];
  const vermelhos = checks.filter((c) => ['failure', 'cancelled', 'timed_out'].includes(c.conclusion));
  if (vermelhos.length) return nao(`check-run vermelho: ${vermelhos.map((c) => c.name).join(', ')}`, true);
  if (checks.some((c) => c.status !== 'completed')) return nao('ainda há check-run rodando');

  const parecer = ultimoMarcador(comentarios, MARCADOR_PARECER);
  if (!parecer) return nao('sem parecer do conferir-contrato', true);
  if (parecer[1] !== 'aprovado') return nao('parecer do conferir-contrato reprovado', true);
  if (!mesmoSha(parecer[2], pr.head?.sha)) return nao('o parecer do conferir-contrato é de outro SHA (houve push depois)', true);

  if (contrato.desenho) {
    const desenho = ultimoMarcador(comentarios, MARCADOR_DESENHO);
    if (!desenho) return nao('sem parecer do conferir-desenho', true);
    if (desenho[1] !== 'ok') return nao('o conferir-desenho achou diferenças sem destino', true);
    if (!mesmoSha(desenho[2], pr.head?.sha)) return nao('o parecer do conferir-desenho é de outro SHA (houve push depois)', true);
  }

  if (contrato.revisar === 'sim') return nao('Revisar: sim — espera o merge do usuário');
  if (contrato.revisar !== 'não') return nao('o contrato da etapa não tem Revisar: sim|não');
  return { merge: true, motivo: 'todos os portões passaram', daSessao: false };
}

/** Depois do merge de uma etapa: qual marcar e o que vem (a próxima sessão ou o PR final). null se nada pendente. */
export function depoisDoMerge({ corpo }) {
  const k = etapaDaVez(corpo);
  if (!k) return null;
  return { marcar: k, proxima: etapaDaVez(marcarEtapa(corpo, k)) ? 'disparar' : 'pr-final' };
}

// ---------- o vigia ----------

/**
 * O que fazer com o que o vigia viu. `issues`: as abertas no Piloto (`numero`, `corpo`, `comentarios` com `body` e
 * `created_at`); `prs`: os PRs de etapa abertos já avaliados (`numero`, `issue`, `portao`, `ultimaAtividade`);
 * `arquivosDaMain`: o texto dos planos na main. Devolve `mergear` (PRs cujo portão passou, cobre o evento perdido na
 * fila) e `disparar` (`{ issue, motivo }`: issue em que nada anda, ou PR parado por motivo da sessão).
 */
export function vigia({ issues, prs, agora, arquivosDaMain }) {
  const mergear = prs.filter((p) => p.portao.merge).map((p) => p.numero);
  const disparar = [];
  for (const issue of issues) {
    const k = etapaDaVez(issue.corpo);
    if (!k) continue;
    if (itensDasEtapas(issue.corpo).itens.length > 1 && !planoDaIssue(arquivosDaMain, issue.numero)) continue;

    const dela = prs.filter((p) => p.issue === issue.numero);
    if (dela.length) {
      const parado = dela.find((p) => !p.portao.merge && p.portao.daSessao && agora - Date.parse(p.ultimaAtividade) > PARADO_HORAS * HORA);
      if (parado) disparar.push({ issue: issue.numero, motivo: `o PR #${parado.numero} está parado há mais de ${PARADO_HORAS} horas: ${parado.portao.motivo}` });
      continue;
    }
    if (reservaValida(issue.comentarios ?? [], k, agora)) continue;
    disparar.push({ issue: issue.numero, motivo: `nada anda na etapa ${k} (sem PR e sem reserva válida)`, semPr: true });
  }
  return { mergear, disparar };
}

/** A reserva da etapa k vale por 6 horas e deixa de valer com uma `piloto:parada` depois dela. */
function reservaValida(comentarios, k, agora) {
  let reserva = null;
  for (const c of comentarios) {
    const r = MARCADOR_RESERVA.exec(c.body ?? '');
    if (r && Number(r[1]) === k) reserva = c;
  }
  if (!reserva || agora - Date.parse(reserva.created_at) >= RESERVA_HORAS * HORA) return false;
  return !comentarios.some((c) => MARCADOR_PARADA.test(c.body ?? '') && Date.parse(c.created_at) > Date.parse(reserva.created_at));
}

// ---------- o PR final ----------

/** O tipo de Conventional Commits que mais aparece nos títulos dos PRs de etapa (empate: o primeiro); `chore` sem nenhum. */
export function tipoDaMaioria(titulos) {
  const contagem = new Map();
  for (const titulo of titulos) {
    const tipo = /^(\w+)(?:\([^)]*\))?!?:/.exec(titulo)?.[1];
    if (tipo && TIPOS_COMMIT.includes(tipo)) contagem.set(tipo, (contagem.get(tipo) ?? 0) + 1);
  }
  let melhor = 'chore', max = 0;
  for (const [tipo, n] of contagem) if (n > max) { melhor = tipo; max = n; }
  return melhor;
}

/** O texto do `### Handoff` de cada etapa (`## k. …`) do plano, como está. */
export function handoffsDoPlano(texto) {
  const etapas = [];
  let atual = null, dentro = false, emCodigo = false;
  for (const linha of texto.split('\n')) {
    if (/^\s*(```|~~~)/.test(linha)) { emCodigo = !emCodigo; if (dentro) atual.linhas.push(linha); continue; }
    if (!emCodigo) {
      const nova = /^##(?!#)\s+(\d+)\.\s+(.*)$/.exec(linha);
      if (nova || /^##(?!#)\s/.test(linha)) {
        atual = nova && { numero: Number(nova[1]), titulo: nova[2].trim(), linhas: [] };
        if (atual) etapas.push(atual);
        dentro = false;
        continue;
      }
      if (/^###(?!#)\s/.test(linha)) { dentro = !!atual && /^###\s+Handoff\s*$/.test(linha); continue; }
    }
    if (dentro) atual.linhas.push(linha);
  }
  return etapas.map((e) => ({ numero: e.numero, titulo: e.titulo, texto: e.linhas.join('\n').trim() }));
}

/** O corpo do PR `entrega/<N>-… → main`: fecha a issue, lista os PRs de etapa e copia o Handoff de cada uma do plano. */
export function corpoDoPrFinal({ numero, plano, etapas }) {
  const partes = [`Closes #${numero}`, '', '## Etapas', ''];
  for (const e of etapas) partes.push(`- [#${e.numero}](${e.url}) ${e.titulo}`);
  if (!etapas.length) partes.push('_(nenhum PR de etapa encontrado)_');
  partes.push('', '## Handoffs', '');
  for (const h of handoffsDoPlano(plano)) partes.push(`### ${h.numero}. ${h.titulo}`, '', h.texto || '_(sem Handoff)_', '');
  return `${partes.join('\n').trimEnd()}\n`;
}

// ---------- o GitHub ----------

function clienteGitHub({ fetch, token, repo }) {
  async function pedir(metodo, caminho, corpo, { cru = false } = {}) {
    const url = `https://api.github.com/repos/${repo}${caminho}`;
    const r = await fetch(url, {
      method: metodo,
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: cru ? 'application/vnd.github.raw+json' : 'application/vnd.github+json',
        'X-GitHub-Api-Version': '2022-11-28',
        ...(corpo ? { 'Content-Type': 'application/json' } : {}),
      },
      body: corpo ? JSON.stringify(corpo) : undefined,
    });
    if (!r.ok) throw new Error(`${metodo} ${caminho}: ${r.status} ${await r.text()}`);
    if (r.status === 204) return null;
    return cru ? r.text() : r.json();
  }
  /** Todas as páginas de uma lista (até 10 de 100). */
  async function lista(caminho) {
    const todos = [];
    for (let pagina = 1; pagina <= 10; pagina++) {
      const itens = await pedir('GET', `${caminho}${caminho.includes('?') ? '&' : '?'}per_page=100&page=${pagina}`);
      todos.push(...itens);
      if (itens.length < 100) break;
    }
    return todos;
  }
  return { get: (c) => pedir('GET', c), lista, cru: (c) => pedir('GET', c, null, { cru: true }), patch: (c, b) => pedir('PATCH', c, b), put: (c, b) => pedir('PUT', c, b), post: (c, b) => pedir('POST', c, b), del: (c) => pedir('DELETE', c) };
}

/** Os planos de docs/plan/ da main (e de uma ref, se pedida), como [{ caminho, texto }]. */
async function planosDa(gh, ref) {
  const arquivos = await gh.get(`/contents/docs/plan?ref=${encodeURIComponent(ref)}`);
  const planos = arquivos.filter((a) => a.type === 'file' && a.name.endsWith('.md'));
  return Promise.all(planos.map(async (a) => ({ caminho: a.path, texto: await gh.cru(`/contents/${a.path}?ref=${encodeURIComponent(ref)}`) })));
}

async function coletarCi(gh, sha) {
  const [runs, checks] = await Promise.all([
    gh.get(`/actions/runs?head_sha=${sha}&event=pull_request&per_page=100`),
    gh.get(`/commits/${sha}/check-runs?per_page=100`),
  ]);
  return { run: runs.workflow_runs.find((r) => r.name === 'CI') ?? null, checks: checks.check_runs };
}

/** A issue do PR de etapa: a primeira `Refs #N` do corpo (a que fecha só vale no PR final), senão a primeira citação. */
const issueDoPr = (corpo) => {
  const citacoes = citacoesDoCorpo(corpo ?? '');
  return (citacoes.find((c) => !c.fecha) ?? citacoes[0])?.numero ?? null;
};
const etapaDoPr = (corpo) => Number(MARCADOR_ETAPA.exec(corpo ?? '')?.[1]) || null;

/** Avalia um PR de etapa: a issue, o contrato, o CI e os pareceres passam pelo `portao`. O PR é lido de novo: a listagem não traz o `mergeable_state`. */
async function avaliarPr(ctx, numero) {
  const pr = await ctx.gh.get(`/pulls/${numero}`);
  const issue = issueDoPr(pr.body), etapa = etapaDoPr(pr.body);
  const semDados = (motivo) => ({ numero, issue, etapa, pr, portao: { merge: false, motivo, daSessao: false }, ultimaAtividade: pr.updated_at });
  if (!issue || !etapa) return semDados('o PR não cita a issue ou não tem o marcador da etapa');
  const [doGitHub, comentarios, ci, arquivos] = await Promise.all([
    ctx.gh.get(`/issues/${issue}`), ctx.gh.lista(`/issues/${numero}/comments`), coletarCi(ctx.gh, pr.head.sha), ctx.planos(),
  ]);
  const plano = planoDaIssue(arquivos, issue);
  const contrato = plano?.contrato.etapas.find((e) => e.numero === etapa) ?? null;
  const confiaveis = deConfianca(comentarios);
  const ultima = Math.max(Date.parse(pr.updated_at), ...comentarios.map((c) => Date.parse(c.created_at) || 0));
  return {
    numero, issue, etapa, pr,
    portao: portao({ pr, etapaDaVez: etapaDaVez(doGitHub.body), ci, comentarios: confiaveis, contrato }),
    ultimaAtividade: new Date(ultima).toISOString(),
  };
}

// ---------- as ações ----------

async function disparar(ctx, n) {
  const { PILOTO_GATILHO_URL: url, PILOTO_GATILHO_TOKEN: token } = ctx.ambiente;
  if (!url || !token) { ctx.log(`::warning::PILOTO_GATILHO_URL ou PILOTO_GATILHO_TOKEN ausente: disparo da #${n} pulado (etapa 6 da #299).`); return; }
  const r = await ctx.fetch(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'anthropic-beta': 'experimental-cc-routine-2026-04-01',
      'anthropic-version': '2023-06-01',
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ text: textoDoDisparo(n) }),
  });
  if (!r.ok) throw new Error(`disparo da #${n}: ${r.status} ${await r.text()}`);
  const corpo = await r.json();
  ctx.log(`Disparada a sessão da #${n}: ${corpo.claude_code_session_url ?? '(sem URL)'}`);
}

async function abrirPrFinal(ctx, n, issue, entrega) {
  const token = ctx.ambiente.PILOTO_GH_TOKEN;
  if (!token) { ctx.log(`::warning::PILOTO_GH_TOKEN ausente: PR final da #${n} (${entrega} → main) não aberto (etapa 6 da #299).`); return; }
  const final = clienteGitHub({ fetch: ctx.fetch, token, repo: ctx.repo });
  const dono = ctx.repo.split('/')[0];
  const jaAberto = await ctx.gh.get(`/pulls?state=open&head=${encodeURIComponent(`${dono}:${entrega}`)}&base=main`);
  if (jaAberto.length) { ctx.log(`O PR final da #${n} já existe (#${jaAberto[0].number}).`); return; }

  const plano = planoDaIssue(await ctx.planos(), n);
  // O Handoff da última etapa só existe na entrega; se o arquivo sumiu de lá, vale o da main.
  const textoDoPlano = plano
    ? await ctx.gh.cru(`/contents/${plano.caminho}?ref=${encodeURIComponent(entrega)}`).catch(() => plano.texto)
    : '';
  const fechados = await ctx.gh.lista(`/pulls?state=closed&base=${encodeURIComponent(entrega)}`);
  const etapas = fechados.filter((p) => p.merged_at).map((p) => ({ numero: p.number, titulo: p.title, url: p.html_url }));
  const tipo = tipoDaMaioria(etapas.map((e) => e.titulo));
  const aberto = await final.post('/pulls', {
    title: `${tipo}: ${issue.title} (#${n})`,
    head: entrega,
    base: 'main',
    body: corpoDoPrFinal({ numero: n, plano: textoDoPlano, etapas }),
  });
  ctx.log(`PR final aberto: ${aberto.html_url}`);
}

/** O que acontece depois que uma etapa entrou na entrega (por nós ou pelo usuário): `[x]` e a próxima sessão ou o PR final. */
async function aposMerge(ctx, pr) {
  const n = issueDoPr(pr.body), k = etapaDoPr(pr.body);
  if (!n || !k) return;
  const issue = await ctx.gh.get(`/issues/${n}`);
  const depois = issue.state === 'open' ? depoisDoMerge({ corpo: issue.body ?? '' }) : null;
  if (!depois || depois.marcar !== k) { ctx.log(`#${n}: a etapa ${k} do PR #${pr.number} não é a da vez; nada a marcar.`); return; }
  // A última etapa abre o PR final antes do [x]: se ele falhar, o [x] não esconde a entrega órfã do vigia.
  if (depois.proxima === 'pr-final') await abrirPrFinal(ctx, n, issue, pr.base.ref);
  await ctx.gh.patch(`/issues/${n}`, { body: marcarEtapa(issue.body, k) });
  ctx.log(`#${n}: etapa ${k} marcada.`);
  if (depois.proxima === 'disparar') await disparar(ctx, n);
}

/**
 * O `PUT /merge` não apaga a head branch. Só a do próprio repositório (a de fork não é nossa) e nunca a `entrega/*`
 * (é a base do PR final). O merge e o [x] seguem mesmo se apagar falhar, então aqui falha vira aviso.
 */
async function apagarBranchDaEtapa(ctx, pr) {
  const ref = pr.head?.ref;
  if (!ref) return;
  if (ref.startsWith('entrega/') || pr.head.repo?.full_name?.toLowerCase() !== ctx.repo.toLowerCase()) {
    ctx.log(`PR #${pr.number}: branch ${ref} fica (entrega/* ou de fork).`);
    return;
  }
  try {
    await ctx.gh.del(`/git/refs/heads/${ref.split('/').map(encodeURIComponent).join('/')}`);
    ctx.log(`PR #${pr.number}: branch ${ref} apagada.`);
  } catch (erro) {
    ctx.log(`::warning::PR #${pr.number}: não apaguei a branch ${ref}: ${erro.message}`);
  }
}

async function mergearSePassar(ctx, avaliado) {
  if (!avaliado.portao.merge) { ctx.log(`PR #${avaliado.numero}: sem merge (${avaliado.portao.motivo}).`); return; }
  await ctx.gh.put(`/pulls/${avaliado.numero}/merge`, { merge_method: 'squash', sha: avaliado.pr.head.sha });
  ctx.log(`PR #${avaliado.numero}: squash na ${avaliado.pr.base.ref}.`);
  await apagarBranchDaEtapa(ctx, avaliado.pr);
  await aposMerge(ctx, avaliado.pr);
}

async function tentarPr(ctx, numero) {
  const avaliado = await avaliarPr(ctx, numero);
  if (avaliado.pr.state === 'open') await mergearSePassar(ctx, avaliado);
}

/** Um item que falha não derruba os outros da rodada: o erro é guardado e o job falha no fim, com todos eles. */
async function isolar(ctx, rotulo, fn) {
  try { await fn(); } catch (erro) { ctx.erros.push(`${rotulo}: ${erro.message}`); ctx.log(`::error::${rotulo}: ${erro.message}`); }
}

/**
 * Cobre o evento de merge que se perdeu na fila do `concurrency`: etapa da vez já mergeada na entrega (por nós ou
 * pelo usuário) e ainda sem [x]. Devolve as issues tratadas, que o resto do vigia não olha nesta rodada.
 */
async function recuperarMerges(ctx, issues) {
  const fechados = await ctx.gh.lista('/pulls?state=closed&sort=updated&direction=desc');
  const tratadas = new Set();
  for (const issue of issues) {
    const k = etapaDaVez(issue.corpo);
    const pr = fechados.find((p) => p.merged_at && p.base?.ref?.startsWith('entrega/') && issueDoPr(p.body) === issue.numero && etapaDoPr(p.body) === k);
    if (!pr) continue;
    tratadas.add(issue.numero);
    await isolar(ctx, `#${issue.numero}`, () => aposMerge(ctx, pr));
  }
  return tratadas;
}

/**
 * Issue do milestone sem contrato válido: sai do milestone (é o que impede repetir o aviso a cada hora; voltar a ele
 * dispara o vigia de novo), recebe o comentário com o que falta, e o job falha apontando a issue.
 */
async function recusar(ctx, numero, faltas) {
  const corpo = [
    '<!-- piloto:invalida -->',
    `Esta issue entrou no milestone **${MILESTONE}**, mas o contrato dela não está completo: o Piloto não a disparou e a tirou do milestone (ADR-0037, \`docs/operacao.md\`, "O Piloto"). Falta:`,
    '',
    ...faltas.map((f) => `- ${f}`),
    '',
    'Corrija o corpo (formato em `docs/plan/processo.md`, item 3) e devolva a issue ao milestone: isso dispara o vigia de novo.',
  ].join('\n');
  // O aviso primeiro: se a saída do milestone falhar, a próxima rodada tenta de novo; o contrário perderia a explicação.
  await ctx.gh.post(`/issues/${numero}/comments`, { body: corpo });
  await ctx.gh.patch(`/issues/${numero}`, { milestone: null });
  const erro = `a issue saiu do milestone ${MILESTONE} por contrato inválido: falta ${faltas.join('; ')}`;
  ctx.erros.push(`#${numero}: ${erro}`);
  ctx.log(`::error::#${numero}: ${erro}`);
}

async function rodarVigia(ctx, issueManual) {
  if (issueManual) {
    const issue = await ctx.gh.get(`/issues/${issueManual}`);
    if (issue.state !== 'open') { ctx.log(`#${issueManual} não está aberta.`); return; }
    await disparar(ctx, issueManual);
    return;
  }
  const marco = (await ctx.gh.get('/milestones?state=open')).find((m) => m.title === MILESTONE);
  if (!marco) { ctx.log(`Sem milestone ${MILESTONE} aberto.`); return; }
  const abertas = (await ctx.gh.lista(`/issues?milestone=${marco.number}&state=open`)).filter((i) => !i.pull_request);
  const lidas = await Promise.all(abertas.map(async (i) => ({
    numero: i.number, corpo: i.body ?? '', rotulos: (i.labels ?? []).map((l) => l.name ?? l),
    comentarios: await ctx.gh.lista(`/issues/${i.number}/comments`),
  })));
  // Sem checklist não há etapa nem PR de entrega em andamento: o contrato é conferido já. As demais só são conferidas
  // quando estão para ser disparadas (abaixo): editar o corpo de uma issue com PR ou reserva não a tira do caminho.
  const semChecklist = lidas.filter((i) => !itensDasEtapas(i.corpo).itens.length);
  for (const i of semChecklist) await isolar(ctx, `#${i.numero}`, () => recusar(ctx, i.numero, contratoDaIssue(i).faltas));
  const todas = lidas.filter((i) => !semChecklist.includes(i));
  const recuperadas = await recuperarMerges(ctx, todas);
  const issues = todas.filter((i) => !recuperadas.has(i.numero));
  const comMarcador = (await ctx.gh.lista('/pulls?state=open')).filter((p) => etapaDoPr(p.body));
  const prs = await Promise.all(comMarcador.map((p) => avaliarPr(ctx, p.number)));
  const { mergear, disparar: aDisparar } = vigia({ issues, prs, agora: ctx.agora, arquivosDaMain: await ctx.planos() });
  for (const numero of mergear) await isolar(ctx, `PR #${numero}`, () => mergearSePassar(ctx, prs.find((p) => p.numero === numero)));
  for (const { issue, motivo, semPr } of aDisparar) {
    const contrato = semPr ? contratoDaIssue(todas.find((i) => i.numero === issue)) : { valido: true };
    if (!contrato.valido) { await isolar(ctx, `#${issue}`, () => recusar(ctx, issue, contrato.faltas)); continue; }
    ctx.log(`Vigia: #${issue}: ${motivo}.`);
    await isolar(ctx, `#${issue}`, () => disparar(ctx, issue));
  }
}

/** Trata um evento do GitHub Actions. `fetch`, `ambiente`, `agora` e `log` entram por parâmetro para testar sem rede. */
export async function executar({ nome, evento, ambiente, fetch, agora = new Date(), log = console.log }) {
  const repo = ambiente.GITHUB_REPOSITORY;
  const gh = clienteGitHub({ fetch, token: ambiente.GITHUB_TOKEN, repo });
  let planos;
  const ctx = { gh, fetch, repo, ambiente, agora, log, erros: [], planos: () => (planos ??= planosDa(gh, 'main')) };

  await tratar(ctx, nome, evento);
  if (ctx.erros.length) throw new Error(`${ctx.erros.length} falha(s):\n${ctx.erros.join('\n')}`);
}

async function tratar(ctx, nome, evento) {
  const { gh, log } = ctx;
  switch (nome) {
    case 'workflow_run': {
      const run = evento.workflow_run;
      let numeros = (run.pull_requests ?? []).map((p) => p.number);
      if (!numeros.length) numeros = (await gh.get(`/commits/${run.head_sha}/pulls`)).filter((p) => p.state === 'open').map((p) => p.number);
      if (!numeros.length) log(`Nenhum PR aberto para o SHA ${run.head_sha}.`);
      for (const numero of numeros) await isolar(ctx, `PR #${numero}`, () => tentarPr(ctx, numero));
      return;
    }
    case 'issue_comment':
      if (evento.issue?.pull_request && /conferir-(contrato|desenho):/.test(evento.comment?.body ?? '')) await tentarPr(ctx, evento.issue.number);
      return;
    case 'pull_request': {
      const pr = evento.pull_request;
      if (evento.action === 'closed' && pr?.merged && pr.base?.ref?.startsWith('entrega/')) await aposMerge(ctx, pr);
      return;
    }
    case 'issues':
      if (evento.milestone?.title !== MILESTONE) return;
      return rodarVigia(ctx);
    case 'workflow_dispatch':
      return rodarVigia(ctx, Number(evento.inputs?.issue) || null);
    case 'schedule':
    case 'push':
      return rodarVigia(ctx);
    default:
      log(`Evento ${nome} ignorado.`);
  }
}

async function principal() {
  const evento = JSON.parse(readFileSync(process.env.GITHUB_EVENT_PATH, 'utf8'));
  await executar({ nome: process.env.GITHUB_EVENT_NAME, evento, ambiente: process.env, fetch: globalThis.fetch });
}

const caminhoReal = (c) => { try { return realpathSync.native(c).toLowerCase(); } catch { return normalize(c).toLowerCase(); } };
if (process.argv[1] && caminhoReal(process.argv[1]) === caminhoReal(fileURLToPath(import.meta.url))) {
  principal().catch((erro) => { console.error(`::error::${erro.message}`); process.exitCode = 1; });
}
