#!/usr/bin/env node
// A orquestração do Piloto (ADR-0037 e ADR-0049, docs/operacao.md "O Piloto"): o estado de cada issue fica em
// `estado/<N>.json` na branch `piloto`, e a `transicao` (pura, testada em piloto.test.mjs) decide o estado novo e os
// efeitos de cada evento. Sem LLM e sem dependências: `executar` traduz o evento do GitHub num evento da máquina, lê o
// estado, chama a `transicao`, faz os efeitos e grava. Só o workflow piloto.yml escreve no estado.
//
//   node tools/piloto.mjs        # no workflow piloto.yml: lê o evento de GITHUB_EVENT_PATH / GITHUB_EVENT_NAME

import { readFileSync, realpathSync } from 'node:fs';
import { basename, normalize } from 'node:path';
import { fileURLToPath } from 'node:url';
import { TIPOS_COMMIT, TIPOS_DE_ISSUE, citacoesDoCorpo, lerContratos } from './verificar.mjs';

/** Sem `comecei` depois do disparo, a sessão é pedida de novo. */
export const DISPARO_HORAS = 1;
/** Em `executando`, sem sinal da sessão, ela é pedida de novo. */
export const SEM_SINAL_HORAS = 6;
/** PR de etapa parado por motivo da sessão (CI vermelho, parecer, conflito): a sessão é pedida de novo. */
export const PARADO_HORAS = 2;
/** Na tentativa de número `MAX_TENTATIVAS` a issue para com a pergunta do próprio Piloto. */
export const MAX_TENTATIVAS = 3;
/** O `historico` do arquivo do estado guarda só as últimas transições. */
export const MAX_HISTORICO = 200;
export const BRANCH_DO_ESTADO = 'piloto';
const HORA = 3600_000;

const MARCADOR_ETAPA = /<!--\s*piloto:etapa (\d+)\s*-->/;
const MARCADOR_PARECER = /<!--\s*conferir-contrato:\s*(aprovado|reprovado)\s+sha=([0-9a-f]{7,40})\s*-->/;
const MARCADOR_PAINEL = '<!-- piloto:painel -->';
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
    if (m) itens.push({ linha: i, feito: m[2] !== ' ', titulo: linha.slice(m[0].length).trim() });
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
 * O que o `iniciar` exige de uma issue antes de entrar no Piloto (processo.md, item 3): só o que se confere por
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
  const tipos = (rotulos ?? []).filter((r) => TIPOS_DE_ISSUE.includes(r));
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

// ---------- a máquina de estados ----------

export const ESTADOS = ['discovery', 'aguardando_plano', 'disparada', 'executando', 'parada', 'em_revisao', 'debrief', 'entrega_aberta', 'pausada', 'concluida'];
/** Os eventos que vêm de um comando do usuário: o inválido ganha a reação 😕; os outros, só o aviso no log. */
const COMANDOS = ['iniciar', 'seguir', 'pausar', 'status', 'prova'];

/** A pergunta que o próprio Piloto faz quando a sessão da etapa k cai `MAX_TENTATIVAS` vezes. */
export function perguntaDoPiloto(k) {
  return {
    texto: `A sessão da etapa ${k} caiu ou parou de responder ${MAX_TENTATIVAS} vezes. O que faço?`,
    porque: 'O vigia pediu a sessão de novo a cada prazo vencido (sem sinal dela, ou com o PR da etapa parado), e nada andou.',
    opcoes: [
      { letra: 'A', texto: 'tentar de novo (`/seguir A`)', recomendada: true },
      { letra: 'B', texto: 'pausar e olhar à mão (`/piloto pausar`)', recomendada: false },
    ],
    feito: null,
    branch: null,
  };
}

/**
 * O estado de uma issue que acaba de entrar no Piloto (ou que volta de `discovery`, de `pausada` ou de `concluida`,
 * guardando o painel, o histórico e os artefatos).
 */
function estadoNovo(anterior, contexto) {
  return {
    versao: 1,
    issue: contexto.issue,
    estado: null,
    etapa: contexto.etapaDaVez,
    desde: null,
    tentativas: 0,
    entrega: contexto.entrega ?? null,
    pr: null,
    painel: anterior?.painel ?? null,
    sessao: anterior?.sessao ?? null,
    pergunta: null,
    resposta: null,
    anterior: null,
    artefatos: anterior?.artefatos ?? [],
    provaDoDebrief: anterior?.provaDoDebrief ?? null,
    historico: anterior?.historico ?? [],
  };
}

/** O artefato do evento com a data de agora, no fim da lista; a URL que já está lá não se repete. */
function comArtefato(artefatos, ev, c) {
  const lista = artefatos ?? [];
  if (lista.some((a) => a.url === ev.artefato.url)) return lista;
  return [...lista, { tipo: ev.artefato.tipo, url: ev.artefato.url, em: c.agora.toISOString() }];
}

/** O link do debrief da issue (o último artefato `debrief`); null sem ele. */
export const linkDoDebrief = (e) => (e?.artefatos ?? []).filter((a) => a.tipo === 'debrief').at(-1)?.url ?? null;

/** O `artefato` do debrief (o tipo do evento da sessão). */
const ehDebrief = (ev) => ev.artefato?.tipo === 'debrief';

/** O `/piloto prova` só vale com o artefato do debrief e a prova dele ainda não respondida. */
const provaDoDebriefAPedir = (e) => (e.artefatos ?? []).some((a) => a.tipo === 'debrief') && e.provaDoDebrief !== 'respondida';

const horasDesde = (desde, agora) => (agora.getTime() - Date.parse(desde)) / HORA;

/**
 * A tabela de transições do plano `docs/plan/piloto-legivel.md` ("A máquina de estados"), uma regra por linha. Cada
 * regra devolve null quando a condição não se cumpre; a primeira que devolve algo decide. `de` são os estados de
 * partida (`null` é a issue sem estado); `para` monta o estado novo a partir de uma cópia; `efeitos` os devolve.
 */
/**
 * De onde o `iniciar` parte: sem estado, `discovery` (a issue que já tem artefato), `pausada` e `concluida` (a issue
 * reaberta, #521). A issue fechada não chega à tabela: o `aplicar` recusa o `iniciar` antes, com o 😕, e `concluida`
 * só sai pelo `iniciar` explícito.
 */
const DE_INICIAR = [null, 'discovery', 'pausada', 'concluida'];

