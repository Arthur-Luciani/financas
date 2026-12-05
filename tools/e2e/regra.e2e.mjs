// Criar uma regra no editor: a prévia diz quantas transações mudam, e criar a grava; excluir a tira.
// Pela sidebar da transação, a linha "Regra" abre o diálogo de regra por cima dela; a prévia lista à parte as já
// classificadas que mudariam, e só as marcadas mudam junto (ADR-0038).
import assert from 'node:assert/strict';

import { abrir, api, jornadas, mesFechado, texto, buscarCategoria } from './suporte.mjs';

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
    await condicaoFavorecido.getByRole('button', { name: 'Favorecido cadastrado' }).click();
    await page.getByRole('combobox', { name: 'Buscar favorecido' }).fill(favorecido.name);
    await page.getByRole('option', { name: favorecido.name }).first().click();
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

jornada('a linha Regra da sidebar abre o diálogo, que lista à parte as já classificadas, e só a marcada muda junto', async ({ page }) => {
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
  const sidebar = page.locator('[aria-label="Corrigir transação"]');
  // a sidebar decide só a transação: não tem "Sempre para", e a regra é uma linha que abre o diálogo
  await sidebar.getByRole('button', { name: /Editar a regra/ }).waitFor();
  assert.equal(await sidebar.getByRole('button', { name: /Sempre para/ }).count(), 0, 'a sidebar não tem o "Sempre para"');
  await sidebar.getByRole('button', { name: /Editar a regra/ }).click();
  const dialogo = page.getByRole('dialog');
  await dialogo.waitFor();
  assert.ok(await sidebar.isVisible(), 'o diálogo abre por cima da sidebar, que continua aberta');

  const previa = page.waitForResponse(
    (r) => /\/api\/transactions\/\d+\/correction\/preview$/.test(r.url()) && JSON.parse(r.request().postData()).accountId === nova.id,
  );
  await dialogo.locator('app-category-picker .field').click();
  await buscarCategoria(page, dialogo.getByLabel('Buscar ou criar categoria'), nova.name);
  await page.keyboard.press('Enter');
  const { classified, changes } = await (await previa).json();

  // a tela lista o que a API diz que ficaria
  assert.ok(classified.length >= 1, 'há já classificadas que mudariam');
  const classificadas = dialogo.locator('.pv-pick');
  await classificadas.first().waitFor();
  assert.equal(await classificadas.count(), classified.length, 'a seção tem as já classificadas da API');
  await classificadas.first().locator('input').check();
  const marcada = classified[0].transactionId;
  // o card devolve o rascunho num efeito: espera a marca chegar ao diálogo antes do Ctrl+Enter
  await page.evaluate(() => new Promise((ok) => requestAnimationFrame(() => requestAnimationFrame(ok))));

  const correcao = page.waitForResponse((r) => r.url().endsWith(`/api/transactions/${aberta}/correction`) && r.request().method() === 'POST');
  await page.keyboard.press('Control+Enter');
  const { changeSetId, outcome } = await (await correcao).json();
  try {
    await dialogo.waitFor({ state: 'detached' });
    // o aviso diz o que o back gravou (#476): a lição e, se a alteração mudou outras, quantas
    assert.equal(outcome.kind, 'RULE');
    assert.equal(outcome.accountId, nova.id);
    const aviso = page.locator('.toast', { hasText: 'Aprendi: as próximas' });
    await aviso.waitFor();
    assert.ok(texto(await aviso.innerText()).includes(nova.name), 'a lição diz a categoria nova');
    if (outcome.along > 0) {
      const junto = outcome.along === 1 ? 'Mudei também 1 transação junto.' : `Mudei também ${outcome.along} transações junto.`;
      assert.ok(texto(await aviso.innerText()).includes(junto), 'o aviso conta o que a alteração mudou junto, como o back');
    }
    assert.ok(await sidebar.isVisible(), 'salvar a regra deixa a sidebar aberta');
    const mudam = new Set([aberta, marcada, ...changes.map((c) => c.transactionId)]);
    for (const id of ids) {
      const agora = contrapartida(await api(`/transactions/${id}`));
      assert.equal(agora, mudam.has(id) ? nova.id : antes.get(id), `a transação ${id} ${mudam.has(id) ? 'mudou' : 'ficou'}`);
    }
  } finally {
    // a demonstração é uma só: desfaz a alteração, mesmo se uma asserção falhou
    await api(`/history/${changeSetId}/undo`, { metodo: 'POST' });
  }
  for (const id of ids) assert.equal(contrapartida(await api(`/transactions/${id}`)), antes.get(id), 'o desfazer devolveu tudo');
});

