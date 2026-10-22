// Criar uma regra no editor: a prévia diz quantas transações mudam, e criar a grava; excluir a tira.
import assert from 'node:assert/strict';

import { abrir, api, jornadas, mesFechado, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('criar uma regra, conferir a prévia, e excluir', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.name === 'Mercado Girassol');
  const antes = await api('/rules');
  const novas = async () => (await api('/rules')).filter((r) => !antes.some((a) => a.rule.id === r.rule.id));

  try {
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
    const [nova, ...resto] = await novas();
    assert.equal(resto.length, 0, 'uma regra só foi gravada');
    assert.equal(nova.rule.title, 'Compra de mercado');

    // a regra vale: as transações do favorecido passam a ter o nome dela
    const mes = await api(`/month/${await mesFechado()}`);
    const nomes = mes.spending.flatMap((s) => s.parts.flatMap((p) => p.lines.map((l) => l.name)));
    assert.ok(nomes.includes('Compra de mercado'), 'o Mês já mostra o nome da regra');
  } finally {
    // a demonstração é uma só: a regra não vaza para as outras jornadas, mesmo se uma asserção falhou
    for (const { rule } of await novas()) await api(`/rules/${rule.id}`, { metodo: 'DELETE' });
  }
  assert.equal((await api('/rules')).length, antes.length, 'a regra saiu');
});
