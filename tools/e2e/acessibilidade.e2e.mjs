// As telas principais não têm violação grave de acessibilidade (axe-core: serious e critical).
import assert from 'node:assert/strict';

import AxeBuilder from '@axe-core/playwright';

import { abrir, api, doMesmoFavorecido, filaPendente, jornadas, buscarCategoria } from './suporte.mjs';

const jornada = jornadas();

const TELAS = [
  ['Contas', () => '/contas'],
  ['Mês', (periodo) => `/mes/${periodo}`],
  ['Revisar', (periodo) => `/revisar/${periodo}`],
  ['Transações', (periodo) => `/transacoes/${periodo}`],
  ['O que o Cofre aprendeu', () => '/aprendido'],
  ['Tendências', (periodo) => `/tendencias/${periodo}`],
  ['Recorrentes', () => '/recorrentes'],
  ['Categorias', () => '/categorias'],
  ['A lista de regras', () => '/aprendido/regras'],
  ['Sistema (com a Configuração)', () => '/sistema#configuracao'],
];

// O que o Cofre não cumpre hoje e tem issue própria fica desligado aqui, com a issue; ao corrigir, a linha sai.
const DESLIGADAS_EM_TODAS = [];

// a animação de entrada muda o contraste medido: espera todas terminarem
async function semViolacaoGrave(page) {
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).disableRules(DESLIGADAS_EM_TODAS).analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(
    graves.map((v) => `${v.id} (${v.impact}): ${v.help} → ${v.nodes.slice(0, 3).map((n) => n.target.join(' ')).join(' | ')}`),
    [],
  );
}

for (const [nome, rota] of TELAS) {
  jornada(`${nome} não tem violação grave de acessibilidade`, async ({ page }) => {
    const visao = await api('/overview');
    await abrir(page, rota(visao.toReview[0]?.period ?? visao.lastMonth));
    await semViolacaoGrave(page);
  });
}

jornada('O editor de regra não tem violação grave de acessibilidade', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.name === 'Mercado Girassol');
  await abrir(page, '/aprendido');
  await page.locator('.list-row', { hasText: favorecido.name }).first().click();
  await page.getByRole('button', { name: /Nova regra/ }).first().click();
  const editor = page.locator('.editor').last();
  // "é o cadastrado" mostra também o campo do favorecido; o valor mostra o campo da quantia
  await editor.locator('.cond', { hasText: 'Favorecido' }).locator('select').first().selectOption('payee');
  await editor.getByRole('button', { name: 'Favorecido cadastrado' }).click();
  await page.getByRole('combobox', { name: 'Buscar favorecido' }).waitFor();
  await page.locator('app-payee-picker .options .row').first().waitFor();
  await semViolacaoGrave(page);
  await page.keyboard.press('Escape');
  await editor.getByRole('button', { name: /\+ Condição/ }).click();
  await editor.getByRole('menuitem', { name: 'Valor' }).click();
  await editor.locator('.cond', { hasText: 'Valor' }).locator('select').first().selectOption('between');
  await semViolacaoGrave(page);
});

jornada('O cartão de mudar uma revisada não tem violação grave de acessibilidade', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const item = (await api(`/review?month=${periodo}`)).pending[0];
  const categorias = (await api('/accounts')).filter((c) => c.klass === 'EXPENSE' && !c.archived && c.closedOn === null);
  const decisao = await api(`/review/${item.transaction.id}`, {
    metodo: 'POST',
    corpo: { scope: 'ONLY_THIS', accountId: categorias[0].id },
  });
  try {
    await abrir(page, `/revisar/${periodo}`);
    const bloco = page.locator('.month-block', { has: page.getByRole('heading', { name: /^Revisadas/ }) });
    await bloco.locator('.row', { hasText: item.name }).first().click();
    const cartao = page.locator('.reviewed-card');
    // outra categoria, para o "Ao salvar" aparecer
    await buscarCategoria(page, cartao.locator('app-category-picker .search input'), categorias[1].name);
    await cartao.locator('app-category-picker .search input').press('Enter');
    await cartao.locator('.effect-lines li').first().waitFor();
    await semViolacaoGrave(page);
    // o toast depois de salvar, com o Desfazer (#280)
    await cartao.getByRole('button', { name: /Salvar alteração/ }).click();
    await page.locator('.feedback', { hasText: 'Só desta vez' }).waitFor();
    await semViolacaoGrave(page);
    await page.locator('.feedback').getByRole('button', { name: /Desfazer/ }).click();
    await page.locator('.feedback').waitFor({ state: 'detached' });
  } finally {
    await api(`/history/${decisao.changeSetId}/undo`, { metodo: 'POST' });
  }
});

jornada('O cartão com palpite não tem violação grave de acessibilidade', async ({ page }) => {
  const [base, alvo] = doMesmoFavorecido(await filaPendente());
  assert.ok(alvo, 'a demonstração tem duas saídas pendentes do mesmo favorecido');
  const periodo = alvo.transaction.date.slice(0, 7);
  const categoria = (await api('/accounts')).find((c) => c.klass === 'EXPENSE' && !c.archived && c.closedOn === null);
  const decisao = await api(`/review/${base.transaction.id}`, {
    metodo: 'POST',
    corpo: { scope: 'ONLY_THIS', accountId: categoria.id },
  });
  try {
    await abrir(page, `/revisar/${periodo}`);
    const bloco = page.locator('.month-block', { has: page.getByRole('heading', { name: /^A revisar/ }) });
    await bloco.locator('.row', { hasText: alvo.name }).first().click();
    await page.locator('.current .guess').waitFor();
    await semViolacaoGrave(page);
    // a busca com a lista suspensa aberta (#280)
    await page.keyboard.press('/');
    await page.locator('.current app-category-picker .drop').waitFor();
    await semViolacaoGrave(page);
  } finally {
    await api(`/history/${decisao.changeSetId}/undo`, { metodo: 'POST' });
  }
});

// Estados que a demonstração não exibe por conta própria (alteração desfeita, mês sem dados):
// a resposta da API é alterada na ida, sem mudar o estado do Cofre, para o axe medir o contraste do texto discreto (#240).
async function alterarResposta(page, padrao, alterar) {
  await page.route(padrao, async (rota) => {
    const resposta = await rota.fetch();
    const corpo = await resposta.json();
    alterar(corpo);
    await rota.fulfill({ response: resposta, json: corpo });
  });
}

jornada('O histórico com alteração desfeita e alteração do banco não tem violação grave de acessibilidade', async ({ page }) => {
  await alterarResposta(page, /\/api\/history(\?|$)/, (pagina) => {
    pagina.changeSets[0].undoneBy = pagina.changeSets[0].id + 1;
    pagina.changeSets[1].undoneBy = null;
    pagina.changeSets[1].undoable = false;
  });
  await abrir(page, '/atividade');
  await page.locator('.undone').first().waitFor();
  await semViolacaoGrave(page);
});

jornada('Tendências com mês sem dados não tem violação grave de acessibilidade', async ({ page }) => {
  await alterarResposta(page, /\/api\/trends(\?|$)/, (tendencias) => {
    tendencias.months[0].coverage = 'NONE';
  });
  await abrir(page, '/tendencias');
  await page.locator('.no-statement').first().waitFor();
  await semViolacaoGrave(page);
});
