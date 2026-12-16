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

/** No Mês, abre a categoria (e, se ela tiver subcategorias, a primeira) até aparecer uma transação, e clica nela. */
async function abrirTransacaoNoMes(page) {
  for (let i = 0; i < 3 && (await page.locator('.tx').count()) === 0; i++) {
    await page.locator('.categories [aria-expanded="false"]').first().click();
    await page.waitForTimeout(400);
  }
  await page.locator('.tx').first().click();
}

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
      await abrirTransacaoNoMes(page);
    }
    await painelAberto(page, page.locator('[aria-label="Corrigir transação"]'));
    await seletorCabe(page, `${rota} a 1100px com o painel`);
    assert.ok(await page.locator('app-month-switcher .track a.on').isVisible(), `${rota}: o mês aberto continua à vista`);
  }
});

/** O cartão "para revisar" do Mês: o texto ocupa a largura do cartão e o botão cabe, sem rolagem horizontal. */
async function cartaoRevisar(page) {
  const cartao = page.locator('.task-card.task-review');
  await cartao.waitFor();
  return cartao.evaluate((el) => {
    const caixa = (seletor) => el.querySelector(seletor).getBoundingClientRect().toJSON();
    return { cartao: el.getBoundingClientRect().toJSON(), numero: caixa('.task-count'), texto: caixa('.task-text'), botao: caixa('.btn') };
  });
}

jornada('Mês: com a página estreita, o cartão "para revisar" põe o botão embaixo; no celular, a pendência é uma linha', async ({ page }) => {
  const periodo = await mesFechado();
  assert.ok((await api('/overview')).toReview.some((r) => r.period === periodo), 'o mês fechado da demonstração tem transações para revisar');

  await page.setViewportSize({ width: 1100, height: 860 });
  await abrir(page, `/mes/${periodo}`);
  let m = await cartaoRevisar(page);
  assert.ok(m.botao.left >= m.texto.right - 1, 'larga: o botão fica ao lado do texto');

  // o painel da transação encolhe a página (~300px) como o celular
  await abrirTransacaoNoMes(page);
  await painelAberto(page, page.locator('[aria-label="Corrigir transação"]'));
  m = await cartaoRevisar(page);
  assert.ok(m.botao.top >= m.texto.bottom - 1, 'com o painel, o botão desce para baixo do texto');
  assert.ok(m.numero.right <= m.texto.left + 1 && m.numero.top < m.texto.bottom, 'o número fica ao lado do texto, na mesma linha');
  assert.ok(m.botao.right <= m.cartao.right + 1, 'o botão cabe no cartão');
  assert.ok(m.texto.width >= m.cartao.width * 0.6, `o texto ocupa a largura do cartão (${m.texto.width} de ${m.cartao.width})`);

  // no celular (#646), a pendência vira uma linha: o número, o texto e o botão lado a lado, dentro da tela
  await page.keyboard.press('Escape');
  await page.setViewportSize({ width: 360, height: 800 });
  const linha = page.locator('.pend-line');
  await linha.waitFor();
  assert.equal(await page.locator('.task-card').count(), 0, 'no celular, o cartão dá lugar à linha');
  const l = await linha.evaluate((el) => {
    const caixa = (seletor) => el.querySelector(seletor).getBoundingClientRect().toJSON();
    return { linha: el.getBoundingClientRect().toJSON(), numero: caixa('.pend-count'), texto: caixa('.pend-text'), botao: caixa('.btn') };
  });
  assert.ok(l.botao.left >= l.texto.right - 1 && l.botao.top < l.texto.bottom, 'no celular, o botão fica ao lado do texto, na mesma linha');
  assert.ok(l.numero.right <= l.texto.left + 1, 'o número vem antes do texto');
  assert.ok(l.botao.right <= l.linha.right + 1, 'o botão cabe na linha');
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura da janela');
});