const REGRAS = [
  // iniciar, na ordem da tabela: a primeira condição que se cumpre decide. Sem etapa pendente não há linha (a issue
  // com tudo em [x] é uma entrega esperando o PR final): o iniciar é inválido.
  {
    de: DE_INICIAR, evento: 'iniciar',
    quando: (_e, _ev, c) => !!c.etapaDaVez && !c.contrato.valido,
    para: (e) => e, mesmoEstado: true,
    efeitos: (_e, _ev, c) => [{ tipo: 'comentar', texto: 'recusa', faltas: c.contrato.faltas }],
  },
  {
    de: DE_INICIAR, evento: 'iniciar',
    quando: (_e, _ev, c) => !!c.etapaDaVez && c.grande && !c.planoNaMain,
    para: (e, _ev, c) => ({ ...estadoNovo(e, c), estado: 'aguardando_plano' }),
    efeitos: () => [{ tipo: 'reagir', reacao: 'entendi' }, { tipo: 'painel' }],
  },
  {
    de: DE_INICIAR, evento: 'iniciar',
    quando: (_e, _ev, c) => !!c.etapaDaVez && !!c.prDaEtapa,
    para: (e, _ev, c) => ({ ...estadoNovo(e, c), estado: 'em_revisao', pr: c.prDaEtapa }),
    efeitos: () => [{ tipo: 'reagir', reacao: 'entendi' }, { tipo: 'painel' }],
  },
  {
    de: DE_INICIAR, evento: 'iniciar',
    quando: (_e, _ev, c) => !!c.etapaDaVez,
    para: (e, _ev, c) => ({ ...estadoNovo(e, c), estado: 'disparada' }),
    efeitos: () => [{ tipo: 'reagir', reacao: 'entendi' }, { tipo: 'disparar' }, { tipo: 'painel' }],
  },
  {
    de: ['aguardando_plano'], evento: 'plano',
    para: (e, _ev, c) => ({ ...e, estado: 'disparada', etapa: c.etapaDaVez, entrega: c.entrega ?? e.entrega }),
    efeitos: () => [{ tipo: 'disparar' }, { tipo: 'painel' }],
  },
  {
    de: ['disparada'], evento: 'comecei',
    para: (e) => ({ ...e, estado: 'executando' }),
    efeitos: () => [{ tipo: 'painel' }],
  },
  {
    de: ['disparada', 'executando'], evento: 'parei',
    para: (e, ev) => ({ ...e, estado: 'parada', pergunta: ev.pergunta ?? null }),
    efeitos: () => [{ tipo: 'comentar', texto: 'parada' }, { tipo: 'painel' }],
  },
  {
    de: ['disparada', 'executando'], evento: 'pr',
    para: (e, ev) => ({ ...e, estado: 'em_revisao', pr: ev.numero, tentativas: 0 }),
    efeitos: () => [{ tipo: 'painel' }],
  },
  // A pergunta fica junto da resposta até o merge da etapa: o `/seguir A` (ou o `/seguir` sozinho, que segue a
  // recomendada) só faz sentido com as opções, e a sessão seguinte as lê no estado.
  {
    de: ['parada'], evento: 'seguir',
    para: (e, ev) => ({ ...e, estado: 'disparada', resposta: ev.texto ?? '', tentativas: 0 }),
    efeitos: () => [{ tipo: 'reagir', reacao: 'entendi' }, { tipo: 'disparar' }, { tipo: 'painel' }],
  },
  {
    de: ['em_revisao'], evento: 'aprovado',
    para: (e) => e, mesmoEstado: true,
    efeitos: (_e, ev) => [{ tipo: 'mergear', numero: ev.numero, sha: ev.sha ?? null }],
  },
  {
    de: ['em_revisao'], evento: 'mergeada',
    quando: (e, ev, c) => ev.etapa === e.etapa && !!c.proximaEtapa,
    para: (e, _ev, c) => ({ ...e, estado: 'disparada', etapa: c.proximaEtapa, pr: null, pergunta: null, resposta: null, tentativas: 0 }),
    efeitos: (_e, ev) => [{ tipo: 'marcar', etapa: ev.etapa }, { tipo: 'disparar' }, { tipo: 'painel' }],
  },
  // A última etapa de uma entrega pede a sessão do debrief (docs/plan/piloto-ensina.md, etapa 4): o PR final espera o
  // link dele, ou o prazo (`SEM_SINAL_HORAS`, sem nova tentativa).
  {
    de: ['em_revisao'], evento: 'mergeada',
    quando: (e, ev, c) => ev.etapa === e.etapa && !c.proximaEtapa && !!e.entrega,
    // O debrief de uma entrega anterior (a issue reaberta, #521) não vale para esta: sai da lista, e a prova dele também.
    para: (e) => ({
      ...e, estado: 'debrief', pr: null, pergunta: null, resposta: null, tentativas: 0,
      artefatos: (e.artefatos ?? []).filter((a) => a.tipo !== 'debrief'), provaDoDebrief: null,
    }),
    efeitos: (_e, ev) => [{ tipo: 'marcar', etapa: ev.etapa }, { tipo: 'disparar' }, { tipo: 'painel' }],
  },
  // Sem entrega (o estado antigo, de antes de ela ser guardada), o PR final sai como antes, sem debrief.
  {
    de: ['em_revisao'], evento: 'mergeada',
    quando: (e, ev, c) => ev.etapa === e.etapa && !c.proximaEtapa,
    para: (e) => ({ ...e, estado: 'entrega_aberta', pr: null, pergunta: null, resposta: null, tentativas: 0 }),
    // O PR final antes do [x]: se ele falha, nada é gravado, e o vigia refaz o mergeada com a etapa ainda sem [x].
    efeitos: (_e, ev) => [{ tipo: 'pr_final' }, { tipo: 'marcar', etapa: ev.etapa }, { tipo: 'comentar', texto: 'entrega' }, { tipo: 'painel' }],
  },
  // O debrief que não chegou no prazo: o PR final abre sem o link, e não há nova tentativa.
  {
    de: ['debrief'], evento: 'relogio',
    quando: prazoVencido,
    para: (e) => ({ ...e, estado: 'entrega_aberta' }),
    efeitos: () => [{ tipo: 'pr_final' }, { tipo: 'comentar', texto: 'entrega' }, { tipo: 'painel' }],
  },
  // relogio: a tentativa que seria a MAX_TENTATIVAS-ésima para a issue; as outras redisparam.
  {
    de: ['disparada', 'executando', 'em_revisao'], evento: 'relogio',
    quando: (e, ev, c) => prazoVencido(e, ev, c) && e.tentativas + 1 >= MAX_TENTATIVAS,
    para: (e) => ({ ...e, estado: 'parada', pergunta: perguntaDoPiloto(e.etapa) }),
    efeitos: () => [{ tipo: 'comentar', texto: 'parada' }, { tipo: 'painel' }],
  },
  {
    de: ['disparada', 'executando', 'em_revisao'], evento: 'relogio',
    quando: prazoVencido,
    para: (e) => ({ ...e, estado: 'disparada', tentativas: e.tentativas + 1 }),
    efeitos: () => [{ tipo: 'disparar' }, { tipo: 'painel' }],
  },
  // Os artefatos do simulator (docs/plan/piloto-ensina.md, etapa 3): sem estado, o primeiro cria o `discovery` e o
  // painel; com estado, entra na lista (a mesma URL não se repete) e o painel o mostra.
  {
    de: [null], evento: 'artefato',
    para: (_e, ev, c) => ({ ...estadoNovo(null, c), estado: 'discovery', etapa: null, entrega: null, artefatos: comArtefato([], ev, c) }),
    efeitos: () => [{ tipo: 'painel' }],
  },
  // O debrief chegou: o PR final abre com o link. O PR final sai antes do comentário, e se ele falha nada é gravado.
  {
    de: ['debrief'], evento: 'artefato',
    quando: (_e, ev) => ehDebrief(ev),
    para: (e, ev, c) => ({ ...e, estado: 'entrega_aberta', artefatos: comArtefato(e.artefatos, ev, c), provaDoDebrief: 'pendente' }),
    efeitos: () => [{ tipo: 'pr_final' }, { tipo: 'comentar', texto: 'entrega' }, { tipo: 'painel' }],
  },
  // O debrief que chegou depois do prazo: entra no painel e no corpo do PR final já aberto (uma vez só).
  {
    de: ['entrega_aberta'], evento: 'artefato',
    quando: (_e, ev) => ehDebrief(ev),
    para: (e, ev, c) => ({ ...e, artefatos: comArtefato(e.artefatos, ev, c), provaDoDebrief: e.provaDoDebrief ?? 'pendente' }), mesmoEstado: true,
    efeitos: () => [{ tipo: 'debrief_no_pr_final' }, { tipo: 'painel' }],
  },
  {
    de: ESTADOS, evento: 'artefato',
    para: (e, ev, c) => ({ ...e, artefatos: comArtefato(e.artefatos, ev, c) }), mesmoEstado: true,
    efeitos: () => [{ tipo: 'painel' }],
  },
  // O resultado de uma prova (o evento da sessão traz `ev.prova`): as ideias do "o sistema está estranho" e o
  // comentário, em qualquer estado; sem estado continua sem (não há painel a manter). A do debrief fica respondida.
  {
    de: [null, ...ESTADOS], evento: 'prova',
    quando: (_e, ev) => !!ev.prova,
    para: (e, ev) => (!e ? null : ev.prova.origem === 'debrief' ? { ...e, provaDoDebrief: 'respondida' } : e), mesmoEstado: true,
    efeitos: (e) => [{ tipo: 'ideias' }, { tipo: 'comentar', texto: 'prova' }, ...(e ? [{ tipo: 'painel' }] : [])],
  },
  // O comando `/piloto prova` (sem `ev.prova`): pede a sessão que lê as respostas do debrief. Repetir com `pedida`
  // dispara de novo: a sessão anterior pode ter caído, e não há vigia nesses estados.
  {
    de: ['entrega_aberta', 'concluida'], evento: 'prova',
    quando: (e, ev) => !ev.prova && provaDoDebriefAPedir(e),
    para: (e) => ({ ...e, provaDoDebrief: 'pedida' }), mesmoEstado: true,
    efeitos: () => [{ tipo: 'reagir', reacao: 'entendi' }, { tipo: 'disparar' }, { tipo: 'painel' }],
  },
  {
    // O `debrief` não pausa: ele tem prazo, e da `pausada` sem etapa pendente o `iniciar` não volta.
    de: ESTADOS.filter((s) => !['concluida', 'pausada', 'discovery', 'debrief'].includes(s)), evento: 'pausar',
    para: (e) => ({ ...e, estado: 'pausada', anterior: e.estado }),
    efeitos: () => [{ tipo: 'reagir', reacao: 'entendi' }, { tipo: 'painel' }],
  },
  {
    de: ESTADOS.filter((s) => s !== 'concluida'), evento: 'status',
    para: (e) => e, mesmoEstado: true,
    efeitos: () => [{ tipo: 'reagir', reacao: 'entendi' }, { tipo: 'painel' }],
  },
  {
    de: ESTADOS.filter((s) => s !== 'concluida'), evento: 'fechada',
    para: (e) => ({ ...e, estado: 'concluida' }),
    efeitos: () => [{ tipo: 'painel' }],
  },
];

/** Se o prazo do `relogio` venceu no estado atual (a condição das linhas do relógio). */
function prazoVencido(e, ev, c) {
  if (e.estado === 'disparada') return horasDesde(e.desde, c.agora) > DISPARO_HORAS;
  if (e.estado === 'executando' || e.estado === 'debrief') return horasDesde(e.desde, c.agora) > SEM_SINAL_HORAS;
  if (e.estado === 'em_revisao') return !!ev.prParado;
  return false;
}

/**
 * Aplica um evento ao estado de uma issue (null: a issue não está no Piloto). Pura: tudo o que ela não guarda vem do
 * `contexto` (`agora`, `issue`, `contrato`, `grande`, `planoNaMain`, `etapaDaVez`, `proximaEtapa`, `entrega`,
 * `prDaEtapa`). Devolve `{ valida, estado, efeitos, aviso }`: o estado novo (o mesmo objeto, se nada muda) e os
 * efeitos como dados, que o `executar` faz. Par que a tabela não prevê é inválido: o estado não muda, o comando
 * ganha `reagir: confuso` e os outros eventos, só o aviso. O `relogio` sem prazo vencido não muda nada e não avisa.
 */
export function transicao(estado, evento, contexto) {
  const de = estado?.estado ?? null;
  for (const regra of REGRAS) {
    if (regra.evento !== evento.tipo || !regra.de.includes(de)) continue;
    if (regra.quando && !regra.quando(estado, evento, contexto)) continue;
    const efeitos = regra.efeitos(estado, evento, contexto);
    const novo = regra.para(estado, evento, contexto);
    if (!novo) return { valida: true, estado: null, efeitos, aviso: null };
    const mudou = !regra.mesmoEstado;
    const em = contexto.agora.toISOString();
    const nota = [novo.etapa ? `etapa ${novo.etapa}` : null, evento.tipo === 'relogio' && mudou ? `tentativa ${novo.tentativas}` : null].filter(Boolean).join(', ');
    const historico = [...(novo.historico ?? []), { em, de, para: novo.estado, evento: evento.tipo, nota }].slice(-MAX_HISTORICO);
    return { valida: true, estado: { ...novo, desde: mudou ? em : novo.desde, historico }, efeitos, aviso: null };
  }
  if (evento.tipo === 'relogio' && de !== null && de !== 'concluida') return { valida: true, estado, efeitos: [], aviso: null, nada: true };
  const aviso = `o evento ${evento.tipo} não vale no estado ${de ?? 'sem estado'}${evento.tipo === 'mergeada' ? ` (etapa ${evento.etapa}, a do estado é ${estado?.etapa})` : ''}`;
  return { valida: false, estado, efeitos: COMANDOS.includes(evento.tipo) ? [{ tipo: 'reagir', reacao: 'confuso' }] : [], aviso };
}

