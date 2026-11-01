// O painel lateral (ADR-0027, item 2): o favorecido de O que o Cofre aprendeu abre nele, como a transação; o conteúdo
// encolhe e volta com transição, no ritmo do painel (#392). Com um diálogo modal aberto, a página de baixo não rola (#393).
import assert from 'node:assert/strict';

import { abrir, api, jornadas, mesFechado, texto } from './suporte.mjs';

const jornada = jornadas();

/** O recuo à direita do conteúdo, em px. */
const recuo = (page) => page.evaluate(() => parseFloat(getComputedStyle(document.querySelector('main.content')).paddingRight));

jornada('o favorecido abre no painel lateral; o conteúdo encolhe com transição e volta ao fechar', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.name === 'Mercado Girassol');
  await abrir(page, '/aprendido');
  const linhas = await page.locator('.page > .card > .list-row').count();
  const antes = await recuo(page);
  assert.match(
    await page.evaluate(() => getComputedStyle(document.querySelector('main.content')).transitionProperty),
    /padding-right/,
    'o recuo do conteúdo tem transição',
  );

  await page.locator('.list-row', { hasText: favorecido.name }).first().click();
  const painel = page.locator(`app-side-panel[aria-label="Favorecido ${favorecido.name}"]`);
  await painel.waitFor();
  assert.equal(texto(await painel.locator('h2').innerText()), favorecido.name);
  assert.equal(await page.locator('.page > .card > .list-row').count(), linhas, 'a lista não muda: o detalhe fica no painel');
  assert.ok(await page.locator('.list-row.active', { hasText: favorecido.name }).isVisible(), 'a linha aberta fica marcada');
  await page.waitForFunction((x) => parseFloat(getComputedStyle(document.querySelector('main.content')).paddingRight) >= x + 400, antes);

  await page.keyboard.press('Escape');
  await painel.waitFor({ state: 'detached' });
  await page.waitForFunction((x) => parseFloat(getComputedStyle(document.querySelector('main.content')).paddingRight) === x, antes);
});

jornada('com o diálogo de regra aberto, a página de baixo não rola; ao fechar, volta a rolar', async ({ page }) => {
  // um mês fechado (o atual pode ter só a abertura) e um gasto no débito, que sempre aceita regra
  await abrir(page, `/transacoes/${await mesFechado()}`);
  await page.locator('.list-row', { hasText: 'Débito' }).first().click();
  const painel = page.locator('[aria-label="Corrigir transação"]');
  await painel.getByRole('button', { name: /regra/i }).first().click();
  const dialogo = page.getByRole('dialog');
  await dialogo.waitFor();

  const antes = await page.evaluate(() => window.scrollY);
  await page.mouse.move(200, 400);
  await page.mouse.wheel(0, 800);
  await page.waitForTimeout(300);
  assert.equal(await page.evaluate(() => window.scrollY), antes, 'a página atrás do véu ficou parada');
  assert.equal(await page.evaluate(() => getComputedStyle(document.documentElement).overflowY), 'hidden');

  await page.keyboard.press('Escape');
  await dialogo.waitFor({ state: 'detached' });
  assert.notEqual(await page.evaluate(() => getComputedStyle(document.documentElement).overflowY), 'hidden', 'sem diálogo, a página rola');
});
