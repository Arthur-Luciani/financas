// Classificar uma transação na Revisão e desfazer: a fila, o progresso e o livro andam e voltam; o nome
// digitado fica na transação e o "Sempre para" não mexe no apelido do favorecido (ADR-0033, item 2); o
// "Ao escolher" diz antes do clique as pendentes que saem junto, e são elas que saem (item 6).
import assert from 'node:assert/strict';

import { abrir, api, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('classificar uma transação em Revisar e desfazer', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const fila = await api(`/review?month=${periodo}`);
  assert.ok(fila.length >= 2, 'a demonstração deixa transações para revisar');
  const alvo = fila[0].transaction.id;

  const apelidos = new Map((await api('/payees')).map((p) => [p.id, p.nickname]));

  await abrir(page, `/revisar/${periodo}`);
  const progresso = page.locator('.progress-text');
  await progresso.waitFor();
  assert.equal(texto(await progresso.innerText()), `0 de ${fila.length} revisados`);
  const lembrar = page.locator('.current .remember button.on');
  assert.ok(texto(await lembrar.innerText()).startsWith('Sempre para'), 'o Lembrar começa em "Sempre para"');

  // o nome desta transação (T), com o Lembrar ligado
  await page.keyboard.press('t');
  const nome = page.getByRole('textbox', { name: 'Nome desta transação' });
  await nome.fill('Compra da jornada');
  await nome.press('Enter');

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
  const efeito = page.locator('.current .effect');
  assert.ok(texto(await efeito.locator('.effect-head b').innerText()).includes(filha.name), 'o "Ao escolher" acompanha a marcada');
  const iguais = fila[0].alike.map((a) => a.id).sort((a, b) => a - b);
  if (iguais.length > 0) {
    const pendentes = efeito.locator('li', { hasText: 'também (' });
    assert.equal(texto(await pendentes.locator('.effect-side').innerText()), String(iguais.length), 'o efeito conta as que saem junto');
  }
  const resposta = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo}`));
  await busca.press('Enter');
  const decisao = await (await resposta).json();
  const sairam = 1 + decisao.leftTheQueue.length;
  assert.deepEqual([...decisao.leftTheQueue].sort((a, b) => a - b), iguais, 'saíram junto as que o "Ao escolher" dizia');

  await page.locator('.feedback').waitFor();
  await page.getByText(`${sairam} de ${fila.length} revisados`).waitFor();
  const depois = await api(`/review?month=${periodo}`);
  assert.ok(!depois.some((item) => item.transaction.id === alvo), 'a transação saiu da fila da API');
  assert.equal(depois.length, fila.length - sairam);
  assert.equal((await api(`/transactions/${alvo}`)).title, 'Compra da jornada', 'o nome digitado é desta transação');
  for (const p of await api('/payees')) {
    if (apelidos.has(p.id)) {
      assert.equal(p.nickname, apelidos.get(p.id), `o apelido de ${p.name} não muda`);
    }
  }

  await page.locator('.feedback').getByRole('button', { name: /Desfazer/ }).click();
  await page.getByText(`0 de ${fila.length} revisados`).waitFor();
  await page.locator('.feedback').waitFor({ state: 'detached' });
  const desfeito = await api(`/review?month=${periodo}`);
  assert.deepEqual(desfeito.map((i) => i.transaction.id), fila.map((i) => i.transaction.id), 'a fila voltou como era');
});
