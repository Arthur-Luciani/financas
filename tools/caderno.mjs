#!/usr/bin/env node
// O caderno do piloto-simulator (ADR-0051, item 5; plano docs/plan/piloto-ensina.md, etapa 1): monta a página do mapa
// ou do debrief a partir de um modelo fixo e mede se o texto caiu na pauta.
//
//   node tools/caderno.mjs montar <modelo> <conteudo.html> <prova.json>   # a página no stdout
//   node tools/caderno.mjs medir <pagina.html> [--fotos <pasta>]           # linhas fora da pauta em 1440×900 e 390×844
//
// <modelo> é `mapa`, `debrief` ou o caminho de um .html. O modelo tem dois pontos de encaixe: o comentário
// `<!-- conteudo -->` e o JSON de `<script type="application/json" id="prova">`; o resto (CSS e scripts) sai igual.
// O `medir` abre a página no Chromium do Playwright de tools/ (npm ci --prefix tools) e, com --fotos, salva um print de
// cada viewport e o legendas.json que o `node tools/comprovar-pr.mjs publicar <PR> --saida <pasta>` publica.

import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { basename, dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const RAIZ = resolve(dirname(fileURLToPath(import.meta.url)), '..');
export const PASTA_MODELOS = join(RAIZ, '.claude', 'skills', 'piloto-simulator', 'modelos');
export const PONTO_CONTEUDO = '<!-- conteudo -->';
const PONTO_PROVA = /(<script type="application\/json" id="prova">)([\s\S]*?)(<\/script>)/;
export const MAXIMO_DE_QUESTOES = 5;
export const VIEWPORTS = [
  { nome: 'pc', rotulo: '1440×900', width: 1440, height: 900 },
  { nome: 'celular', rotulo: '390×844', width: 390, height: 844 },
];

const falha = (mensagem) => Object.assign(new Error(mensagem), { amigavel: true });

// ---------- montar ----------

/** Os problemas do JSON da prova; vazio quando ele serve. */
export function problemasDaProva(prova) {
  if (!prova || typeof prova !== 'object' || Array.isArray(prova)) return ['a prova não é um objeto JSON'];
  const problemas = [];
  if (typeof prova.id !== 'string' || !prova.id.trim()) problemas.push('a prova não tem `id`');
  if (typeof prova.commit !== 'string' || !prova.commit.trim()) problemas.push('a prova não tem `commit`');
  if (!Array.isArray(prova.questoes) || prova.questoes.length === 0) return [...problemas, 'a prova não tem `questoes`'];
  if (prova.questoes.length > MAXIMO_DE_QUESTOES) {
    problemas.push(`a prova tem ${prova.questoes.length} questões; o máximo é ${MAXIMO_DE_QUESTOES}`);
  }
  const ids = new Set();
  prova.questoes.forEach((q, i) => {
    const nome = typeof q?.id === 'string' && q.id ? `a questão "${q.id}"` : `a questão ${i + 1}`;
    if (typeof q?.id !== 'string' || !/^[a-z0-9-]+$/.test(q.id)) problemas.push(`${nome} não tem \`id\` (minúsculas, números e hífens)`);
    else if (ids.has(q.id)) problemas.push(`${nome} se repete`);
    else ids.add(q.id);
    for (const campo of ['resumo', 'enunciado', 'explicacao']) {
      if (typeof q?.[campo] !== 'string' || !q[campo].trim()) problemas.push(`${nome} não tem \`${campo}\``);
    }
    const opcoes = Array.isArray(q?.opcoes) ? q.opcoes : [];
    if (opcoes.length < 2) problemas.push(`${nome} tem menos de duas \`opcoes\``);
    if (opcoes.some((o) => typeof o?.id !== 'string' || !/^[a-z0-9]+$/.test(o.id) || typeof o?.texto !== 'string' || !o.texto)) {
      problemas.push(`${nome} tem opção sem \`id\` (minúsculas e números) ou sem \`texto\``);
    }
    if (new Set(opcoes.map((o) => o?.id)).size !== opcoes.length) problemas.push(`${nome} repete o \`id\` de uma opção`);
    if (typeof q?.explicacao === 'string' && !explicacaoSimples(q.explicacao)) {
      problemas.push(`${nome} tem na \`explicacao\` outra marcação além de ${TAGS_DA_EXPLICACAO.join(', ')}, sem atributos`);
    }
    if (!opcoes.some((o) => o?.id === q?.certa)) problemas.push(`${nome} não tem a \`certa\` entre as \`opcoes\``);
    if (!Array.isArray(q?.fontes) || q.fontes.length === 0 || q.fontes.some((f) => typeof f !== 'string' || !f.trim())) {
      problemas.push(`${nome} não tem \`fontes\``);
    }
  });
  return problemas;
}

/** As tags que a explicação de uma questão pode ter (ela entra na página como HTML), todas sem atributos. */
export const TAGS_DA_EXPLICACAO = ['p', 'b', 'strong', 'em', 'mark', 'code', 'br'];

function explicacaoSimples(html) {
  return [...html.matchAll(/<\/?([a-zA-Z0-9-]*)([^>]*)>/g)].every(([, tag, resto]) => TAGS_DA_EXPLICACAO.includes(tag.toLowerCase())
    && !resto.trim().replace(/^\/$/, '')) && !/<!--/.test(html);
}

/** O que o conteúdo não traz: o visual e o comportamento são do modelo. */
const PROIBIDO_NO_CONTEUDO = /<\/?(script|style|link|iframe|object|embed|img|meta|base|form)\b|\son[a-z]+\s*=|javascript:/i;

/** O JSON dentro de um <script>: `<` vira <, para nenhum texto fechar a tag. */
export function jsonNoScript(valor) {
  return JSON.stringify(valor, null, 2).replace(/</g, '\\u003c');
}

/** A página: o modelo com o conteúdo e a prova nos dois pontos de encaixe, e nada mais mudado. */
export function montar(modelo, conteudo, prova) {
  if (modelo.split(PONTO_CONTEUDO).length !== 2) throw falha(`O modelo precisa de um e só um ${PONTO_CONTEUDO}.`);
  if (!PONTO_PROVA.test(modelo)) throw falha('O modelo não tem o <script type="application/json" id="prova">.');
  if (conteudo.includes(PONTO_CONTEUDO)) throw falha(`O conteúdo não pode trazer o ${PONTO_CONTEUDO}.`);
  if (PROIBIDO_NO_CONTEUDO.test(conteudo)) {
    throw falha('O conteúdo não traz <script>, <style>, <link>, <img>, <iframe> nem atributo on…: o visual e a prova são do modelo.');
  }
  if (!/<title>[^<]+<\/title>/.test(conteudo)) throw falha('O conteúdo começa pelo <title> da página (o nome do artifact).');
  const problemas = problemasDaProva(prova);
  if (problemas.length) throw falha(`A prova não serve:\n- ${problemas.join('\n- ')}`);
  const [antes, depois] = modelo.split(PONTO_CONTEUDO);
  return (antes + conteudo.trim() + depois).replace(PONTO_PROVA, (_, abre, __, fecha) => abre + jsonNoScript(prova) + fecha);
}

export function caminhoDoModelo(modelo) {
  return /[\\/]|\.html$/.test(modelo) ? resolve(modelo) : join(PASTA_MODELOS, `${modelo}.html`);
}

// ---------- medir ----------

/**
 * As linhas de texto cujo pé não cai na pauta. `linhas` são as caixas de cada linha (`{ pe, tipo, ... }`, em px desde o
 * topo do documento); só `tipo: 'texto'` conta: caixa, post-it, desenho e controle ficam de fora. A pauta é a linha
 * de cada múltiplo de `pauta` px; a tolerância é de 1 px.
 */
export function linhasForaDaPauta(linhas, pauta, tolerancia = 1) {
  if (!(pauta > 0)) throw new Error('a altura da pauta tem de ser positiva');
  return linhas
    .filter((l) => l.tipo === 'texto')
    .map((l) => {
      const resto = ((l.pe % pauta) + pauta) % pauta;
      return { ...l, desvio: Math.round(Math.min(resto, pauta - resto) * 100) / 100 };
    })
    .filter((l) => l.desvio > tolerancia);
}

/**
 * Roda no navegador: as caixas das linhas de texto de cada bloco da folha. O pé de uma linha é o da entrelinha do
 * bloco em volta do texto na fonte do bloco (o centro do texto mais meia entrelinha), porque a caixa de linha cresce
 * para baixo com uma letra maior sem tirar o texto do lugar. A linha só com texto de outra fonte (o "Pergunta 1" em
 * letra de mão) mede pela grade do bloco: o pé da entrelinha em que o texto está.
 */
export function coletarLinhas() {
  const TIPOS = [
    ['svg', 'desenho'], ['.postit, .alerta-sei', 'postit'], ['.mao-caixa, .prints, pre, table, .tabela-wrap', 'caixa'],
    ['textarea, button, .bolinha, input', 'controle'],
  ];
  const tipoDe = (el) => (TIPOS.find(([seletor]) => el.closest(seletor)) || [null, 'texto'])[1];
  const pauta = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--linha')) || 30;
  const blocoDe = (no) => {
    let el = no.parentElement;
    while (el && getComputedStyle(el).display === 'inline') el = el.parentElement;
    return el;
  };
  const fonteDe = (el) => { const cs = getComputedStyle(el); return `${cs.fontFamily}|${cs.fontSize}`; };
  const porBloco = new Map();
  const andador = document.createTreeWalker(document.querySelector('.folha') || document.body, NodeFilter.SHOW_TEXT);
  for (let no = andador.nextNode(); no; no = andador.nextNode()) {
    if (!no.textContent.trim()) continue;
    const bloco = blocoDe(no);
    if (!bloco || !bloco.getClientRects().length) continue;
    if (!porBloco.has(bloco)) porBloco.set(bloco, []);
    porBloco.get(bloco).push(no);
  }
  const linhas = [];
  for (const [bloco, nos] of porBloco) {
    const cs = getComputedStyle(bloco);
    const px = (p) => parseFloat(cs[p]) || 0;
    const entrelinha = cs.lineHeight === 'normal' ? px('fontSize') * 1.2 : px('lineHeight');
    const caixa = bloco.getBoundingClientRect();
    const topo = caixa.top + window.scrollY + px('borderTopWidth') + px('paddingTop');
    const fonte = fonteDe(bloco);
    // cada pedaço de texto, linha a linha: o centro e se está na fonte do bloco
    const pedacos = [];
    for (const no of nos) {
      const propria = fonteDe(no.parentElement) === fonte;
      const faixa = document.createRange();
      faixa.selectNodeContents(no);
      for (const r of faixa.getClientRects()) {
        if (r.width > 0 && r.height > 0) pedacos.push({ centro: (r.top + r.bottom) / 2 + window.scrollY, propria });
      }
    }
    pedacos.sort((a, b) => a.centro - b.centro);
    const grupos = [];
    for (const p of pedacos) {
      const ultimo = grupos[grupos.length - 1];
      if (ultimo && p.centro - ultimo[0].centro < entrelinha / 2) ultimo.push(p); else grupos.push([p]);
    }
    const nome = bloco.tagName.toLowerCase() + (typeof bloco.className === 'string' && bloco.className.trim()
      ? '.' + bloco.className.trim().split(/\s+/).join('.') : '');
    const texto = bloco.textContent.trim().replace(/\s+/g, ' ').slice(0, 50);
    grupos.forEach((grupo, i) => {
      const proprios = grupo.filter((p) => p.propria);
      const pe = proprios.length
        ? proprios[0].centro + entrelinha / 2
        : topo + (Math.floor((grupo[0].centro - topo) / entrelinha) + 1) * entrelinha;
      linhas.push({ elemento: nome, texto, linha: i + 1, pe: Math.round(pe * 100) / 100, tipo: tipoDe(bloco) });
    });
  }
  // o document.fonts.check diz que sim para a fonte sem @font-face; conta só a face que carregou de fato
  const carregadas = new Set(Array.from(document.fonts).filter((f) => f.status === 'loaded').map((f) => f.family.replace(/["']/g, '')));
  const fontes = ['Caveat', 'Atkinson Hyperlegible', 'JetBrains Mono'].filter((f) => !carregadas.has(f));
  return { pauta, linhas, fontesQueFaltam: fontes };
}

/** Atrás de um proxy (sessão na nuvem), o Chromium usa o do ambiente para baixar as fontes, com usuário e senha à parte. */
export function opcoesDoProxy(ambiente) {
  const endereco = ambiente.HTTPS_PROXY || ambiente.https_proxy;
  if (!endereco) return {};
  let url;
  try {
    url = new URL(endereco);
  } catch {
    return {};
  }
  const proxy = { server: `${url.protocol}//${url.host}` };
  if (url.username) proxy.username = decodeURIComponent(url.username);
  if (url.password) proxy.password = decodeURIComponent(url.password);
  const excecoes = ambiente.NO_PROXY || ambiente.no_proxy;
  if (excecoes) proxy.bypass = excecoes;
  return { proxy };
}

async function abrirChromium() {
  let playwright;
  try {
    playwright = await import('playwright');
  } catch (erro) {
    throw falha(`Falta o Playwright (${erro.code ?? erro.message}). Rode: npm ci --prefix tools`);
  }
  try {
    return await playwright.chromium.launch(opcoesDoProxy(process.env));
  } catch (erro) {
    throw falha(`Não abri o Chromium do Playwright (${String(erro.message).split('\n')[0]}). Rode: npx --prefix tools playwright install chromium`);
  }
}

async function abrirPagina(navegador, pagina, vp, escala) {
  const contexto = await navegador.newContext({
    viewport: { width: vp.width, height: vp.height }, deviceScaleFactor: escala, ignoreHTTPSErrors: true,
  });
  const aba = await contexto.newPage();
  await aba.goto(pathToFileURL(resolve(pagina)).href, { waitUntil: 'load' });
  await aba.evaluate(async () => {
    await document.fonts.ready;
    if (window.encaixarNaPauta) window.encaixarNaPauta();
    await new Promise((ok) => requestAnimationFrame(() => requestAnimationFrame(ok)));
  });
  return aba;
}

/** Abre a página nos dois viewports e devolve, de cada um, as linhas fora da pauta; com `fotos`, salva os prints. */
export async function medir(pagina, { fotos = null } = {}) {
  if (!existsSync(pagina)) throw falha(`A página ${pagina} não existe.`);
  const navegador = await abrirChromium();
  const resultado = [];
  const legendas = [];
  try {
    for (const vp of VIEWPORTS) {
      // a medida é sempre em escala 1; o print, em escala 2, numa aba à parte
      const medida = await abrirPagina(navegador, pagina, vp, 1);
      const { pauta, linhas, fontesQueFaltam } = await medida.evaluate(coletarLinhas);
      await medida.context().close();
      const fora = linhasForaDaPauta(linhas, pauta);
      resultado.push({ viewport: vp.rotulo, linhas: linhas.filter((l) => l.tipo === 'texto').length, fora, fontesQueFaltam });
      if (fotos) {
        mkdirSync(fotos, { recursive: true });
        const arquivo = `${basename(pagina).replace(/\.html?$/, '')}-${vp.nome}.png`;
        const foto = await abrirPagina(navegador, pagina, vp, 2);
        await foto.screenshot({ path: join(fotos, arquivo), fullPage: true });
        await foto.context().close();
        legendas.push({ arquivo, legenda: `${basename(pagina)} em ${vp.rotulo}: ${fora.length} linha(s) fora da pauta` });
      }
    }
  } finally {
    await navegador.close();
  }
  if (fotos) writeFileSync(join(fotos, 'legendas.json'), JSON.stringify(legendas, null, 2));
  return resultado;
}

export function relatorio(resultado) {
  const linhas = [];
  for (const { viewport, linhas: total, fora, fontesQueFaltam } of resultado) {
    linhas.push(`${viewport}: ${fora.length} linha(s) fora da pauta, de ${total}`);
    if (fontesQueFaltam.length) linhas.push(`  fontes que não carregaram: ${fontesQueFaltam.join(', ')} (a medida vale para as de reserva)`);
    for (const l of fora) linhas.push(`  ${l.elemento}, linha ${l.linha} (pé em ${l.pe}px, ${l.desvio}px fora): ${l.texto}`);
  }
  return linhas.join('\n');
}

// ---------- linha de comando ----------

async function principal(argv) {
  const [comando, ...resto] = argv;
  if (comando === 'montar' && resto.length === 3) {
    const [modelo, conteudo, prova] = resto;
    let json;
    try {
      json = JSON.parse(readFileSync(prova, 'utf8'));
    } catch (erro) {
      throw falha(`Não li a prova ${prova}: ${erro.message}`);
    }
    process.stdout.write(montar(readFileSync(caminhoDoModelo(modelo), 'utf8'), readFileSync(conteudo, 'utf8'), json));
    return 0;
  }
  if (comando === 'medir' && (resto.length === 1 || (resto.length === 3 && resto[1] === '--fotos'))) {
    const resultado = await medir(resto[0], { fotos: resto[2] ?? null });
    console.log(relatorio(resultado));
    if (resto[2]) console.log(`Prints e legendas.json em ${resto[2]}.`);
    return resultado.some((r) => r.fora.length) ? 1 : 0;
  }
  console.error('Uso:\n  node tools/caderno.mjs montar <mapa|debrief|modelo.html> <conteudo.html> <prova.json>\n  node tools/caderno.mjs medir <pagina.html> [--fotos <pasta>]');
  return 2;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  principal(process.argv.slice(2)).then((codigo) => { process.exitCode = codigo; }, (erro) => {
    console.error(erro.amigavel ? erro.message : erro);
    process.exitCode = 1;
  });
}
