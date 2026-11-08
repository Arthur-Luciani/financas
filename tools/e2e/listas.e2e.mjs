// Listas em colunas (#476, ADR-0047, item 7): as colunas seguem a largura da lista, não a da janela. O painel aberto
// encolhe a lista como o celular; o cabeçalho de colunas acompanha a linha e some na lista estreita.
import assert from 'node:assert/strict';

import { abrir, jornadas, mesFechado } from './suporte.mjs';

const jornada = jornadas();

/** Quantas colunas a grade do elemento tem agora. */
const colunas = (locator) => locator.evaluate((el) => getComputedStyle(el).gridTemplateColumns.split(' ').filter(Boolean).length);

/** Quantos títulos do cabeçalho de colunas estão à vista. */
const titulos = (page) =>
  page.evaluate(() => [...document.querySelectorAll('.list app-column-head span')].filter((s) => s.getBoundingClientRect().width > 0).length);

const cabecalhoVisivel = (page) => page.locator('.list app-column-head').first().isVisible();

/** Espera o painel lateral assentar e o conteúdo recuar. */
async function painelAberto(page, painel) {
  await painel.waitFor();
  await page.waitForFunction(() => parseFloat(getComputedStyle(document.querySelector('main.content')).paddingRight) > 300);
  await page.waitForTimeout(500);
}

jornada('O que o Cofre aprendeu: com o painel aberto, a coluna de transações sai da linha e do cabeçalho; no celular, o cabeçalho some', async ({ page }) => {
  await abrir(page, '/aprendido');
  const linha = page.locator('.page > .card > .list-row').nth(1);
  assert.equal(await colunas(linha), 4, 'larga: favorecido, vai para, transações e total');
  assert.equal(await titulos(page), 4);
  assert.ok(await linha.locator('.count-tx').isVisible());

  await linha.click();
  await painelAberto(page, page.locator('app-side-panel.payee-panel'));
  assert.equal(await colunas(linha), 3, 'com o painel, a lista é média');
  assert.equal(await titulos(page), 3, 'o cabeçalho acompanha a linha');
  assert.equal(await linha.locator('.count-tx').isVisible(), false);

  await page.keyboard.press('Escape');
  await page.setViewportSize({ width: 412, height: 860 });
  await page.waitForTimeout(300);
  assert.equal(await colunas(linha), 2, 'no celular, o nome e o total');
  assert.equal(await cabecalhoVisivel(page), false);
});

jornada('Transações: numa janela de 1100px, o painel aberto leva a lista à forma do celular, sem esperar a janela encolher', async ({ page }) => {
  await page.setViewportSize({ width: 1100, height: 860 });
  await abrir(page, `/transacoes/${await mesFechado()}`);
  const linha = page.locator('.list-row.row').first();
  assert.equal(await colunas(linha), 4, 'sem painel: data, descrição, categoria e valor');
  assert.ok(await cabecalhoVisivel(page));
  assert.ok(await linha.locator('.pill').isVisible());

  await linha.click();
  await painelAberto(page, page.locator('[aria-label="Corrigir transação"]'));
  assert.equal(await colunas(linha), 3, 'com o painel, a lista é estreita: sai a categoria');
  assert.equal(await linha.locator('.pill').isVisible(), false);
  assert.equal(await cabecalhoVisivel(page), false);
  const largura = await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth);
  assert.ok(largura, 'nada passa da largura da janela');
});

jornada('Sistema no celular (360px): o rótulo fica em cima do campo, pela largura da página', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 });
  await abrir(page, '/sistema');
  const campos = page.locator('form.fields').first();
  await campos.waitFor();
  assert.equal(await colunas(campos), 1);
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura da janela');
});
