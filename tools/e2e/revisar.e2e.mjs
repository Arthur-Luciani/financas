// Classificar uma transação na Revisão e desfazer: a fila, o progresso e o livro andam e voltam.
import assert from 'node:assert/strict';

import { abrir, api, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('classificar uma transação em Revisar e desfazer', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const fila = await api(`/review?month=${periodo}`);
  assert.ok(fila.length >= 2, 'a demonstração deixa transações para revisar');
  const alvo = fila[0].transaction.id;

  await abrir(page, `/revisar/${periodo}`);
  const progresso = page.locator('.progress-text');
  await progresso.waitFor();
  assert.equal(texto(await progresso.innerText()), `0 de ${fila.length} revisados`);

  // a primeira categoria; se ela tem subcategorias, o passo dois oferece "Só <categoria>"
  await page.locator('.current .chips .chip').first().click();
  await page.locator('.feedback, .step2-head').first().waitFor();
  if (await page.locator('.step2-head').count() > 0) {
    await page.locator('.current .chips .chip', { hasText: /^\s*Só / }).click();
  }

  await page.locator('.feedback').waitFor();
  await page.getByText(`1 de ${fila.length} revisados`).waitFor();
  const depois = await api(`/review?month=${periodo}`);
  assert.ok(!depois.some((item) => item.transaction.id === alvo), 'a transação saiu da fila da API');
  assert.equal(depois.length, fila.length - 1);

  await page.locator('.feedback').getByRole('button', { name: /Desfazer/ }).click();
  await page.getByText(`0 de ${fila.length} revisados`).waitFor();
  await page.locator('.feedback').waitFor({ state: 'detached' });
  const desfeito = await api(`/review?month=${periodo}`);
  assert.deepEqual(desfeito.map((i) => i.transaction.id), fila.map((i) => i.transaction.id), 'a fila voltou como era');
});