/** A mensagem do commit de uma transição na branch `piloto`. */
export const mensagemDoCommit = (n, de, para, evento) => `piloto: #${n} ${de ?? 'sem estado'} → ${para} (${evento})`;

// ---------- os eventos da sessão ----------

/** O `event_type` do `repository_dispatch` que a sessão da etapa manda (os outros são ignorados). */
export const TIPO_DO_DESPACHO = 'piloto';
const EVENTOS_DA_SESSAO = ['comecei', 'parei', 'pr', 'artefato', 'prova'];
/** Os eventos que não são de uma etapa: valem sem estado (o discovery, o `curta`, a prova avulsa). */
const EVENTOS_SEM_ETAPA = ['artefato', 'prova'];
export const TIPOS_DE_ARTEFATO = ['mapa', 'prova', 'debrief'];
export const ORIGENS_DA_PROVA = ['discovery', 'bug', 'debrief', 'avulsa'];
export const CERTEZAS = ['chute', 'acho', 'sei'];
export const DESTINOS = ['nao_sabia', 'estranho'];
/** Os limites do evento `prova`: cabem num comentário do GitHub e no `client_payload`. */
export const LIMITES_DA_PROVA = { questoes: 10, resumo: 300, resposta: 300, certa: 300, porque: 1500, area: 100 };
const URL_DE_ARTEFATO = /^https:\/\/claude\.ai\/(?:code\/)?artifact\/[A-Za-z0-9_-]+$/;
/**
 * O id da prova e o da questão vão nos marcadores: só letras (com acento), números, ponto, sublinhado, barra e hífen,
 * sem espaço nem `>` (o `-->` fecharia o comentário).
 */
const ID_DA_PROVA = /^[\p{L}\p{N}][\p{L}\p{N}._/-]{0,99}$/u;
const inteiroPositivo = (v) => {
  const n = typeof v === 'string' && /^\d+$/.test(v.trim()) ? Number(v) : v;
  return Number.isInteger(n) && n > 0 ? n : null;
};
const textoCheio = (t) => typeof t === 'string' && !!t.trim();

/** O `artefato` da sessão: o tipo e a URL de um artifact do Claude. Devolve `{ evento }` ou `{ aviso }`. */
function artefatoDaSessao(dados, issue) {
  if (!TIPOS_DE_ARTEFATO.includes(dados.tipo)) return { aviso: `o artefato da #${issue} tem o tipo ${dados.tipo ?? '(nenhum)'} (${TIPOS_DE_ARTEFATO.join(', ')})` };
  if (typeof dados.url !== 'string' || !URL_DE_ARTEFATO.test(dados.url.trim())) return { aviso: `o artefato da #${issue} não traz a URL de um artifact (https://claude.ai/artifact/<id>)` };
  return { evento: { tipo: 'artefato', artefato: { tipo: dados.tipo, url: dados.url.trim() } } };
}

/**
 * A `prova` da sessão, conferida campo a campo contra os limites (`LIMITES_DA_PROVA`), e copiada só com os campos
 * conhecidos: o texto que vem dela é dado, nunca comando. Devolve `{ evento }` ou `{ aviso }`.
 */
function provaDaSessao(dados, issue) {
  const aviso = (motivo) => ({ aviso: `a prova da #${issue} ${motivo}` });
  const curto = (t, max) => textoCheio(t) && t.length <= max;
  if (typeof dados.id !== 'string' || !ID_DA_PROVA.test(dados.id)) return aviso('não traz o id (letras, números, ponto, sublinhado, barra e hífen, até 100)');
  if (!ORIGENS_DA_PROVA.includes(dados.origem)) return aviso(`tem a origem ${dados.origem ?? '(nenhuma)'} (${ORIGENS_DA_PROVA.join(', ')})`);
  if (!curto(dados.area, LIMITES_DA_PROVA.area)) return aviso(`não traz a área (até ${LIMITES_DA_PROVA.area} caracteres)`);
  if (typeof dados.artefato !== 'string' || !URL_DE_ARTEFATO.test(dados.artefato.trim())) return aviso('não traz a URL do artifact');
  const questoes = dados.questoes;
  if (!Array.isArray(questoes) || !questoes.length || questoes.length > LIMITES_DA_PROVA.questoes) return aviso(`precisa de 1 a ${LIMITES_DA_PROVA.questoes} questões`);
  const lidas = [];
  for (const [i, q] of questoes.entries()) {
    const qual = `a questão ${i + 1}`;
    if (typeof q?.id !== 'string' || !ID_DA_PROVA.test(q.id)) return aviso(`tem ${qual} sem id`);
    if (lidas.some((l) => l.id === q.id)) return aviso(`repete o id ${q.id}`);
    for (const campo of ['resumo', 'resposta']) {
      if (!curto(q[campo], LIMITES_DA_PROVA[campo])) return aviso(`tem ${qual} sem ${campo} (até ${LIMITES_DA_PROVA[campo]} caracteres)`);
    }
    if (!CERTEZAS.includes(q.certeza)) return aviso(`tem ${qual} com a certeza ${q.certeza ?? '(nenhuma)'} (${CERTEZAS.join(', ')})`);
    if (typeof q.acertou !== 'boolean') return aviso(`tem ${qual} sem dizer se acertou`);
    const lida = { id: q.id, resumo: q.resumo, resposta: q.resposta, certeza: q.certeza, acertou: q.acertou };
    if (!q.acertou) {
      if (!curto(q.certa, LIMITES_DA_PROVA.certa)) return aviso(`tem ${qual} errada sem a certa (até ${LIMITES_DA_PROVA.certa} caracteres)`);
      if (typeof q.porque !== 'string' || q.porque.length > LIMITES_DA_PROVA.porque) return aviso(`tem ${qual} errada sem o porquê (até ${LIMITES_DA_PROVA.porque} caracteres; vazio vale)`);
      if (!DESTINOS.includes(q.destino)) return aviso(`tem ${qual} errada com o destino ${q.destino ?? '(nenhum)'} (${DESTINOS.join(', ')})`);
      Object.assign(lida, { certa: q.certa, porque: q.porque, destino: q.destino });
    }
    lidas.push(lida);
  }
  return { evento: { tipo: 'prova', prova: { id: dados.id, origem: dados.origem, area: dados.area, artefato: dados.artefato.trim(), questoes: lidas } } };
}

/**
 * Traduz o `client_payload` de um `repository_dispatch` da sessão (`{ issue, etapa, evento, dados }`) no evento da
 * máquina, conferindo-o contra o estado da issue. Pura. Devolve `{ evento }` ou `{ aviso }`: a issue e o evento são
 * obrigatórios. Os da etapa (`comecei`, `parei`, `pr`) exigem a etapa, e ela tem de ser a do estado (a sessão de uma
 * etapa já passada não mexe na da vez); `parei` exige `dados.pergunta.texto` e ao menos uma opção, cada uma com
 * `letra` e `texto`; `pr`, `dados.numero`. O `artefato` e a `prova` não levam etapa e valem sem estado.
 */
export function eventoDaSessao(payload, estado) {
  const issue = inteiroPositivo(payload?.issue);
  if (!issue) return { aviso: 'o payload da sessão não traz a issue' };
  const tipo = payload.evento;
  if (!EVENTOS_DA_SESSAO.includes(tipo)) return { aviso: `o evento ${tipo ?? '(nenhum)'} da sessão na #${issue} não existe (${EVENTOS_DA_SESSAO.join(', ')})` };
  const dados = payload.dados && typeof payload.dados === 'object' ? payload.dados : {};
  if (tipo === 'artefato') return artefatoDaSessao(dados, issue);
  if (tipo === 'prova') return provaDaSessao(dados, issue);
  const etapa = inteiroPositivo(payload.etapa);
  if (!etapa) return { aviso: `o payload da sessão na #${issue} não traz a etapa` };
  let evento = { tipo, etapa };
  if (tipo === 'parei') {
    const pergunta = dados.pergunta;
    if (typeof pergunta?.texto !== 'string' || !pergunta.texto.trim()) return { aviso: `o parei da #${issue} não traz a pergunta` };
    if (!Array.isArray(pergunta.opcoes) || !pergunta.opcoes.length) return { aviso: `o parei da #${issue} não traz nenhuma opção` };
    if (!pergunta.opcoes.every((o) => textoCheio(o?.letra) && textoCheio(o?.texto))) return { aviso: `o parei da #${issue} traz uma opção sem letra ou sem texto` };
    evento = { ...evento, pergunta };
  }
  if (tipo === 'pr') {
    const numero = inteiroPositivo(dados.numero);
    if (!numero) return { aviso: `o pr da #${issue} não traz o número do PR` };
    evento = { ...evento, numero };
  }
  if (!estado) return { aviso: `a #${issue} não está no Piloto: ${tipo} da sessão ignorado` };
  if (estado.etapa !== etapa) return { aviso: `o ${tipo} da sessão na #${issue} é da etapa ${etapa}, e a do estado é a etapa ${estado.etapa}` };
  return { evento };
}

// ---------- os comandos do usuário ----------

const COMANDO_PILOTO = /^\/piloto\s+(iniciar|pausar|status|prova)$/i;
const COMANDO_SEGUIR = /^\/seguir(?:\s+(.*))?$/is;

/**
 * Lê o comando de um comentário na issue: só a primeira linha, sem diferenciar maiúsculas. `/piloto iniciar`,
 * `/piloto pausar`, `/piloto status` e `/piloto prova` viram `{ tipo }` (o `prova` sem `prova`, que é o que o separa
 * do evento da sessão); `/seguir <decisão>` vira `{ tipo: 'seguir', texto }`, com o
 * texto inteiro depois da palavra (vazio: a sessão segue a recomendada) e, depois de uma linha em branco, o resto do
 * comentário, que é contexto para a sessão. Outra coisa (`/piloto qualquer`, texto sem `/`) dá null. Pura.
 */
