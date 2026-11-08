// Listas em colunas (#476, ADR-0047, item 7): as colunas seguem a largura da lista, não a da janela. O painel aberto
// encolhe a lista como o celular; o cabeçalho de colunas acompanha a linha e some na lista estreita.
import assert from 'node:assert/strict';

import { abrir, api, jornadas, mesFechado } from './suporte.mjs';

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

/** A largura que o nome e as etiquetas da linha ocupam à vista (o nome é o primeiro filho da descrição). */
const larguras = (linha, descricao) =>
  linha.locator(descricao).evaluate((el) => ({
    nome: el.firstElementChild.getBoundingClientRect().width,
    etiquetas: [...el.querySelectorAll('app-tag')].map((t) => t.getBoundingClientRect().width),
  }));

/** Confere que o nome aparece e que as etiquetas cederam, sem sumir. */
function nomeAparece({ nome, etiquetas }, onde) {
  assert.equal(etiquetas.length, 2, `${onde}: a linha tem a anotação e "fora da rotina"`);
  assert.ok(nome >= 40, `${onde}: o nome aparece (${nome}px), as etiquetas é que cedem`);
  for (const largura of etiquetas) assert.ok(largura >= 24, `${onde}: a etiqueta mostra ao menos o começo (${largura}px)`);
}

jornada('Transações e Mês na coluna estreita: com anotação e "fora da rotina", o nome aparece e as etiquetas cedem (#493)', async ({ page }) => {
  const mes = await mesFechado();
  await page.setViewportSize({ width: 360, height: 800 });
  await abrir(page, `/transacoes/${mes}`);
  await page.getByRole('searchbox', { name: /Buscar nome/ }).fill('Dividido com a Bia');
  const linha = page.locator('.list-row.row', { hasText: 'Dividido com a Bia' });
  await linha.waitFor();
  nomeAparece(await larguras(linha, '.desc'), 'Transações a 360px');

  await page.setViewportSize({ width: 1100, height: 860 });
  await linha.click();
  await painelAberto(page, page.locator('[aria-label="Corrigir transação"]'));
  nomeAparece(await larguras(linha, '.desc'), 'Transações a 1100px com o painel');

  await page.setViewportSize({ width: 360, height: 800 });
  // no Mês, a transação aparece com o fora da rotina, em "Sem categoria": a demonstração a deixa assim (SeedDemoUseCase)
  const noGrupo = (await api(`/month/${mes}`)).spending
    .filter((s) => s.accountId === null)
    .flatMap((s) => s.parts.flatMap((p) => p.lines))
    .find((l) => l.note === 'Dividido com a Bia');
  assert.ok(noGrupo?.extraordinary, 'a demonstração mudou: a transação com a anotação não está mais sem categoria e fora da rotina');
  await abrir(page, `/mes/${mes}`);
  await page.getByRole('button', { name: 'Com fora da rotina' }).click();
  await page.locator('[aria-expanded]', { hasText: 'Sem categoria' }).click();
  const noMes = page.locator('.tx-desc', { hasText: 'Dividido com a Bia' });
  await noMes.waitFor();
  nomeAparece(await larguras(noMes.locator('..'), '.tx-desc'), 'Mês a 360px');
});

/** A tira de meses cabe na página: as bordas dela ficam dentro das da página. */
async function seletorCabe(page, onde) {
  const { tira, pagina } = await page.evaluate(() => {
    const caixa = (el) => {
      const r = el.getBoundingClientRect();
      return { esquerda: r.left, direita: r.right };
    };
    return { tira: caixa(document.querySelector('app-month-switcher .switcher')), pagina: caixa(document.querySelector('.page')) };
  });
  assert.ok(
    tira.esquerda >= pagina.esquerda - 0.5 && tira.direita <= pagina.direita + 0.5,
    `${onde}: o seletor de mês (${Math.round(tira.esquerda)}–${Math.round(tira.direita)}) passa da página (${Math.round(pagina.esquerda)}–${Math.round(pagina.direita)})`,
  );
}

jornada('o seletor de mês cabe na página: no celular e a 1100px com o painel aberto, em Transações e no Mês (#492)', async ({ page }) => {
  const mes = await mesFechado();
  for (const rota of [`/transacoes/${mes}`, `/mes/${mes}`]) {
    await page.setViewportSize({ width: 360, height: 800 });
    await abrir(page, rota);
    await page.waitForTimeout(300);
    await seletorCabe(page, `${rota} a 360px`);

    await page.setViewportSize({ width: 1100, height: 860 });
    await page.waitForTimeout(300);
    await seletorCabe(page, `${rota} a 1100px`);
    if (rota.startsWith('/transacoes')) {
      await page.locator('.list-row.row').first().click();
    } else {
      // abre a categoria e, se ela tiver subcategorias, a primeira, até aparecer uma transação
      for (let i = 0; i < 3 && (await page.locator('.tx').count()) === 0; i++) {
        await page.locator('.categories [aria-expanded="false"]').first().click();
        await page.waitForTimeout(400);
      }
      await page.locator('.tx').first().click();
    }
    await painelAberto(page, page.locator('[aria-label="Corrigir transação"]'));
    await seletorCabe(page, `${rota} a 1100px com o painel`);
    assert.ok(await page.locator('app-month-switcher .track a.on').isVisible(), `${rota}: o mês aberto continua à vista`);
  }
});
