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

  // um gesto: busca a subcategoria pelo caminho ("mãe filha") e ↵
  const contas = await api('/accounts');
  const aberta = (c) => c && !c.archived && c.closedOn === null;
  const filha = contas.find((c) => c.klass === 'EXPENSE' && c.parentId !== null && aberta(c) && aberta(contas.find((m) => m.id === c.parentId)));
  assert.ok(filha, 'a demonstração tem uma subcategoria de despesa');
  const mae = contas.find((c) => c.id === filha.parentId);
  const busca = page.locator('.current app-category-picker .search input');
  await page.keyboard.press('/');
  assert.ok(await busca.evaluate((el) => el === document.activeElement), '/ põe o foco na busca');
  await busca.fill(`${mae.name.slice(0, 3)} ${filha.name}`);
  const marcada = page.locator('.current .row.active');
  assert.ok(texto(await marcada.innerText()).includes(`${mae.name} › ${filha.name}`), 'o ↵ vai na subcategoria achada');
  await busca.press('Enter');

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
