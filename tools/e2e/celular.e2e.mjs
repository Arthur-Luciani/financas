// A casca do celular (#627, docs/plan/celular.md, etapa 3): em 390px, sem barra lateral; o topo com o seletor de mês
// e o olho, e as abas Mês, Revisar e Explorar embaixo. O voltar do Android fecha o painel antes de sair da tela.
import assert from 'node:assert/strict';

import AxeBuilder from '@axe-core/playwright';

import { jornadasDosAtalhos } from './atalhos-do-mes.mjs';
import { abrir, api, jornadas, mesFechado, texto } from './suporte.mjs';

const jornada = jornadas({ celular: true });

const aba = (page, nome) => page.locator('app-tab-bar a.tab', { hasText: nome });

/** Abre a primeira transação do Mês: a categoria e, se ela tem subcategorias, a primeira delas. */
async function abrirTransacao(page) {
  const transacao = page.locator('button.tx').first();
  if (!(await transacao.isVisible())) {
    if ((await page.locator('.bar-row.open').count()) === 0) await page.locator('.bar-btn').first().tap();
    const parte = page.locator('.part-btn').first();
    if (await parte.waitFor({ timeout: 2_000 }).then(() => true, () => false)) {
      if ((await parte.getAttribute('aria-expanded')) !== 'true') await parte.tap();
    }
  }
  await transacao.tap();
}

jornada('no celular, o app abre no Mês, sem a barra lateral, com o topo e as três abas', async ({ page }) => {
  await abrir(page, '/');
  assert.match(new URL(page.url()).pathname, /^\/mes/, 'a página inicial do celular é o Mês');
  assert.equal(await page.locator('aside.sidebar').count(), 0);
  assert.ok(await page.locator('app-top-bar app-privacy-toggle').isVisible(), 'o olho no topo');
  assert.ok(await page.locator('app-top-bar app-month-switcher .switcher').isVisible(), 'o seletor de mês no topo');
  assert.equal(await page.locator('main.content app-page-header app-month-switcher').isVisible(), false, 'sem o seletor repetido');
  assert.deepEqual(await page.locator('app-tab-bar a.tab .label').allInnerTexts(), ['Mês', 'Revisar', 'Explorar']);
  assert.equal(await aba(page, 'Mês').getAttribute('aria-current'), 'page');
  // alvos de 44px e nada passando da largura
  for (const alvo of await page.locator('app-tab-bar a.tab, app-top-bar button').all()) {
    const caixa = await alvo.boundingBox();
    if (caixa) assert.ok(caixa.height >= 44 && caixa.width >= 44, `alvo pequeno: ${await alvo.innerText()} ${JSON.stringify(caixa)}`);
  }
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura');
});

jornada('as três abas levam às três telas', async ({ page }) => {
  await abrir(page, `/mes/${await mesFechado()}`);

  await aba(page, 'Explorar').tap();
  await page.waitForURL('**/explorar');
  await page.getByRole('heading', { name: 'Explorar' }).waitFor();
  assert.equal(await aba(page, 'Explorar').getAttribute('aria-current'), 'page');
  await page.getByRole('link', { name: 'Transações' }).waitFor();
  await page.getByRole('link', { name: 'Sistema' }).waitFor();

  await aba(page, 'Mês').tap();
  await page.waitForURL(/\/mes/);
  await page.getByText('Gasto do dia a dia', { exact: true }).waitFor();

  await aba(page, 'Explorar').tap();
  await page.waitForURL('**/explorar');
  await aba(page, 'Revisar').tap();
  await page.waitForURL(/\/revisar/);
  await page.locator('app-review-page, .topbar').first().waitFor();
});

jornada('o número do Revisar é o total de pendências do /api/overview', async ({ page }) => {
  const total = (await api('/overview')).toReview.reduce((soma, r) => soma + r.count, 0);
  await abrir(page, '/mes');
  const numero = aba(page, 'Revisar').locator('.count');
  if (total === 0) {
    assert.equal(await numero.count(), 0, 'sem pendências, sem número');
  } else {
    assert.equal((await numero.innerText()).trim(), String(total));
  }
});

jornada('abrir uma transação e dar "voltar" fecha o painel sem sair do Mês', async ({ page }) => {
  const periodo = await mesFechado();
  await abrir(page, `/mes/${periodo}`);
  await abrirTransacao(page);
  const painel = page.locator('[aria-label="Corrigir transação"]');
  await painel.waitFor();

  await page.evaluate(() => history.back());
  await painel.waitFor({ state: 'detached' });
  assert.equal(new URL(page.url()).pathname, `/mes/${periodo}`, 'continua no Mês');

  // fechar pelo × tira a entrada do voltar: o histórico volta à do Mês, sem passo vazio
  await abrirTransacao(page);
  await painel.waitFor();
  await painel.getByRole('button', { name: 'Fechar' }).first().tap();
  await painel.waitFor({ state: 'detached' });
  await page.waitForFunction(() => history.state?.cofreCamada === undefined);
  assert.equal(new URL(page.url()).pathname, `/mes/${periodo}`);
});

jornada('a casca do celular não tem violação grave de acessibilidade', async ({ page }) => {
  await abrir(page, `/mes/${await mesFechado()}`);
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).include('app-top-bar').include('app-tab-bar').analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);
});

jornada('o Explorar provisório não tem violação grave de acessibilidade', async ({ page }) => {
  await abrir(page, '/explorar');
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);
});