export function lerComando(texto) {
  const [primeira = '', ...resto] = String(texto ?? '').replace(/\r\n?/g, '\n').trim().split('\n');
  const linha = primeira.trim();
  const piloto = COMANDO_PILOTO.exec(linha);
  if (piloto) return { tipo: piloto[1].toLowerCase() };
  const seguir = COMANDO_SEGUIR.exec(linha);
  if (!seguir) return null;
  const contexto = resto.join('\n').trim();
  return { tipo: 'seguir', texto: [(seguir[1] ?? '').trim(), contexto].filter(Boolean).join('\n\n') };
}

/** Só o dono do repositório comanda o Piloto, e só numa issue (o comentário num PR é outra coisa). */
export const comentarioDeComando = (issue, comentario) => !issue?.pull_request && comentario?.author_association === 'OWNER';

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
 * é o que o vigia usa para retomar um PR parado. `etapaDaVez` é o número da etapa da vez na issue. `revisar` só vem
 * quando o único portão que falta é o `Revisar: sim`: é o que leva o aviso ao dono (`textoDaRevisao`).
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

  if (contrato.revisar === 'sim') return { ...nao('Revisar: sim — espera o merge do usuário'), revisar: true };
  if (contrato.revisar !== 'não') return nao('o contrato da etapa não tem Revisar: sim|não');
  return { merge: true, motivo: 'todos os portões passaram', daSessao: false };
}

// ---------- o vigia ----------

/** Os estados que o relógio não olha: neles só um comando ou o merge do plano faz a issue andar. */
const PARADOS = ['concluida', 'pausada', 'parada', 'aguardando_plano', 'discovery'];

/**
 * O evento que o vigia entrega a uma issue com estado; null se nenhum. `aberta` diz se a issue continua aberta;
 * `planoNaMain`, se o plano dela já está na `main`; `pr`, o PR do estado (`state`, `merged_at`, `etapa`) e `avaliado`,
 * o `portao` dele com a `ultimaAtividade`. Cobre o evento que se perdeu na fila: issue fechada, plano mergeado, PR
 * mergeado ou que passa no portão. O PR fechado sem merge conta como parado: a sessão é pedida de novo e abre outro.
 */
