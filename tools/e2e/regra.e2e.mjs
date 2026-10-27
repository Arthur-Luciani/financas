// Criar uma regra no editor: a prévia diz quantas transações mudam, e criar a grava; excluir a tira.
// Pela sidebar, a prévia lista à parte as já classificadas que mudariam, e só as marcadas mudam junto.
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

jornada('a sidebar lista à parte as já classificadas, e só a marcada muda junto', async ({ page }) => {
  const contrapartida = (tx) => tx.entries.find((e) => e.role === 'COUNTER')?.accountId ?? null;
  // um favorecido com uma regra só dele (sem direção) e várias transações que a seguem
  const contas = await api('/accounts');
  const regras = (await api('/rules')).map((e) => e.rule);
  const destinoDe = (p) => regras.find((r) => r.payeeId === p.id && r.direction === null && r.counterAccountId !== null)?.counterAccountId ?? null;
  const candidatos = (await api('/payees')).filter((p) => p.id !== null && destinoDe(p) !== null && p.transactionCount >= 3);
  let favorecido = null;
  let linhas = [];
  for (const p of candidatos) {
    const achadas = (await api(`/transactions/search?payeeId=${p.id}`)).transactions;
    const detalhes = await Promise.all(achadas.map((r) => api(`/transactions/${r.transaction.id}`)));
    if (detalhes.filter((t) => t.source === 'RULE' && contrapartida(t) === destinoDe(p)).length >= 3) {
      favorecido = p;
      linhas = achadas;
      break;
    }
  }
  assert.ok(favorecido, 'a demonstração tem um favorecido com regra e transações que a seguem');
  const pais = new Set(contas.map((a) => a.parentId).filter((id) => id !== null));
  const nova = contas.find(
    (a) => a.klass === 'EXPENSE' && a.category && !a.system && !a.archived && !pais.has(a.id) && a.id !== destinoDe(favorecido),
  );
  const ids = linhas.map((r) => r.transaction.id);
  const antes = new Map(await Promise.all(ids.map(async (id) => [id, contrapartida(await api(`/transactions/${id}`))])));

  await abrir(page, `/transacoes?favorecido=${favorecido.id}`);
  // a transação aberta é a que a sidebar pede ao back
  const pedida = page.waitForRequest((r) => /\/api\/transactions\/\d+\/resolution$/.test(r.url()));
  await page.locator('.list-row').first().click();
  const aberta = Number(new URL((await pedida).url()).pathname.split('/').at(-2));
  const sidebar = page.getByRole('dialog', { name: 'Corrigir transação' });
  await sidebar.getByRole('button', { name: `Sempre para ${favorecido.nickname ?? favorecido.name}` }).waitFor();

  await sidebar.locator('app-category-picker .field').click();
  await sidebar.getByLabel('Buscar ou criar categoria').fill(nova.name);
  await page.keyboard.press('Enter');
  await sidebar.getByRole('button', { name: /Ver o que muda/ }).click();

  // a tela lista o que a API diz que ficaria
  const previa = await api(`/transactions/${aberta}/correction/preview`, { metodo: 'POST', corpo: { scope: 'PAYEE', accountId: nova.id } });
  assert.ok(previa.classified.length >= 1, 'há já classificadas que mudariam');
  const classificadas = sidebar.locator('.pv-classified');
  await classificadas.first().waitFor();
  assert.equal(await classificadas.count(), previa.classified.length, 'a seção tem as já classificadas da API');
  await classificadas.first().locator('input').check();
  const marcada = previa.classified[0].transactionId;

  const correcao = page.waitForResponse((r) => r.url().endsWith(`/api/transactions/${aberta}/correction`) && r.request().method() === 'POST');
  await sidebar.locator('.actions .btn').first().click();
  const { batchId } = await (await correcao).json();
  try {
    await sidebar.waitFor({ state: 'detached' });
    const mudam = new Set([aberta, marcada, ...previa.changes.map((c) => c.transactionId)]);
    for (const id of ids) {
      const agora = contrapartida(await api(`/transactions/${id}`));
      assert.equal(agora, mudam.has(id) ? nova.id : antes.get(id), `a transação ${id} ${mudam.has(id) ? 'mudou' : 'ficou'}`);
    }
  } finally {
    // a demonstração é uma só: desfaz o lote, mesmo se uma asserção falhou
    await api(`/history/${batchId}/undo`, { metodo: 'POST' });
  }
  for (const id of ids) assert.equal(contrapartida(await api(`/transactions/${id}`)), antes.get(id), 'o desfazer devolveu tudo');
});
