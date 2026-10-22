// Criar uma regra no editor: a prévia diz quantas transações mudam, e criar a grava; excluir a tira.
import assert from 'node:assert/strict';

import { abrir, api, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('criar uma regra, conferir a prévia, e excluir', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.name === 'Mercado Girassol');
  const antes = await api('/rules');

  await abrir(page, '/aprendido');
  await page.locator('.list-row', { hasText: favorecido.name }).first().click();
  await page.getByRole('button', { name: /Nova regra/ }).first().click();
  const editor = page.locator('.editor').last();

  // QUANDO o favorecido é o cadastrado, ENTÃO o nome vira "Compra de mercado"
  const condicaoFavorecido = editor.locator('.cond', { hasText: 'Favorecido' });
  await condicaoFavorecido.locator('select').first().selectOption('payee');
  await condicaoFavorecido.locator('select').nth(1).selectOption({ label: favorecido.name });
  await editor.getByPlaceholder('sem nome (fica o do favorecido)').fill('Compra de mercado');

  await editor.locator('.pv-title').filter({ hasText: /Muda / }).waitFor();
  assert.equal(texto(await editor.locator('.pv-title').innerText()), `Muda ${favorecido.transactionCount} transações`, 'a prévia pega as transações do favorecido');
  assert.equal(await editor.locator('.pv-row').first().locator('.pv-name').innerText(), 'Compra de mercado');

  await editor.getByRole('button', { name: 'Criar regra' }).click();
  await page.getByRole('button', { name: 'Criar regra' }).waitFor({ state: 'detached' });
  const depois = await api('/rules');
  assert.equal(depois.length, antes.length + 1, 'a regra foi gravada');
  const nova = depois.find((r) => !antes.some((a) => a.rule.id === r.rule.id));
  assert.equal(nova.rule.title, 'Compra de mercado');

  // a regra vale: as transações do favorecido passam a ter o nome dela
  const periodo = (await api('/overview')).months.at(-2).period;
  const mes = await api(`/month/${periodo}`);
  const nomes = mes.spending.flatMap((s) => s.parts.flatMap((p) => p.lines.map((l) => l.name)));
  assert.ok(nomes.includes('Compra de mercado'), 'o Mês já mostra o nome da regra');

  await api(`/rules/${nova.rule.id}`, { metodo: 'DELETE' });
  assert.equal((await api('/rules')).length, antes.length);
});
