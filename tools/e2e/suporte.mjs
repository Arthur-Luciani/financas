// O que as jornadas ponta a ponta (#174) têm em comum: a demonstração que o rodar.mjs sobe (a mesma do
// comprovar-pr.mjs), um navegador por arquivo e uma página nova por jornada, com a API ao lado para conferir o que
// a tela mostra. As asserções comparam a tela com a API, nunca com valores fixos: a demonstração é datada em
// relação a hoje.

import { mkdirSync } from 'node:fs';
import { after, before, test } from 'node:test';
import { join } from 'node:path';

import { VIEWPORT_CELULAR, VIEWPORT_PC } from '../comprovar-pr.mjs';

export const BASE = new URL(process.env.E2E_BASE ?? 'http://127.0.0.1:7321').origin;
const SAIDA = process.env.E2E_SAIDA;

/** O texto como a tela o mostra: o Intl usa espaço sem quebra, o DOM o normaliza. */
export const texto = (valor) => String(valor).replace(/\s+/g, ' ').trim();

/** O sentido do dinheiro na pendente: o palpite só conta as da mesma direção. */
const sai = (item) => item.transaction.entries.some((e) => e.role === 'FACT' && e.amount < 0);

/**
 * Duas saídas pendentes do mesmo favorecido, de qualquer mês: a primeira, numa categoria de despesa, dá a base do
 * palpite da outra (o palpite só conta as da mesma direção).
 */
export function doMesmoFavorecido(fila) {
  const saidas = fila.filter((i) => i.payeeName && sai(i));
  for (const item of saidas) {
    const outra = saidas.find((i) => i !== item && i.payeeName === item.payeeName);
    if (outra) return [item, outra];
  }
  return [];
}

/** As pendentes da Revisão de todos os meses a revisar (a rota pede um mês: #558). */
export async function filaPendente() {
  const meses = (await api('/overview')).toReview.map((item) => item.period);
  const fila = [];
  for (const mes of meses) {
    fila.push(...(await api(`/review?month=${mes}`)).pending);
  }
  return fila;
}

/** Dinheiro como o Cofre mostra: `R$ 1.234,56`, `-R$ 70,54` com o sinal do sinal. */
export function brl(valor, { sinal = false } = {}) {
  const centavos = Math.round(valor * 100) / 100; // o sinal segue o que a tela mostra: -0,004 aparece como R$ 0,00
  const formato = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
  const absoluto = texto(formato.format(Math.abs(centavos)));
  if (centavos < 0) return `−${absoluto}`;
  return sinal && centavos > 0 ? `+${absoluto}` : absoluto;
}

export async function api(caminho, { metodo = 'GET', corpo } = {}) {
  // as listas de Favorecidos e de Regras vêm em página (#558, etapa 7): quem pede a lista sem filtro recebe os itens
  // das páginas todas, para as jornadas continuarem conferindo o conjunto
  if (metodo === 'GET' && (caminho === '/payees' || caminho === '/rules')) {
    const itens = [];
    for (let offset = 0; ; offset += 200) {
      const pagina = await api(`${caminho}?limit=200&offset=${offset}`);
      itens.push(...pagina.items);
      if (itens.length >= pagina.total || pagina.items.length === 0) return itens;
    }
  }
  const resposta = await fetch(`${BASE}/api${caminho}`, {
    method: metodo,
    headers: corpo === undefined ? {} : { 'content-type': 'application/json' },
    body: corpo === undefined ? undefined : JSON.stringify(corpo),
  });
  if (!resposta.ok) throw new Error(`${metodo} /api${caminho} → ${resposta.status}: ${await resposta.text()}`);
  const bruto = await resposta.text();
  return bruto ? JSON.parse(bruto) : null;
}

/** O último mês fechado com dado: ele não muda de um dia para o outro, ao contrário do corrente. */
export async function mesFechado() {
  return (await api('/overview')).months.at(-2).period;
}

/**
 * O navegador do arquivo: `jornada(nome, async ({ page }) => {})` abre uma página nova (pt-BR, 1440×900, sem rede
 * de fora) e, se a jornada falhar, guarda um print em E2E_SAIDA antes de relançar o erro. Com `{ celular: true }`, a
 * página é a de um celular (390×844, toque), como os prints do comprovar-pr.
 */
export function jornadas({ celular = false } = {}) {
  let playwright;
  let navegador;
  before(async () => {
    ({ chromium: playwright } = await import('playwright'));
    navegador = await playwright.launch();
  });
  after(async () => { await navegador?.close(); });

  return function jornada(nome, corpo) {
    test(nome, async () => {
      // o service worker do app instalável não vale nas jornadas (ADR-0023, item 1): cada uma fala direto com o jar
      const contexto = await navegador.newContext({
        viewport: celular ? VIEWPORT_CELULAR : VIEWPORT_PC,
        isMobile: celular,
        hasTouch: celular,
        locale: 'pt-BR',
        serviceWorkers: 'block',
      });
      // só a demonstração: nada de rede de fora (data: e blob: seguem, são da própria página)
      await contexto.route((url) => /^https?:$/.test(url.protocol) && url.origin !== BASE, (rota) => rota.abort());
      const page = await contexto.newPage();
      try {
        await corpo({ page });
      } catch (erro) {
        if (SAIDA) {
          mkdirSync(SAIDA, { recursive: true });
          await page.screenshot({ path: join(SAIDA, `${nome.replace(/[^\p{L}\p{N}]+/gu, '-')}.png`) }).catch(() => {});
        }
        throw erro;
      } finally {
        await contexto.close();
      }
    });
  };
}

/** Abre uma rota e espera a tela assentar (rede quieta, esqueleto de carregamento fora). */
export async function abrir(page, rota) {
  await page.goto(`${BASE}${rota}`);
  await page.waitForLoadState('networkidle');
  await page.locator('app-skeleton').first().waitFor({ state: 'detached', timeout: 10_000 }).catch(() => {});
}

/**
 * Digita na busca do seletor de categoria e espera a resposta do servidor (#558, etapa 8): a busca espera o digitar
 * parar e pergunta ao back, e o ↵ ou o clique só valem depois que a lista chegou.
 */
export async function buscarCategoria(page, busca, texto) {
  const resposta = page.waitForResponse((r) => r.url().includes('/api/accounts/options/search') && r.ok());
  await busca.fill(texto);
  await resposta;
  await page.getByText('Buscando…').waitFor({ state: 'detached' });
}
