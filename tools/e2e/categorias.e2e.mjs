// O plano de contas sob demanda (#558, etapa 8): o seletor busca no servidor (a categoria nova nasce pelo "Buscar ou
// criar" e já classifica), e a tela Categorias mostra a árvore em páginas e move uma categoria pelo lugar entre as
// irmãs. Os nomes saem do cache por id: o rótulo que a tela mostra é o da API.
import assert from 'node:assert/strict';

import { abrir, api, jornadas, texto, buscarCategoria } from './suporte.mjs';

const jornada = jornadas();

jornada('classificar pela busca do seletor mostra o caminho e grava a subcategoria', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const alvo = (await api(`/review?month=${periodo}`)).pending[0].transaction.id;
  const contas = await api('/accounts');
  const aberta = (c) => c && !c.archived && c.closedOn === null;
  const filha = contas.find((c) => c.klass === 'EXPENSE' && c.parentId !== null && aberta(c) && aberta(contas.find((m) => m.id === c.parentId)));
  const mae = contas.find((c) => c.id === filha.parentId);

  await abrir(page, `/revisar/${periodo}`);
  const busca = page.locator('.current app-category-picker .search input');
  await busca.waitFor();
  await buscarCategoria(page, busca, `${mae.name.slice(0, 3)} ${filha.name}`);
  const marcada = page.locator('.current .row.active');
  await marcada.waitFor();
  assert.ok(texto(await marcada.innerText()).includes(`${mae.name} › ${filha.name}`), 'a busca do servidor acha pelo caminho inteiro');
  const resposta = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo}`));
  await busca.press('Enter');
  const decisao = await (await resposta).json();
  try {
    await page.locator('.feedback').waitFor();
    const gravada = (await api(`/transactions/${alvo}`)).entries.find((e) => e.role === 'COUNTER');
    assert.equal(gravada.accountId, filha.id, 'a transação foi para a subcategoria achada');
  } finally {
    await api(`/history/${decisao.changeSetId}/undo`, { metodo: 'POST' });
  }
});

jornada('criar categoria pelo "Buscar ou criar" classifica com ela', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const alvo = (await api(`/review?month=${periodo}`)).pending[0].transaction.id;
  const nome = 'Jornada nova';

  await abrir(page, `/revisar/${periodo}`);
  const busca = page.locator('.current app-category-picker .search input');
  await busca.waitFor();
  await buscarCategoria(page, busca, nome);
  const criar = page.locator('.current .row', { hasText: `Criar categoria “${nome}”` });
  await criar.waitFor();
  const criada = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/api/accounts'));
  const decidida = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo}`));
  await criar.click();
  const conta = await (await criada).json();
  const decisao = await (await decidida).json();
  try {
    assert.equal(conta.account.name, nome);
    const gravada = (await api(`/transactions/${alvo}`)).entries.find((e) => e.role === 'COUNTER');
    assert.equal(gravada.accountId, conta.account.id, 'a transação foi para a categoria que acabou de nascer');
  } finally {
    await api(`/history/${decisao.changeSetId}/undo`, { metodo: 'POST' });
    if (conta.changeSetId !== null) await api(`/history/${conta.changeSetId}/undo`, { metodo: 'POST' });
  }
});

jornada('mover uma categoria na tela Categorias muda o lugar entre as irmãs, e a árvore vem em páginas', async ({ page }) => {
  const pagina = await api('/accounts/tree?klass=EXPENSE&limit=200');
  const topos = pagina.rows.filter((r) => r.rank >= 0 && r.account.parentId === null);
  assert.ok(topos.length >= 3, 'a demonstração tem três categorias de despesa de topo');
  assert.equal(pagina.total, pagina.rows.length, 'a árvore inteira cabe numa página da demonstração');
  const [primeira, segunda] = topos;

  await abrir(page, '/categorias');
  const nomes = async () => (await page.locator('.card.list .item > .line:first-child .name').allInnerTexts()).map(texto);
  await page.locator('.card.list .item').first().waitFor();
  assert.deepEqual((await nomes()).slice(0, 2), [primeira.account.name, segunda.account.name], 'a ordem da tela é a do servidor');

  const movida = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/accounts/${primeira.account.id}/move`));
  await page.locator('.card.list .item').first().getByTitle('Descer').first().click();
  const mudanca = await (await movida).json();
  try {
    await page.locator('.card.list .item').first().locator('.name', { hasText: new RegExp(`^${segunda.account.name}$`) }).waitFor();
    assert.deepEqual((await nomes()).slice(0, 2), [segunda.account.name, primeira.account.name], 'a tela recarregou a página com a ordem nova');
    const depois = (await api('/accounts/tree?klass=EXPENSE&limit=200')).rows.find((r) => r.account.id === primeira.account.id);
    assert.equal(depois.rank, 1, 'o servidor diz o lugar novo entre as irmãs');
  } finally {
    await api(`/history/${mudanca.changeSetId}/undo`, { metodo: 'POST' });
  }
});
