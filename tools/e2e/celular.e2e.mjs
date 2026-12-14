// A casca do celular (#627, docs/plan/celular.md, etapa 3): em 390px, sem barra lateral; o topo com o seletor de mês
// e o olho, e as abas Mês, Revisar e Explorar embaixo. O voltar do Android fecha o painel antes de sair da tela.
import assert from 'node:assert/strict';

import AxeBuilder from '@axe-core/playwright';

import { abrir, api, jornadas, mesFechado } from './suporte.mjs';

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