jornada('no editor de regra, os dois seletores (favorecido e categoria) respondem igual: Esc limpa a busca, o mouse marca e o ↵ escolhe (#476)', async ({ page }) => {
  const antes = (await api('/rules')).length;
  await abrir(page, '/aprendido');
  await page.locator('.page > .card > .list-row').nth(1).click();
  await page.getByRole('button', { name: /Nova regra/ }).first().click();
  const editor = page.locator('.editor').last();

  // o favorecido: Esc com texto só limpa a busca; o mouse marca a linha e o ↵ escolhe a que está sob ele
  const condicao = editor.locator('.cond', { hasText: 'Favorecido' });
  await condicao.locator('select').first().selectOption('payee');
  await condicao.getByRole('button', { name: /Favorecido cadastrado/ }).click();
  const busca = page.getByRole('combobox', { name: 'Buscar favorecido' });
  await busca.fill('a');
  await page.keyboard.press('Escape');
  // a tela atualiza o campo no quadro seguinte
  await page.waitForFunction(() => document.querySelector('app-payee-picker .search input')?.value === '');
  assert.ok(await busca.isVisible(), 'e a lista continua aberta');
  const linha = page.locator('app-payee-picker .options .row').nth(2);
  const nome = texto(await linha.locator('.label').innerText());
  await linha.hover();
  await page.locator('app-payee-picker .options .row.active', { hasText: nome }).waitFor();
  await page.keyboard.press('Enter');
  await busca.waitFor({ state: 'detached' });
  assert.equal(texto(await condicao.locator('app-payee-picker .field b').innerText()), nome, 'o ↵ escolheu a linha do mouse');

  // a categoria: a mesma base
  await editor.locator('app-category-picker .field').click();
  const buscaCategoria = page.getByLabel('Buscar ou criar categoria');
  await buscaCategoria.fill('a');
  await page.keyboard.press('Escape');
  await page.waitForFunction(() => document.querySelector('app-category-picker .search input')?.value === '');
  assert.ok(await buscaCategoria.isVisible(), 'o primeiro Esc só limpa a busca: a lista continua aberta');
  const categoria = page.locator('app-category-picker .pop .row:not(.heading):not(.group):not(.create)').filter({ hasNot: page.locator('.chev:text("▸")') }).first();
  const escolhida = texto(await categoria.locator('.label').innerText());
  await categoria.hover();
  await page.locator('app-category-picker .pop .row.active', { hasText: escolhida }).waitFor();
  await page.keyboard.press('Enter');
  await buscaCategoria.waitFor({ state: 'detached' });
  assert.match(texto(await editor.locator('app-category-picker .field').innerText()), new RegExp(escolhida));

  assert.equal((await api('/rules')).length, antes, 'nada foi gravado');
});

jornada('no diálogo de regra, cada transação da prévia tem a data, o nome e o valor numa linha e a mudança debaixo do nome (#471)', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.name === 'Mercado Girassol');
  await abrir(page, '/aprendido');
  await page.locator('.list-row', { hasText: favorecido.name }).first().click();
  await page.getByRole('button', { name: /Nova regra/ }).first().click();
  const editor = page.locator('.editor').last();
  const condicaoFavorecido = editor.locator('.cond', { hasText: 'Favorecido' });
  await condicaoFavorecido.locator('select').first().selectOption('payee');
  await condicaoFavorecido.getByRole('button', { name: 'Favorecido cadastrado' }).click();
  await page.getByRole('combobox', { name: 'Buscar favorecido' }).fill(favorecido.name);
  await page.getByRole('option', { name: favorecido.name }).first().click();
  await editor.getByPlaceholder('sem nome (fica o do favorecido)').fill('Compra de mercado');
  await editor.locator('.pv-title').filter({ hasText: /Muda / }).waitFor();

  const linhas = await editor.locator('.preview > .pv-row').evaluateAll((rows) =>
    rows.map((row) => {
      const caixa = (seletor) => row.querySelector(seletor).getBoundingClientRect();
      return { data: caixa('.pv-date'), nome: caixa('.pv-name'), mudanca: caixa('.pv-change'), valor: caixa('app-money') };
    }),
  );
  assert.ok(linhas.length >= 2, 'a prévia lista as transações do favorecido');
  for (const { data, nome, mudanca, valor } of linhas) {
    assert.ok(Math.abs(valor.top - nome.top) < 4, 'o valor fica na linha do nome');
    assert.ok(valor.left > nome.left, 'o valor fica à direita do nome');
    assert.ok(Math.abs(data.top - nome.top) < 4, 'a data fica na linha do nome');
    assert.ok(mudanca.top >= nome.bottom - 1, 'a mudança fica debaixo do nome');
    assert.ok(Math.abs(mudanca.left - nome.left) < 2, 'a mudança começa onde o nome começa');
  }
  await page.keyboard.press('Escape');
});