export function eventoDoVigia({ estado, aberta, planoNaMain, pr, avaliado, agora }) {
  if (estado.estado === 'concluida') return null;
  if (!aberta) return { tipo: 'fechada' };
  if (estado.estado === 'aguardando_plano') return planoNaMain ? { tipo: 'plano' } : null;
  if (PARADOS.includes(estado.estado)) return null;
  if (estado.estado === 'em_revisao' && pr) {
    if (pr.merged_at) return { tipo: 'mergeada', numero: pr.number, etapa: pr.etapa };
    if (pr.state === 'open' && avaliado?.portao.merge) return { tipo: 'aprovado', numero: pr.number, sha: pr.head?.sha ?? null };
    if (pr.state !== 'open') return { tipo: 'relogio', prParado: `o PR #${pr.number} foi fechado sem merge` };
    const parado = pr.state === 'open' && avaliado && avaliado.portao.daSessao && agora - Date.parse(avaliado.ultimaAtividade) > PARADO_HORAS * HORA;
    return { tipo: 'relogio', prParado: parado ? avaliado.portao.motivo : null };
  }
  if (estado.estado === 'entrega_aberta') return null;
  return { tipo: 'relogio', prParado: null };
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

/**
 * O corpo do PR final com a seção `## Debrief` (o link) logo depois da primeira linha, o `Closes #N` (no corpo que não
 * começa por ele, no topo); o corpo que já tem a seção fica como está. Sem link, o corpo como veio.
 */
export function comDebrief(corpo, url) {
  const texto = corpo ?? '';
  if (!url || /^##\s+Debrief\s*$/m.test(texto)) return texto;
  const secao = ['## Debrief', '', url];
  const [primeira, ...resto] = texto.split('\n');
  // O corpo que não começa pelo `Closes #N` (o PR final aberto à mão) recebe a seção no topo.
  if (!/^(closes|fixes|resolves)\s+#\d+/i.test(primeira)) return texto.trim() ? [...secao, '', texto].join('\n') : `${secao.join('\n')}\n`;
  const depois = resto.join('\n').replace(/^\n+/, '');
  return [primeira, '', ...secao, ...(depois ? ['', depois] : [''])].join('\n');
}

/**
 * O corpo do PR `entrega/<N>-… → main`: fecha a issue, traz o link do debrief (se há), lista os PRs de etapa e copia
 * o Handoff de cada uma do plano.
 */
export function corpoDoPrFinal({ numero, plano, etapas, debrief = null }) {
  const partes = [`Closes #${numero}`, '', '## Etapas', ''];
  for (const e of etapas) partes.push(`- [#${e.numero}](${e.url}) ${e.titulo}`);
  if (!etapas.length) partes.push('_(nenhum PR de etapa encontrado)_');
  partes.push('', '## Handoffs', '');
  for (const h of handoffsDoPlano(plano)) partes.push(`### ${h.numero}. ${h.titulo}`, '', h.texto || '_(sem Handoff)_', '');
  return comDebrief(`${partes.join('\n').trimEnd()}\n`, debrief);
}

// ---------- os textos na issue ----------
// O que o App diz na issue: o painel (editado no lugar), a parada, a recusa, a entrega e o aviso do `Revisar: sim`.
// Puros, com o Markdown fixado nos testes: o texto é a interface com o usuário.

/**
 * A menção ao dono do repositório (`@dono`), que faz o GitHub avisar no celular e por email (#654). Só vai em
 * comentário novo (menção em texto editado não notifica, então o painel fica sem ela); sem dono, nada.
 */
const mencao = (dono) => (dono ? `@${dono}` : null);

/** O dono do repositório (`GITHUB_REPOSITORY` = `dono/repo`): é quem o Piloto marca quando a entrega espera por ele. */
export const donoDoRepositorio = (repo) => String(repo ?? '').split('/')[0] || null;

/** Cada estado em palavras, com o emoji da primeira linha do painel. */
const ESTADOS_NO_PAINEL = {
  discovery: ['🧭', 'Em discovery'],
  aguardando_plano: ['⏳', 'Esperando o merge do plano na `main`'],
  disparada: ['🚀', 'Sessão pedida'],
  executando: ['🛠️', 'Sessão em andamento'],
  parada: ['⏸️', 'Parada: espera a sua decisão'],
  em_revisao: ['🔍', 'PR da etapa em revisão'],
  debrief: ['📝', 'Debrief da entrega: a sessão compara a entrega com a `main`'],
  entrega_aberta: ['📦', 'Entrega pronta para a sua revisão'],
  pausada: ['💤', 'Pausada'],
  concluida: ['✅', 'Concluída'],
};

/** Os comandos que a tabela de transições aceita em cada estado (o que o painel lembra no fim). */
const COMANDOS_DO_ESTADO = {
  discovery: ['/piloto iniciar', '/piloto status'],
  debrief: ['/piloto status'],
  parada: ['/seguir <letra>', '/piloto pausar', '/piloto status'],
  pausada: ['/piloto iniciar', '/piloto status'],
  concluida: [],
};
const COMANDOS_DE_SEMPRE = ['/piloto pausar', '/piloto status'];

/** Os comandos do estado, com o `/piloto prova` onde a tabela o aceita (o debrief publicado e a prova dele não respondida). */
function comandosDoEstado(estado) {
  const comandos = COMANDOS_DO_ESTADO[estado.estado] ?? COMANDOS_DE_SEMPRE;
  return ['entrega_aberta', 'concluida'].includes(estado.estado) && provaDoDebriefAPedir(estado) ? [...comandos, '/piloto prova'] : comandos;
}

const NOME_DO_ARTEFATO = { mapa: 'Mapa', prova: 'Prova', debrief: 'Debrief' };
const DIA = new Intl.DateTimeFormat('pt-BR', { timeZone: 'America/Sao_Paulo', day: '2-digit', month: '2-digit', year: 'numeric' });
/** "12/11/2026": o dia de um instante, no fuso do usuário; vazio sem data válida. */
const diaDe = (iso) => (Number.isFinite(Date.parse(iso)) ? DIA.format(new Date(iso)) : '');

/** "há 25 min", "há 3 h", "há 2 dias": o tempo desde `desde`, arredondado para baixo; null sem data válida. */
export function haQuanto(desde, agora) {
  if (!Number.isFinite(Date.parse(desde))) return null;
  const minutos = Math.max(0, Math.floor((agora.getTime() - Date.parse(desde)) / 60_000));
  if (minutos < 60) return minutos < 1 ? 'agora há pouco' : `há ${minutos} min`;
  const horas = Math.floor(minutos / 60);
  if (horas < 24) return `há ${horas} h`;
  const dias = Math.floor(horas / 24);
  return `há ${dias} ${dias === 1 ? 'dia' : 'dias'}`;
}

/** Uma linha só: a quebra (o texto da pergunta vem da sessão) quebraria a tabela e o negrito do Markdown. */
const numaLinha = (texto) => String(texto ?? '').replace(/\s*\n\s*/g, ' ').trim();
/** O | de um título de etapa ou de uma opção quebraria a tabela do Markdown. */
const naCelula = (texto) => numaLinha(texto).replace(/\|/g, '\\|');

/**
 * O painel da issue: o estado em palavras com o emoji, a etapa (`k de n`) e há quanto tempo; a sessão, a entrega e o
 * PR; a tabela das etapas, com o título do checklist da `issue` (o corpo), a situação de cada uma e o PR (os de
 * `etapas`, `[{ etapa, numero }]`, os PRs já mergeados na entrega; o da etapa atual sai do estado); os artefatos (o
 * tipo, o link e o dia) e a prova do debrief; o marcador e os comandos que valem no estado.
 */
export function textoDoPainel(estado, issue, etapas, agora) {
  const itens = itensDasEtapas(issue?.body ?? '').itens;
  const [emoji, nome] = ESTADOS_NO_PAINEL[estado.estado] ?? ['❔', estado.estado];
  const etapa = estado.etapa && !['debrief', 'entrega_aberta', 'concluida'].includes(estado.estado)
    ? ` · etapa ${estado.etapa}${itens.length ? ` de ${itens.length}` : ''}` : '';
  const quanto = haQuanto(estado.desde, agora);
  const linhas = [`**${emoji} ${nome}**${etapa}${quanto ? ` · ${quanto}` : ''}`, ''];
  if (estado.sessao) linhas.push(`- Sessão: ${estado.sessao}`);
  if (estado.entrega) linhas.push(`- Entrega: \`${estado.entrega}\``);
  if (estado.pr) linhas.push(`- PR: #${estado.pr}`);
  if (itens.length) {
    const prs = new Map((etapas ?? []).map((e) => [e.etapa, e.numero]));
    const atualParada = ['parada', 'pausada'].includes(estado.estado);
    if (linhas.at(-1) !== '') linhas.push('');
    linhas.push('| # | Etapa | | PR |', '|---|---|---|---|');
    itens.forEach((item, i) => {
      const k = i + 1;
      const atual = k === estado.etapa && !item.feito && !['debrief', 'entrega_aberta', 'concluida'].includes(estado.estado);
      const situacao = item.feito ? '✅' : atual ? (atualParada ? '⏸️' : '▶️') : '—';
      const pr = prs.get(k) ?? (atual && estado.pr ? estado.pr : null);
      linhas.push(`| ${k} | ${naCelula(item.titulo)} | ${situacao} | ${pr ? `#${pr}` : '—'} |`);
    });
  }
  const artefatos = estado.artefatos ?? [];
  if (artefatos.length || estado.provaDoDebrief) {
    if (linhas.at(-1) !== '') linhas.push('');
    linhas.push('**Artefatos**', '');
    for (const a of artefatos) linhas.push(`- ${NOME_DO_ARTEFATO[a.tipo] ?? a.tipo}: ${a.url}${diaDe(a.em) ? ` · ${diaDe(a.em)}` : ''}`);
    if (estado.provaDoDebrief) linhas.push(`- Prova do debrief: ${estado.provaDoDebrief}`);
  }
  const comandos = comandosDoEstado(estado);
  linhas.push('', MARCADOR_PAINEL);
  if (comandos.length) linhas.push(`Comandos: ${comandos.map((c) => `\`${c}\``).join(' · ')}`);
  return linhas.join('\n');
}

/**
 * A parada: a menção ao dono (antes do título, para aparecer na notificação), o título, a pergunta e o porquê, a tabela
 * das opções (a recomendada em negrito), a resposta pronta e, num `<details>`, o que já foi feito e a branch (a pergunta
 * do próprio Piloto não tem nenhum dos dois, e fica sem ele).
 */
export function textoDaParada(estado, dono = null) {
  const p = estado.pergunta ?? {};
  const opcoes = p.opcoes ?? [];
  const recomendada = opcoes.find((o) => o.recomendada);
  const linhas = [`<!-- piloto:parada etapa=${estado.etapa} -->`];
  if (mencao(dono)) linhas.push(`${mencao(dono)}, a etapa ${estado.etapa} parou e espera a sua decisão.`, '');
  linhas.push(`## ⏸️ Etapa ${estado.etapa} parada: preciso de uma decisão`, '', `**${numaLinha(marcacaoDaSessao(p.texto))}**`);
  if (p.porque) linhas.push('', marcacaoDaSessao(p.porque));
  linhas.push('', '| | Opção |', '|---|---|');
  for (const o of opcoes) {
    const letra = naCelula(marcacaoDaSessao(o.letra));
    const texto = naCelula(marcacaoDaSessao(o.texto));
    linhas.push(o.recomendada ? `| **${letra}** | **${texto}** (recomendada) |` : `| ${letra} | ${texto} |`);
  }
  linhas.push('', recomendada
    ? `Responda \`/seguir ${noCodigo(recomendada.letra)}\` (ou \`/seguir\` e o que quiser dizer).`
    : 'Responda `/seguir` e a letra da opção (ou o que quiser dizer).');
  if (p.feito || p.branch) {
    linhas.push('', '<details><summary>O que já foi feito</summary>', '');
    if (p.feito) linhas.push(marcacaoDaSessao(p.feito));
    if (p.branch) linhas.push(...(p.feito ? [''] : []), `Branch: \`${noCodigo(p.branch)}\``);
    linhas.push('', '</details>');
  }
  return linhas.join('\n');
}

/** A recusa do `iniciar`: o que falta no contrato (as faltas do `contratoDaIssue`) e como recomeçar. */
export function textoDaRecusa(faltas) {
  return [
    'O contrato desta issue não está completo, e o Piloto não a iniciou. Falta:',
    '',
    ...faltas.map((f) => `- ${f}`),
    '',
    'Corrija o corpo e comente `/piloto iniciar` de novo.',
  ].join('\n');
}

/**
 * O aviso de entrega pronta, com a menção ao dono e o PR final (o `#N` vira link na issue); sem ele (faltou o App), o
 * que fazer à mão. Com o debrief, o link dele; sem ele, quando o estado acaba de sair de `debrief` (o prazo venceu), o
 * aviso.
 */
export function textoDaEntrega(estado, dono = null) {
  const debrief = linkDoDebrief(estado);
  const doDebrief = debrief ? `\n\nDebrief: ${debrief}` : estado.estado === 'entrega_aberta' && (estado.historico ?? []).at(-1)?.de === 'debrief' ? '\n\nO debrief não chegou no prazo: o PR final abriu sem ele.' : '';
  const inicio = mencao(dono) ? `${mencao(dono)}, a entrega está pronta` : 'Entrega pronta';
  if (estado.pr) return `${inicio} para a sua revisão: PR #${estado.pr}.${doDebrief}`;
  return `${inicio} para a sua revisão, mas o PR final não foi aberto (falta o token do App): abra \`${estado.entrega}\` → \`main\` à mão.${doDebrief}`;
}

/** O marcador do aviso do `Revisar: sim` do PR `pr` da etapa `etapa`: é por ele que o aviso sai uma vez por PR. */
export const marcadorDaRevisao = (etapa, pr) => `<!-- piloto:revisar etapa=${etapa} pr=${pr} -->`;

/** O aviso de que o PR da etapa passou nos portões e só falta o merge do dono (`Revisar: sim`), com a menção. */
export function textoDaRevisao({ etapa, pr, dono }) {
  const quem = mencao(dono) ? `${mencao(dono)}, o PR` : 'O PR';
  return [
    marcadorDaRevisao(etapa, pr),
    `${quem} #${pr} da etapa ${etapa} passou nos portões e espera a sua revisão: com \`Revisar: sim\`, o merge na entrega é seu.`,
  ].join('\n');
}

const ORIGEM_EM_PALAVRAS = { discovery: 'discovery', bug: 'depois de um bug', debrief: 'debrief', avulsa: 'avulsa' };
const DESTINO_EM_PALAVRAS = { nao_sabia: 'eu não sabia', estranho: 'o sistema está estranho' };

/**
 * O texto que veio da sessão, pronto para ir na voz do App: numa linha, sem comentário HTML (nem um `<!--` ou `-->`
 * solto, que esconderia o resto ou forjaria um marcador do Piloto) e com cada menção (`@nome`) entre crases, para não
 * notificar ninguém. A crase do texto vira aspas simples: uma solta casaria com a da menção e a deixaria de fora.
 * O `@` depois de letra ou número (um email) não é menção, e fica.
 */
export function falaDaSessao(texto) {
  return numaLinha(semComentario(texto))
    .replace(/`/g, "'")
    .replace(MENCAO, '$1`@$2`')
    .replace(/\s{2,}/g, ' ');
}

/** A menção do GitHub (`@nome` ou `@org/time`); o `@` depois de letra ou número (um email) não é menção. */
const MENCAO = /(^|[^\p{L}\p{N}])@([A-Za-z0-9][A-Za-z0-9-]*(?:\/[A-Za-z0-9._-]+)?)/gu;
/** Sem comentário HTML, nem um `<!--` ou `-->` solto. */
const semComentario = (texto) => String(texto ?? '').replace(/<!--[\s\S]*?-->/g, ' ').replace(/<!--|-->/g, ' ');
/** Um trecho de código (crases de abertura e de fechamento do mesmo tamanho), como o Markdown os pareia. */
const TRECHO_DE_CODIGO = /(?<!`)(`+)(?!`)[\s\S]*?(?<!`)\1(?!`)/g;

/**
 * O texto livre da sessão na parada (#661): como o `falaDaSessao`, sem comentário HTML e com cada menção fora de código
 * entre crases, mas guardando as quebras de linha (o `feito`) e os trechos de código (o `/seguir A` da pergunta do
 * próprio Piloto). Só a crase solta vira aspas simples: ela casaria com a da menção e a deixaria de fora.
 */
function marcacaoDaSessao(texto) {
  const limpo = semComentario(texto);
  let saida = '';
  let desde = 0;
  const fora = (trecho) => trecho.replace(/`/g, "'").replace(MENCAO, '$1`@$2`').replace(/[ \t]{2,}/g, ' ');
  for (const m of limpo.matchAll(TRECHO_DE_CODIGO)) {
    saida += fora(limpo.slice(desde, m.index)) + m[0];
    desde = m.index + m[0].length;
  }
  return (saida + fora(limpo.slice(desde))).replace(/[ \t]+$/gm, '');
}

/** O texto da sessão que vai dentro de um trecho de código da parada (a branch, a letra no `/seguir`). */
const noCodigo = (texto) => numaLinha(texto).replace(/`/g, "'");

/** O marcador do corpo da ideia aberta para a questão `q` da prova `id`: é por ele que a mesma ideia não se repete. */
export const marcadorDaIdeia = (id, q) => `<!-- piloto:ideia prova=${id} questao=${q} -->`;

/**
 * O resultado de uma prova, na issue: o marcador, o título com a área e a origem, o link do artefato, o placar e uma
 * linha por questão (✅ ou ❌, o resumo, a resposta e a certeza); na errada, a certa, o "por quê" e o destino (com a
 * ideia aberta, `ideias`: o id da questão → o número da issue). "Sei e errou" ganha ⚠️ e negrito.
 */
export function textoDaProva(prova, ideias = new Map()) {
  const certas = prova.questoes.filter((q) => q.acertou).length;
  const linhas = [
    `<!-- piloto:prova id=${prova.id} -->`,
    `## 🧪 Prova: ${falaDaSessao(prova.area)} (${ORIGEM_EM_PALAVRAS[prova.origem] ?? prova.origem})`,
    '',
    `Artefato: ${prova.artefato}`,
    '',
    `**${certas} de ${prova.questoes.length}** certas.`,
    '',
  ];
  for (const q of prova.questoes) {
    const linha = `${falaDaSessao(q.resumo)} — ${falaDaSessao(q.resposta)} (${q.certeza})`;
    if (q.acertou) { linhas.push(`- ✅ ${linha}`); continue; }
    linhas.push(q.certeza === 'sei' ? `- ❌ ⚠️ **${linha}: sei e errou**` : `- ❌ ${linha}`);
    linhas.push(`  - Certa: ${falaDaSessao(q.certa)}`);
    if (falaDaSessao(q.porque)) linhas.push(`  - Por quê: ${falaDaSessao(q.porque)}`);
    const ideia = ideias.get(q.id);
    linhas.push(`  - Destino: ${DESTINO_EM_PALAVRAS[q.destino] ?? q.destino}${ideia ? ` → #${ideia}` : ''}`);
  }
  return linhas.join('\n');
}

const TITULO_DA_IDEIA = 120;

/**
 * A `ideia` que o App abre para uma questão em que a pessoa disse "o sistema está estranho": o título (até 120
 * caracteres) e o corpo do formulário de ideia (Motivação, O que explorar, Em aberto), com o marcador.
 */
export function textoDaIdeia(prova, q, issue) {
  const inteiro = `O sistema está estranho: ${falaDaSessao(q.resumo)}`;
  // Por caractere, e não por unidade UTF-16: o corte no meio de um emoji deixaria meio par no título.
  const letras = Array.from(inteiro);
  const titulo = letras.length > TITULO_DA_IDEIA ? `${letras.slice(0, TITULO_DA_IDEIA - 1).join('').trimEnd()}…` : inteiro;
  const porque = falaDaSessao(q.porque);
  const corpo = [
    marcadorDaIdeia(prova.id, q.id),
    '### Motivação',
    '',
    `Na prova da área ${falaDaSessao(prova.area)} (${ORIGEM_EM_PALAVRAS[prova.origem] ?? prova.origem}, na #${issue}), a resposta foi "${falaDaSessao(q.resposta)}" (${q.certeza}), e o código de hoje diz "${falaDaSessao(q.certa)}". Quem respondeu achou que o sistema está estranho, não que não sabia.`,
    ...(porque ? ['', `O porquê, nas palavras de quem respondeu: ${porque}`] : []),
    '',
    `Artefato: ${prova.artefato}`,
    '',
    '### O que explorar',
    '',
    'Se o comportamento de hoje é o que se quer, ou se o código deve mudar para ficar como a resposta esperava.',
    '',
    '### Em aberto',
    '',
    '- O comportamento de hoje fica, e o que muda é a explicação (o nome, a tela, a documentação), ou muda o código?',
    '',
    '_Aberta pelo Piloto a partir da prova (ADR-0051)._',
  ].join('\n');
  return { titulo, corpo };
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
    if (!r.ok) throw Object.assign(new Error(`${metodo} ${caminho}: ${r.status} ${await r.text()}`), { status: r.status });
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

/** O GET que devolve null no 404 (o arquivo ou a branch não existe). */
async function seExiste(promessa) {
  try { return await promessa; } catch (erro) { if (erro.status === 404) return null; throw erro; }
}

const README_DO_ESTADO = `# Estado do Piloto

Esta branch guarda só o estado de cada issue do Piloto, em \`estado/<N>.json\`, e não tem histórico em comum com a
\`main\`. Quem escreve é o workflow \`piloto.yml\`, pelo \`tools/piloto.mjs\` (ADR-0049); cada commit é uma
transição, e o \`git log\` é o histórico. Não edite à mão.
`;

/**
 * O estado das issues em `estado/<N>.json` na branch `piloto`, pela API de conteúdo (sem checkout). Guarda o `sha`
 * de cada arquivo lido para gravar por cima; um `sha` desatualizado (409 ou 422) é erro, e o vigia refaz. A branch
 * nasce, quando falta, de um commit sem pai com o README, pela API de dados do Git.
 */
export function armazemDoEstado(gh) {
  const shas = new Map();
  let branchPronta = false;
  const caminho = (n) => `/contents/estado/${n}.json`;
  const ref = `?ref=${BRANCH_DO_ESTADO}`;

  async function criarBranch() {
    if (branchPronta) return;
    if (await seExiste(gh.get(`/git/ref/heads/${BRANCH_DO_ESTADO}`))) { branchPronta = true; return; }
    const arvore = await gh.post('/git/trees', { tree: [{ path: 'README.md', mode: '100644', type: 'blob', content: README_DO_ESTADO }] });
    const commit = await gh.post('/git/commits', { message: 'piloto: a branch do estado', tree: arvore.sha, parents: [] });
    await gh.post('/git/refs', { ref: `refs/heads/${BRANCH_DO_ESTADO}`, sha: commit.sha });
    branchPronta = true;
  }

  return {
    async lerEstado(n) {
      const arquivo = await seExiste(gh.get(`${caminho(n)}${ref}`));
      if (!arquivo) { shas.delete(n); return null; }
      shas.set(n, arquivo.sha);
      return JSON.parse(Buffer.from(arquivo.content, 'base64').toString('utf8'));
    },
    async gravarEstado(estado, mensagem) {
      await criarBranch();
      const sha = shas.get(estado.issue);
      const conteudo = Buffer.from(`${JSON.stringify(estado, null, 2)}\n`, 'utf8').toString('base64');
      const r = await gh.put(caminho(estado.issue), { message: mensagem, content: conteudo, branch: BRANCH_DO_ESTADO, ...(sha ? { sha } : {}) });
      shas.set(estado.issue, r.content.sha);
    },
    /** Os números das issues com estado gravado. */
    async listar() {
      const arquivos = (await seExiste(gh.get(`/contents/estado${ref}`))) ?? [];
      return arquivos.map((a) => /^(\d+)\.json$/.exec(a.name)?.[1]).filter(Boolean).map(Number).sort((a, b) => a - b);
    },
  };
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

/**
 * O PR de etapa aberto da etapa k da issue n: o de base `entrega/*` com o marcador da etapa, ou, na issue de uma
 * etapa (sem plano), o PR para a `main` que fecha a issue. null se não há.
 */
async function prDaEtapa(ctx, n, k, comPlano) {
  const abertos = await ctx.abertos();
  const pr = abertos.find((p) => comPlano
    ? etapaDoPr(p.body) === k && issueDoPr(p.body) === n && p.base?.ref?.startsWith('entrega/')
    : p.base?.ref === 'main' && citacoesDoCorpo(p.body ?? '').some((c) => c.fecha && c.numero === n));
  return pr?.number ?? null;
}

/**
 * O que a `transicao` precisa saber da issue n e que não fica no estado. A `proximaEtapa` sai da etapa do evento
 * (o `mergeada`), e não da etapa da vez: se o [x] dela já foi escrito numa tentativa que falhou depois, o evento
 * refeito não pula a seguinte. O `prDaEtapa` só o `iniciar` usa.
 */
async function montarContexto(ctx, n, evento) {
  const issue = await ctx.gh.get(`/issues/${n}`);
  const corpo = issue.body ?? '';
  const plano = planoDaIssue(await ctx.planos(), n);
  const k = etapaDaVez(corpo);
  const grande = itensDasEtapas(corpo).itens.length > 1;
  return {
    agora: ctx.agora, issue: n, titulo: issue.title, aberta: issue.state === 'open',
    contrato: contratoDaIssue({ corpo, rotulos: (issue.labels ?? []).map((l) => l.name ?? l) }),
    grande, planoNaMain: !!plano, etapaDaVez: k,
    proximaEtapa: (evento.etapa ?? k) ? etapaDaVez(marcarEtapa(corpo, evento.etapa ?? k)) : null,
    entrega: plano ? nomeDaEntrega(n, plano.nome) : null,
    prDaEtapa: evento.tipo === 'iniciar' && k ? await prDaEtapa(ctx, n, k, grande) : null,
  };
}

// ---------- os efeitos ----------

async function disparar(ctx, n) {
  const { PILOTO_GATILHO_URL: url, PILOTO_GATILHO_TOKEN: token } = ctx.ambiente;
  if (!url || !token) { ctx.log(`::warning::PILOTO_GATILHO_URL ou PILOTO_GATILHO_TOKEN ausente: disparo da #${n} pulado.`); return null; }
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
  return corpo.claude_code_session_url ?? null;
}

/** O PR final aberto (`entrega → main`) da issue; null se não há. */
async function prFinalAberto(ctx, entrega) {
  const dono = ctx.repo.split('/')[0];
  const abertos = await ctx.gh.get(`/pulls?state=open&head=${encodeURIComponent(`${dono}:${entrega}`)}&base=main`);
  return abertos[0]?.number ?? null;
}

/** Põe o link do debrief no corpo do PR final já aberto, pelo App (que o abriu); o corpo que já tem a seção fica. */
async function porDebriefNoPrFinal(ctx, n, numero, url) {
  const pr = await ctx.gh.get(`/pulls/${numero}`);
  const corpo = comDebrief(pr.body ?? '', url);
  if (corpo === (pr.body ?? '')) { ctx.log(`O PR final da #${n} (#${numero}) já tem o debrief.`); return; }
  await falar(ctx).patch(`/pulls/${numero}`, { body: corpo });
  ctx.log(`O debrief entrou no corpo do PR final da #${n} (#${numero}).`);
}

/**
 * Abre o PR final `entrega → main` pelo App, com o link do `debrief` no corpo (se há), ou acha o que já existe (e põe
 * o link nele); devolve o número, ou null sem o token do App.
 */
async function abrirPrFinal(ctx, n, titulo, entrega, debrief = null) {
  const jaAberto = await prFinalAberto(ctx, entrega);
  if (jaAberto) {
    ctx.log(`O PR final da #${n} já existe (#${jaAberto}).`);
    if (debrief) await porDebriefNoPrFinal(ctx, n, jaAberto, debrief);
    return jaAberto;
  }
  // Aberto pelo GITHUB_TOKEN, o PR final não rodaria o CI: só o App o abre.
  if (!ctx.temApp) { ctx.log(`::warning::PILOTO_APP_TOKEN ausente: PR final da #${n} (${entrega} → main) não aberto.`); return null; }
  const final = ctx.app;

  const plano = planoDaIssue(await ctx.planos(), n);
  // O Handoff da última etapa só existe na entrega; se o arquivo sumiu de lá, vale o da main.
  const textoDoPlano = plano
    ? await ctx.gh.cru(`/contents/${plano.caminho}?ref=${encodeURIComponent(entrega)}`).catch(() => plano.texto)
    : '';
  const fechados = await ctx.fechados(entrega);
  const etapas = fechados.filter((p) => p.merged_at).map((p) => ({ numero: p.number, titulo: p.title, url: p.html_url }));
  const tipo = tipoDaMaioria(etapas.map((e) => e.titulo));
  const aberto = await final.post('/pulls', {
    title: `${tipo}: ${titulo} (#${n})`,
    head: entrega,
    base: 'main',
    body: corpoDoPrFinal({ numero: n, plano: textoDoPlano, etapas, debrief }),
  });
  ctx.log(`PR final aberto: ${aberto.html_url}`);
  // A revisão pedida ao dono põe o PR em "Review requested" do GitHub; se falhar, o PR já está aberto e só fica o aviso.
  const dono = donoDoRepositorio(ctx.repo);
  try {
    await final.post(`/pulls/${aberto.number}/requested_reviewers`, { reviewers: [dono] });
    ctx.log(`PR final #${aberto.number}: revisão pedida a ${dono}.`);
  } catch (erro) {
    ctx.log(`::warning::PR final #${aberto.number}: não pedi a revisão de ${dono}: ${erro.message}`);
  }
  return aberto.number;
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

/**
 * O painel, pelo App: criado no primeiro efeito e editado depois, pelo id guardado no estado (se o comentário sumiu ou
 * é de outro autor, nasce outro). A tabela das etapas usa o checklist da issue e os PRs de etapa já mergeados na entrega. Devolve o id.
 */
async function atualizarPainel(ctx, estado) {
  const issue = await ctx.gh.get(`/issues/${estado.issue}`);
  const fechados = estado.entrega ? await ctx.fechados(estado.entrega) : [];
  const etapas = fechados.filter((p) => p.merged_at && etapaDoPr(p.body)).map((p) => ({ etapa: etapaDoPr(p.body), numero: p.number }));
  const body = textoDoPainel(estado, issue, etapas, ctx.agora);
  const app = falar(ctx);
  if (estado.painel) {
    // O 404 é o comentário apagado; o 403 e o 422, o painel escrito por outro autor (o do GITHUB_TOKEN, de antes do
    // App ou de uma execução sem ele), que este token não edita. Nos três casos nasce outro painel.
    try {
      await app.patch(`/issues/comments/${estado.painel}`, { body });
      return estado.painel;
    } catch (erro) {
      if (![403, 404, 422].includes(erro.status)) throw erro;
      ctx.log(`::warning::#${estado.issue}: o painel ${estado.painel} não pôde ser editado (${erro.status}); nasce outro.`);
    }
  }
  const criado = await app.post(`/issues/${estado.issue}/comments`, { body });
  return criado.id;
}

/**
 * O cliente com que o Piloto fala na issue (comentários, painel, reações): o do App; sem o token dele, o do
 * `GITHUB_TOKEN`, com um aviso por execução.
 */
function falar(ctx) {
  if (!ctx.temApp && !ctx.avisouSemApp) {
    ctx.log('::warning::PILOTO_APP_TOKEN ausente: o Piloto fala na issue com o GITHUB_TOKEN (github-actions).');
    ctx.avisouSemApp = true;
  }
  return ctx.app;
}

/**
 * Abre uma `ideia`, pelo App, para cada questão errada com o destino `estranho`; a que já existe com o mesmo marcador
 * (o evento repetido) não se repete. Devolve o id da questão → o número da issue, para o comentário da prova.
 */
async function abrirIdeias(ctx, n, prova) {
  const abertas = new Map();
  const estranhas = prova.questoes.filter((q) => !q.acertou && q.destino === 'estranho');
  if (!estranhas.length) return abertas;
  const existentes = await ctx.gh.lista('/issues?state=all&labels=ideia');
  for (const q of estranhas) {
    const marcador = marcadorDaIdeia(prova.id, q.id);
    const ja = existentes.find((i) => (i.body ?? '').includes(marcador));
    if (ja) { abertas.set(q.id, ja.number); ctx.log(`#${n}: a ideia da questão ${q.id} já existe (#${ja.number}).`); continue; }
    const { titulo, corpo } = textoDaIdeia(prova, q, n);
    const criada = await falar(ctx).post('/issues', { title: titulo, body: corpo, labels: ['ideia'] });
    abertas.set(q.id, criada.number);
    ctx.log(`#${n}: ideia #${criada.number} aberta para a questão ${q.id} da prova ${prova.id}.`);
  }
  return abertas;
}

const TEXTOS = {
  prova: (_estado, _efeito, { evento, ideias }) => textoDaProva(evento.prova, ideias),
  parada: (estado, _efeito, { dono }) => textoDaParada(estado, dono),
  recusa: (_estado, efeito) => textoDaRecusa(efeito.faltas),
  entrega: (estado, _efeito, { dono }) => textoDaEntrega(estado, dono),
};

const REACOES = { entendi: 'eyes', confuso: 'confused' };

/**
 * Faz os efeitos menos o `disparar`, na ordem em que vieram, e devolve o que eles acrescentam ao estado (`painel`,
 * `pr`) e o evento que um deles gera (o `mergeada` do `mergear`). Cada um é idempotente: o `[x]` já marcado, o PR
 * final que já existe, o painel editado e a ideia com o mesmo marcador não se repetem; o comentário da prova, sim (a
 * prova mandada de novo, com mais respostas, é outro resultado). As `ideias` vêm antes do comentário da prova, que
 * cita o número de cada uma.
 */
async function fazerEfeitos(ctx, n, estado, efeitos, evento) {
  const extra = {};
  let seguinte = null, ideias = new Map();
  for (const efeito of efeitos) {
    switch (efeito.tipo) {
      case 'mergear': {
        const pr = await ctx.gh.get(`/pulls/${efeito.numero}`);
        await ctx.gh.put(`/pulls/${efeito.numero}/merge`, { merge_method: 'squash', sha: efeito.sha ?? pr.head.sha });
        ctx.log(`PR #${efeito.numero}: squash na ${pr.base.ref}.`);
        await apagarBranchDaEtapa(ctx, pr);
        seguinte = { tipo: 'mergeada', numero: efeito.numero, etapa: etapaDoPr(pr.body) };
        break;
      }
      case 'marcar': {
        const issue = await ctx.gh.get(`/issues/${n}`);
        const corpo = marcarEtapa(issue.body ?? '', efeito.etapa);
        if (corpo !== issue.body) await ctx.gh.patch(`/issues/${n}`, { body: corpo });
        ctx.log(`#${n}: etapa ${efeito.etapa} marcada.`);
        break;
      }
      case 'pr_final': {
        const issue = await ctx.gh.get(`/issues/${n}`);
        extra.pr = await abrirPrFinal(ctx, n, issue.title, estado.entrega, linkDoDebrief(estado));
        break;
      }
      case 'debrief_no_pr_final': {
        const numero = estado.pr ?? await prFinalAberto(ctx, estado.entrega);
        if (numero) await porDebriefNoPrFinal(ctx, n, numero, linkDoDebrief(estado));
        else ctx.log(`::warning::#${n}: sem PR final aberto, o debrief fica só no painel.`);
        break;
      }
      case 'comentar':
        await falar(ctx).post(`/issues/${n}/comments`, { body: TEXTOS[efeito.texto]({ ...estado, ...extra }, efeito, { evento, ideias, dono: donoDoRepositorio(ctx.repo) }) });
        if (efeito.texto === 'recusa') ctx.log(`::warning::#${n}: o contrato não está completo: falta ${efeito.faltas.join('; ')}`);
        break;
      case 'ideias':
        ideias = await abrirIdeias(ctx, n, evento.prova);
        break;
      case 'painel':
        extra.painel = await atualizarPainel(ctx, { ...estado, ...extra });
        break;
      case 'reagir':
        if (evento.comentario) await falar(ctx).post(`/issues/comments/${evento.comentario}/reactions`, { content: REACOES[efeito.reacao] });
        break;
      case 'disparar':
        break;
      default:
        throw new Error(`efeito desconhecido: ${efeito.tipo}`);
    }
  }
  return { extra, seguinte };
}

/**
 * Leva um evento da máquina à issue n: lê o estado, monta o contexto, chama a `transicao` e, se ela vale, faz os
 * efeitos nesta ordem: todos menos o `disparar`, a gravação do estado novo e o `disparar` por último. Se algo falha
 * antes da gravação, a transição não é gravada, e o próximo evento ou o vigia a refaz; se o `disparar` falha, o estado
 * já diz `disparada`, e o relógio redispara. Sem estado, o `iniciar` faz a issue entrar no Piloto, o `artefato` a põe
 * em `discovery` e a `prova` só comenta (sem gravar estado).
 */
async function aplicar(ctx, n, evento) {
  const estado = await ctx.estados.lerEstado(n);
  // O comando numa issue fora do Piloto segue para a transição, que o recusa com o 😕 (sem ler a issue nem os planos:
  // fora do Piloto, só o iniciar tem linha na tabela); os outros eventos só ficam no log.
  const valeSemEstado = ['iniciar', 'artefato', 'prova'].includes(evento.tipo);
  if (!estado && !valeSemEstado && !evento.comentario) { ctx.log(`#${n} não está no Piloto: ${evento.tipo} ignorado.`); return; }
  // O artefato e a prova da sessão não leem nada da issue: as linhas deles só usam o relógio.
  const semLeitura = evento.tipo === 'artefato' || (evento.tipo === 'prova' && evento.prova) || (!estado && evento.tipo !== 'iniciar');
  const contexto = semLeitura ? { agora: ctx.agora, issue: n } : await montarContexto(ctx, n, evento);
  if (evento.tipo === 'iniciar' && !contexto.aberta) {
    ctx.log(`::warning::#${n} está fechada: iniciar ignorado.`);
    await fazerEfeitos(ctx, n, estado, [{ tipo: 'reagir', reacao: 'confuso' }], evento);
    return;
  }
  const r = transicao(estado, evento, contexto);
  if (!r.valida) {
    ctx.log(`::warning::#${n}: ${r.aviso}.`);
    await fazerEfeitos(ctx, n, estado, r.efeitos, evento);
    return;
  }
  if (r.nada) { ctx.log(`#${n}: ${estado.estado}, nada a fazer.`); return; }
  const { extra, seguinte } = await fazerEfeitos(ctx, n, r.estado ?? estado, r.efeitos, evento);
  if (r.estado) {
    const novo = { ...r.estado, ...extra };
    await ctx.estados.gravarEstado(novo, mensagemDoCommit(n, estado?.estado, novo.estado, evento.tipo));
    ctx.log(`#${n}: ${estado?.estado ?? 'sem estado'} → ${novo.estado} (${evento.tipo}).`);
    if (r.efeitos.some((e) => e.tipo === 'disparar')) {
      const sessao = await disparar(ctx, n);
      if (sessao) await ctx.estados.gravarEstado({ ...novo, sessao }, `piloto: #${n} sessão da etapa ${novo.etapa}`);
    }
  }
  if (seguinte) await aplicar(ctx, n, seguinte);
}

/** Um item que falha não derruba os outros da rodada: o erro é guardado e o job falha no fim, com todos eles. */
async function isolar(ctx, rotulo, fn) {
  try { await fn(); } catch (erro) { ctx.erros.push(`${rotulo}: ${erro.message}`); ctx.log(`::error::${rotulo}: ${erro.message}`); }
}

/**
 * O PR da etapa parado só pelo `Revisar: sim`, com a issue em revisão dele: um comentário novo na issue, com a menção ao
 * dono e o link do PR, uma vez por PR (o marcador `marcadorDaRevisao` nos comentários). Outra avaliação do mesmo PR (o
 * CI de outro push, outro parecer, o vigia de hora em hora) acha o marcador e não escreve de novo.
 */
async function avisarRevisao(ctx, avaliado, estado) {
  if (!avaliado.portao.revisar || avaliado.pr.state !== 'open') return;
  if (estado?.estado !== 'em_revisao' || estado.pr !== avaliado.numero) return;
  const marcador = marcadorDaRevisao(avaliado.etapa, avaliado.numero);
  // O aviso que falha não segura o resto (o vigia ainda entrega o evento da issue): fica o aviso no log, e a próxima
  // avaliação, sem o marcador, tenta de novo.
  try {
    const comentarios = await ctx.gh.lista(`/issues/${avaliado.issue}/comments`);
    if (comentarios.some((c) => (c.body ?? '').includes(marcador))) return;
    await falar(ctx).post(`/issues/${avaliado.issue}/comments`, { body: textoDaRevisao({ etapa: avaliado.etapa, pr: avaliado.numero, dono: donoDoRepositorio(ctx.repo) }) });
    ctx.log(`#${avaliado.issue}: PR #${avaliado.numero} espera a revisão do dono (Revisar: sim); aviso escrito.`);
  } catch (erro) {
    ctx.log(`::warning::#${avaliado.issue}: não avisei a revisão do PR #${avaliado.numero}: ${erro.message}`);
  }
}

/** O CI terminou num PR ou saiu um parecer: se o PR de etapa passa no portão, a issue recebe o `aprovado`. */
async function avaliarEAprovar(ctx, numero) {
  const avaliado = await avaliarPr(ctx, numero);
  if (avaliado.pr.state !== 'open') return;
  if (avaliado.portao.revisar) await avisarRevisao(ctx, avaliado, await ctx.estados.lerEstado(avaliado.issue));
  if (!avaliado.portao.merge) { ctx.log(`PR #${numero}: sem merge (${avaliado.portao.motivo}).`); return; }
  await aplicar(ctx, avaliado.issue, { tipo: 'aprovado', numero, sha: avaliado.pr.head.sha });
}

/** O vigia: cada issue com estado recebe o evento do `eventoDoVigia` (o relógio, ou o que se perdeu na fila). */
async function rodarVigia(ctx) {
  const numeros = await ctx.estados.listar();
  for (const n of numeros) {
    await isolar(ctx, `#${n}`, async () => {
      const estado = await ctx.estados.lerEstado(n);
      if (!estado || estado.estado === 'concluida') return;
      const issue = await ctx.gh.get(`/issues/${n}`);
      let pr = null, avaliado = null;
      if (estado.estado === 'em_revisao' && estado.pr) {
        const lido = await ctx.gh.get(`/pulls/${estado.pr}`);
        pr = { ...lido, etapa: etapaDoPr(lido.body) };
        if (lido.state === 'open') avaliado = await avaliarPr(ctx, estado.pr);
        if (avaliado) await avisarRevisao(ctx, avaliado, estado);
      }
      const planoNaMain = estado.estado === 'aguardando_plano' && !!planoDaIssue(await ctx.planos(), n);
      const evento = eventoDoVigia({ estado, aberta: issue.state === 'open', planoNaMain, pr, avaliado, agora: ctx.agora });
      if (!evento) return;
      if (avaliado && !avaliado.portao.merge) ctx.log(`PR #${avaliado.numero}: sem merge (${avaliado.portao.motivo}).`);
      ctx.log(`Vigia: #${n}: ${estado.estado}, ${evento.tipo}.`);
      await aplicar(ctx, n, evento);
    });
  }
}

/** Trata um evento do GitHub Actions. `fetch`, `ambiente`, `agora` e `log` entram por parâmetro para testar sem rede. */
export async function executar({ nome, evento, ambiente, fetch, agora = new Date(), log = console.log }) {
  const repo = ambiente.GITHUB_REPOSITORY;
  const gh = clienteGitHub({ fetch, token: ambiente.GITHUB_TOKEN, repo });
  // O App fala na issue e abre o PR final; o merge na entrega, o [x] e o estado ficam com o GITHUB_TOKEN (ADR-0049).
  const temApp = !!ambiente.PILOTO_APP_TOKEN;
  const app = temApp ? clienteGitHub({ fetch, token: ambiente.PILOTO_APP_TOKEN, repo }) : gh;
  let planos, abertos;
  const fechados = new Map();
  const ctx = {
    gh, app, temApp, fetch, repo, ambiente, agora, log, erros: [], estados: armazemDoEstado(gh),
    planos: () => (planos ??= planosDa(gh, 'main')),
    abertos: () => (abertos ??= gh.lista('/pulls?state=open')),
    /** Os PRs fechados com base na entrega (os de etapa mergeados), lidos uma vez por execução. */
    fechados: (entrega) => {
      if (!fechados.has(entrega)) fechados.set(entrega, gh.lista(`/pulls?state=closed&base=${encodeURIComponent(entrega)}`));
      return fechados.get(entrega);
    },
  };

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
      for (const numero of numeros) await isolar(ctx, `PR #${numero}`, () => avaliarEAprovar(ctx, numero));
      return;
    }
    case 'issue_comment': {
      if (evento.issue?.pull_request && /conferir-contrato:/.test(evento.comment?.body ?? '')) return avaliarEAprovar(ctx, evento.issue.number);
      if (!comentarioDeComando(evento.issue, evento.comment)) return;
      const comando = lerComando(evento.comment.body);
      if (!comando) return;
      log(`#${evento.issue.number}: comando ${comando.tipo} de ${evento.comment.user?.login ?? 'OWNER'}.`);
      return aplicar(ctx, evento.issue.number, { ...comando, comentario: evento.comment.id });
    }
    case 'pull_request': {
      const pr = evento.pull_request;
      if (evento.action !== 'closed' || !pr?.merged || !pr.base?.ref?.startsWith('entrega/')) return;
      const n = issueDoPr(pr.body), k = etapaDoPr(pr.body);
      if (!n || !k) { log(`PR #${pr.number}: sem a issue ou o marcador da etapa.`); return; }
      return aplicar(ctx, n, { tipo: 'mergeada', numero: pr.number, etapa: k });
    }
    case 'issues':
      if (evento.action === 'closed' && evento.issue?.number) return aplicar(ctx, evento.issue.number, { tipo: 'fechada' });
      return;
    case 'workflow_dispatch': {
      const n = Number(evento.inputs?.issue) || null;
      return n ? aplicar(ctx, n, { tipo: 'iniciar' }) : rodarVigia(ctx);
    }
    case 'repository_dispatch': {
      if (evento.action !== TIPO_DO_DESPACHO) { log(`repository_dispatch ${evento.action} ignorado.`); return; }
      const n = inteiroPositivo(evento.client_payload?.issue);
      const r = eventoDaSessao(evento.client_payload, n ? await ctx.estados.lerEstado(n) : null);
      if (r.aviso) { log(`::warning::${r.aviso}.`); return; }
      return aplicar(ctx, n, r.evento);
    }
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
