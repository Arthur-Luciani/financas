// A busca em Transações devolve o que a API devolve, e uma busca sem resultado diz que não achou nada.
import assert from 'node:assert/strict';

import { abrir, api, brl, jornadas, mesFechado, texto } from './suporte.mjs';

const jornada = jornadas();

const intervalo = (periodo) => {
  const [ano, mes] = periodo.split('-').map(Number);
  const ultimo = new Date(ano, mes, 0).getDate();
  return { from: `${periodo}-01`, to: `${periodo}-${String(ultimo).padStart(2, '0')}` };
};
const plural = (n) => `${n} ${n === 1 ? 'transação' : 'transações'}`;

jornada('procurar em Transações filtra pelo nome e o contador bate com a API', async ({ page }) => {
  const periodo = await mesFechado();
  const { from, to } = intervalo(periodo);
  const todas = await api(`/transactions/search?from=${from}&to=${to}`);
  // a palavra mais longa dos nomes: rara o bastante para separar um subconjunto
  const busca = todas.transactions.flatMap((r) => r.name.split(' ')).toSorted((a, b) => b.length - a.length)[0];
  const esperado = await api(`/transactions/search?from=${from}&to=${to}&q=${encodeURIComponent(busca)}`);
  assert.ok(esperado.transactions.length > 0 && esperado.transactions.length < todas.transactions.length, 'a busca separa um subconjunto');

  await abrir(page, `/transacoes/${periodo}`);
  const contador = page.locator('.bar .muted');
  await contador.waitFor();
  assert.ok(texto(await contador.innerText()).startsWith(plural(todas.transactions.length)));

  await page.getByRole('searchbox', { name: /Buscar nome/ }).fill(busca);
  await page.getByText(texto(`${plural(esperado.transactions.length)} · gastos ${brl(esperado.spent)}`)).waitFor();
  assert.ok((await page.locator('.list-row').count()) > 0, 'a lista mostra as transações achadas');
});

jornada('uma busca sem resultado mostra que nada foi encontrado', async ({ page }) => {
  const periodo = await mesFechado();
  await abrir(page, `/transacoes/${periodo}`);
  await page.getByRole('searchbox', { name: /Buscar nome/ }).fill('zzzz sem nenhum resultado');
  await page.getByText('Nada encontrado com esses filtros.').waitFor();
  assert.equal(await page.locator('.list-row').count(), 0);
});

jornada('o painel da transação troca com ↓ e a linha marcada acompanha', async ({ page }) => {
  const periodo = await mesFechado();
  await abrir(page, `/transacoes/${periodo}`);
  const linhas = page.locator('.list-row');
  await linhas.first().waitFor();
  assert.ok((await linhas.count()) >= 2, 'a lista tem ao menos duas transações');

  await linhas.first().click();
  const painel = page.locator('[aria-label="Corrigir transação"]');
  await painel.waitFor();
  assert.equal(await page.locator('.veil').count(), 0, 'sem véu sobre a lista');
  assert.match(texto(await painel.locator('.position').innerText()), /^1 de \d+$/);
  assert.ok((await linhas.first().getAttribute('class')).includes('active'), 'a linha aberta fica marcada');
  const nome = texto(await painel.locator('.meta b').innerText());

  await page.keyboard.press('ArrowDown');
  await page.waitForFunction((anterior) => document.querySelector('[aria-label="Corrigir transação"] .meta b')?.textContent?.trim() !== anterior, nome);
  assert.match(texto(await painel.locator('.position').innerText()), /^2 de \d+$/);
  assert.ok(!(await linhas.first().getAttribute('class')).includes('active'), 'a primeira deixa de estar marcada');
  assert.ok((await linhas.nth(1).getAttribute('class')).includes('active'), 'a segunda fica marcada');

  await page.keyboard.press('Escape');
  await painel.waitFor({ state: 'detached' });
});

jornada('descer com ↓ até a última transação da página mantém a linha aberta à vista, com a rolagem animada', async ({ page }) => {
  const periodo = await mesFechado();
  const { from, to } = intervalo(periodo);
  const total = (await api(`/transactions/search?from=${from}&to=${to}`)).transactions.length;
  assert.ok(total >= 2, 'a lista tem ao menos duas transações');
  const naPagina = Math.min(total, 50);

  await abrir(page, `/transacoes/${periodo}`);
  const linhas = page.locator('.list-row');
  await linhas.first().waitFor();
  await linhas.first().click();
  await page.locator('[aria-label="Corrigir transação"]').waitFor();

  // a rolagem é animada: a linha chega à vista em instantes, não no mesmo quadro da troca
  const naTela = () =>
    page.waitForFunction(() => {
      const r = document.querySelector('.list-row.active')?.getBoundingClientRect();
      return !!r && r.top >= 0 && r.bottom <= window.innerHeight;
    });
  for (let i = 2; i <= naPagina; i++) {
    await page.keyboard.press('ArrowDown');
    await page.waitForFunction((n) => new RegExp(`^${n} de `).test(document.querySelector('[aria-label="Corrigir transação"] .position')?.textContent?.trim() ?? ''), i);
    await page.locator('.list-row.active').waitFor();
    await naTela();
  }
  // na última da página o ↓ não passa para a seguinte
  await page.keyboard.press('ArrowDown');
  assert.match(texto(await page.locator('[aria-label="Corrigir transação"] .position').innerText()), /^(\d+) de \1$/);
});
