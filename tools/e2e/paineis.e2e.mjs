// O painel lateral (ADR-0027, item 2): o favorecido de O que o Cofre aprendeu abre nele, como a transação; o conteúdo
// encolhe e volta com transição, no ritmo do painel (#392). Com um diálogo modal aberto, a página de baixo não rola (#393).
// A atualização usa o mesmo painel, um por vez (#476).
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

jornada('em O que o Cofre aprendeu, ↓ e ↑ trocam o favorecido do painel na ordem da lista, como na transação (#472)', async ({ page }) => {
  await abrir(page, '/aprendido');
  const linhas = page.locator('.page > .card > .list-row');
  // a segunda linha: a primeira pode ser a das regras gerais, e o ↑ precisa de alguém acima
  const segunda = texto(await linhas.nth(1).locator('.name').innerText());
  const terceira = texto(await linhas.nth(2).locator('.name').innerText());
  await linhas.nth(1).click();
  const painel = page.locator('app-side-panel.payee-panel');
  await painel.waitFor();
  assert.match(texto(await painel.locator('.position').innerText()), /^2 de \d+$/);

  await page.keyboard.press('ArrowDown');
  await page.waitForFunction((nome) => document.querySelector('app-side-panel.payee-panel h2')?.textContent?.trim() === nome, terceira);
  assert.match(texto(await painel.locator('.position').innerText()), /^3 de \d+$/);
  assert.ok((await linhas.nth(2).getAttribute('class')).includes('active'), 'a linha aberta acompanha');

  await page.keyboard.press('ArrowUp');
  await page.waitForFunction((nome) => document.querySelector('app-side-panel.payee-panel h2')?.textContent?.trim() === nome, segunda);

  // digitando no nome, a seta é do campo
  await painel.locator('input').first().focus();
  await page.keyboard.press('ArrowDown');
  await page.waitForTimeout(200);
  assert.equal(texto(await painel.locator('h2').innerText()), segunda);

  await page.keyboard.press('Escape');
  await painel.waitFor({ state: 'detached' });
});

jornada('em Recorrentes, ↓ e ↑ trocam para a última ocorrência do recorrente de baixo ou de cima (#472)', async ({ page }) => {
  await abrir(page, '/recorrentes');
  const linhas = page.locator('.card.list > .row');
  assert.ok((await linhas.count()) >= 2, 'a demonstração tem ao menos dois recorrentes');
  await linhas.first().locator('.who').click();
  const painel = page.locator('[aria-label="Corrigir transação"]');
  await painel.waitFor();
  assert.match(texto(await painel.locator('.position').innerText()), /^1 de \d+$/);
  assert.ok((await linhas.first().getAttribute('class')).includes('active'), 'a linha aberta fica marcada');

  await page.keyboard.press('ArrowDown');
  await page.waitForFunction(() => /^2 de /.test(document.querySelector('[aria-label="Corrigir transação"] .position')?.textContent?.trim() ?? ''));
  assert.ok((await linhas.nth(1).getAttribute('class')).includes('active'), 'a linha de baixo fica marcada');
  await page.keyboard.press('ArrowUp');
  await page.waitForFunction(() => /^1 de /.test(document.querySelector('[aria-label="Corrigir transação"] .position')?.textContent?.trim() ?? ''));

  await page.keyboard.press('Escape');
  await painel.waitFor({ state: 'detached' });
});

/** Navega dentro do app (sem recarregar), como o Angular faz com um link. */
const irPara = (page, url) =>
  page.evaluate((destino) => {
    history.pushState({}, '', destino);
    dispatchEvent(new PopStateEvent('popstate', { state: {} }));
  }, url);

jornada('a atualização abre no mesmo painel lateral: fecha o da transação, sem véu, Esc fecha e mudar de tela fecha (#476)', async ({ page }) => {
  const mes = await mesFechado();
  await abrir(page, `/transacoes/${mes}`);
  const antes = await recuo(page);
  await page.locator('.list-row', { hasText: 'Débito' }).first().click();
  const transacao = page.locator('[aria-label="Corrigir transação"]');
  await transacao.waitFor();

  // a bandeja abre a atualização por `?atualizacao=1`: um painel por vez, a transação fecha
  await irPara(page, `/transacoes/${mes}?atualizacao=1`);
  const painel = page.locator('app-side-panel[aria-label="Atualização do Cofre"]');
  await painel.waitFor();
  await transacao.waitFor({ state: 'detached' });
  assert.equal(await painel.getAttribute('aria-modal'), null, 'não é modal');
  assert.equal(await page.locator('.veil').count(), 0, 'sem véu');
  await page.waitForFunction((x) => parseFloat(getComputedStyle(document.querySelector('main.content')).paddingRight) >= x + 400, antes);
  assert.ok(await page.locator('.list-row').first().isVisible(), 'a lista continua à vista');

  await page.keyboard.press('Escape');
  await painel.waitFor({ state: 'detached' });
  await page.waitForFunction((x) => parseFloat(getComputedStyle(document.querySelector('main.content')).paddingRight) === x, antes);

  await irPara(page, `/transacoes/${mes}?atualizacao=1`);
  await painel.waitFor();
  await page.locator('nav.nav a', { hasText: 'Categorias' }).click();
  await painel.waitFor({ state: 'detached' });
});

jornada('com o apelido alterado, o clique em outro favorecido pergunta antes de jogar fora o que foi digitado (#488)', async ({ page }) => {
  await abrir(page, '/aprendido');
  // a segunda e a terceira linhas da tela (a primeira pode ser a das regras gerais), cada uma um favorecido cadastrado
  const linhas = page.locator('.page > .card > .list-row');
  const nomes = [texto(await linhas.nth(1).locator('.name').innerText()), texto(await linhas.nth(2).locator('.name').innerText())];
  const favorecidos = await api('/payees');
  const [primeiro, segundo] = nomes.map((nome) => favorecidos.find((p) => p.name === nome));
  assert.ok(primeiro && segundo, `os favorecidos ${nomes.join(' e ')} vêm da API`);
  await linhas.nth(1).click();
  const painel = page.locator('app-side-panel.payee-panel');
  await painel.waitFor();
  const apelido = painel.locator('.field input.input');
  await apelido.fill('Apelido que não foi salvo');

  await linhas.nth(2).click();
  const aviso = painel.locator('.switch-note');
  await aviso.waitFor();
  assert.match(texto(await aviso.innerText()), /alterações não salvas neste favorecido/);
  assert.equal(texto(await painel.locator('h2').innerText()), primeiro.name, 'a troca espera a resposta');

  await painel.getByRole('button', { name: 'Continuar editando' }).click();
  await aviso.waitFor({ state: 'detached' });
  assert.equal(await apelido.inputValue(), 'Apelido que não foi salvo', 'o que foi digitado fica');

  await linhas.nth(2).click();
  await painel.getByRole('button', { name: 'Descartar' }).click();
  await page.waitForFunction((nome) => document.querySelector('app-side-panel.payee-panel h2')?.textContent?.trim() === nome, segundo.name);
  const gravado = (await api('/payees')).find((p) => p.name === primeiro.name);
  assert.equal(gravado.nickname, primeiro.nickname, 'descartar não grava o apelido');
});
