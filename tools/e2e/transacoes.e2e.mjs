// A busca em Transações devolve o que a API devolve, e uma busca sem resultado diz que não achou nada.
import assert from 'node:assert/strict';

import { abrir, api, brl, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

const intervalo = (periodo) => {
  const [ano, mes] = periodo.split('-').map(Number);
  const ultimo = new Date(ano, mes, 0).getDate();
  return { from: `${periodo}-01`, to: `${periodo}-${String(ultimo).padStart(2, '0')}` };
};
const plural = (n) => `${n} ${n === 1 ? 'transação' : 'transações'}`;

jornada('procurar em Transações filtra pelo nome e o contador bate com a API', async ({ page }) => {
  const periodo = (await api('/overview')).months.at(-2).period;
  const { from, to } = intervalo(periodo);
  const todas = await api(`/transactions/search?from=${from}&to=${to}`);
  const nome = todas.transactions.find((r) => r.name.length > 4).name;
  const busca = nome.split(' ')[0];
  const esperado = await api(`/transactions/search?from=${from}&to=${to}&q=${encodeURIComponent(busca)}`);
  assert.ok(esperado.transactions.length > 0 && esperado.transactions.length < todas.transactions.length, 'a busca separa um subconjunto');

  await abrir(page, `/transacoes/${periodo}`);
  const contador = page.locator('.bar .muted');
  await contador.waitFor();
  assert.ok(texto(await contador.innerText()).startsWith(plural(todas.transactions.length)));

  await page.getByRole('searchbox', { name: /Buscar nome/ }).fill(busca);
  await page.getByText(texto(`${plural(esperado.transactions.length)} · gastos ${brl(esperado.spent)}`)).waitFor();
  const linhas = page.locator('.list-row');
  assert.ok((await linhas.count()) > 0);
  for (const linha of await linhas.all()) {
    assert.match(texto(await linha.innerText()).toLowerCase(), new RegExp(busca.toLowerCase().replace(/[.*+?^${}()|[\]\\]/g, '\\$&')));
  }
});

jornada('uma busca sem resultado mostra que nada foi encontrado', async ({ page }) => {
  const periodo = (await api('/overview')).months.at(-2).period;
  await abrir(page, `/transacoes/${periodo}`);
  await page.getByRole('searchbox', { name: /Buscar nome/ }).fill('zzzz sem nenhum resultado');
  await page.getByText('Nada encontrado com esses filtros.').waitFor();
  assert.equal(await page.locator('.list-row').count(), 0);
});