// A folha de correção (#627, etapa 4): no celular, o painel da transação sobe de baixo com "Para onde foi?" no topo.

const folha = (page) => page.locator('app-side-panel.sheet[aria-label="Corrigir transação"]');

/** Um mês com pendentes que têm palpite na revisão (a mesma heurística da folha). */
async function mesComPalpite() {
  for (const { period } of (await api('/overview')).toReview) {
    const fila = (await api(`/review?month=${period}`)).pending;
    if (fila.some((item) => item.guesses.length > 0)) return period;
  }
  return null;
}

/** Abre as pendentes do mês (a barra sem categoria) e devolve as linhas delas. */
async function pendentesDoMes(page, periodo) {
  await abrir(page, `/mes/${periodo}`);
  const barra = page.locator('.bar-btn:has(.bar-name.uncategorized)');
  await barra.tap();
  const linhas = page.locator('.bar-row.open button.tx');
  await linhas.first().waitFor();
  return linhas;
}

/** Toca nas pendentes até a folha de uma ter palpite; devolve o id dela. */
async function abrirPendenteComPalpite(page, linhas) {
  const total = await linhas.count();
  for (let i = 0; i < total; i++) {
    const palpites = page.waitForResponse((r) => /\/api\/transactions\/\d+\/guesses$/.test(r.url()));
    await linhas.nth(i).tap();
    const resposta = await palpites;
    await page.locator('.where').waitFor();
    if ((await resposta.json()).length > 0) {
      await page.locator('.where .guess:not(.other)').first().waitFor();
      return Number(new URL(resposta.url()).pathname.split('/').at(-2));
    }
    await folha(page).getByRole('button', { name: 'Fechar' }).tap();
    await folha(page).waitFor({ state: 'detached' });
  }
  throw new Error('nenhuma pendente do mês com palpite');
}

jornada('na folha, tocar no primeiro palpite classifica: o Mês atualiza e a pendência sai do contador', async ({ page }) => {
  const periodo = await mesComPalpite();
  assert.ok(periodo, 'a demonstração tem pendente com palpite');
  const antes = (await api('/overview')).toReview.reduce((soma, r) => soma + r.count, 0);
  const linhas = await pendentesDoMes(page, periodo);
  const id = await abrirPendenteComPalpite(page, linhas);
  assert.ok(await folha(page).isVisible());
  assert.equal(await page.locator('.where-title').innerText(), 'Para onde foi?');
  const botoes = page.locator('.where .guess:not(.other)');
  assert.ok((await botoes.count()) <= 3, 'até 3 palpites');
  const categoria = texto(await botoes.first().locator('.guess-label').innerText());
  for (const alvo of await page.locator('.where .guess').all()) {
    const caixa = await alvo.boundingBox();
    assert.ok(caixa.height >= 44, `alvo pequeno: ${await alvo.innerText()}`);
  }
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura');

  const salvo = page.waitForResponse((r) => r.url().endsWith(`/api/transactions/${id}/correction`) && r.request().method() === 'POST');
  await botoes.first().tap();
  assert.ok((await salvo).ok());
  await folha(page).waitFor({ state: 'detached' });
  const aviso = page.locator('app-toast .toast');
  await aviso.waitFor();
  assert.ok((await aviso.innerText()).includes(categoria.split(' › ').at(-1)), 'o aviso diz a categoria');
  assert.equal((await api(`/transactions/${id}`)).pending, false, 'a transação saiu da fila');
  const contador = aba(page, 'Revisar').locator('.count');
  await page.waitForFunction(
    ([seletor, esperado]) => (document.querySelector(seletor)?.textContent?.trim() ?? '0') === String(esperado),
    ['app-tab-bar a.tab[href="/revisar"] .count', antes - 1],
  );
  if (antes - 1 > 0) assert.equal((await contador.innerText()).trim(), String(antes - 1));

  // o Desfazer do aviso devolve a pendente (e a demonstração fica como estava para as outras jornadas)
  await aviso.getByRole('button', { name: 'Desfazer' }).tap();
  await page.waitForFunction(async (tx) => (await (await fetch(`/api/transactions/${tx}`)).json()).pending, id);
});

jornada('o voltar fecha a folha da categoria e depois a folha, sem sair do Mês', async ({ page }) => {
  const periodo = await mesComPalpite();
  const linhas = await pendentesDoMes(page, periodo);
  await linhas.first().tap();
  await folha(page).waitFor();
  await page.locator('.where .guess.other').tap();
  const categorias = page.locator('app-dialog[role="presentation"]', { has: page.locator('app-category-picker.sheet') });
  await categorias.waitFor();
  await categorias.locator('.sheet-body .row').first().waitFor(); // a lista à vista, sem abrir nada

  await page.evaluate(() => history.back());
  await categorias.waitFor({ state: 'detached' });
  assert.ok(await folha(page).isVisible(), 'a folha continua');

  await page.evaluate(() => history.back());
  await folha(page).waitFor({ state: 'detached' });
  assert.equal(new URL(page.url()).pathname, `/mes/${periodo}`, 'continua no Mês');
});

jornada('a folha aberta não tem violação grave de acessibilidade', async ({ page }) => {
  const linhas = await pendentesDoMes(page, await mesComPalpite());
  await linhas.first().tap();
  await folha(page).waitFor();
  await page.locator('.where').waitFor();
  await page.waitForLoadState('networkidle');
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).include('app-side-panel').analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);
});

jornadasDosAtalhos(jornada, { largura: '390px', toque: true });
