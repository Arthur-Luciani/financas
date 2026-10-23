// As telas principais não têm violação grave de acessibilidade (axe-core: serious e critical).
import assert from 'node:assert/strict';

import AxeBuilder from '@axe-core/playwright';

import { abrir, api, jornadas } from './suporte.mjs';

const jornada = jornadas();

const TELAS = [
  ['Início', () => '/inicio'],
  ['Mês', (periodo) => `/mes/${periodo}`],
  ['Revisar', (periodo) => `/revisar/${periodo}`],
  ['Transações', (periodo) => `/transacoes/${periodo}`],
  ['O que o Cofre aprendeu', () => '/aprendido'],
  ['Tendências', (periodo) => `/tendencias/${periodo}`],
  ['Recorrentes', () => '/recorrentes'],
  ['Categorias', () => '/categorias'],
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
  // "é o cadastrado" mostra também o select do favorecido; o valor mostra o campo da quantia
  await editor.locator('.cond', { hasText: 'Favorecido' }).locator('select').first().selectOption('payee');
  await editor.locator('.cond', { hasText: 'Valor' }).locator('select').first().selectOption('between');
  await semViolacaoGrave(page);
});

// Estados que a demonstração não exibe por conta própria (lote desfeito, mês sem dados):
// a resposta da API é alterada na ida, sem mudar o estado do Cofre, para o axe medir o contraste do texto discreto (#240).
async function alterarResposta(page, padrao, alterar) {
  await page.route(padrao, async (rota) => {
    const resposta = await rota.fetch();
    const corpo = await resposta.json();
    alterar(corpo);
    await rota.fulfill({ response: resposta, json: corpo });
  });
}

jornada('O histórico com lote desfeito e lote do banco não tem violação grave de acessibilidade', async ({ page }) => {
  await alterarResposta(page, /\/api\/history(\?|$)/, (pagina) => {
    pagina.batches[0].undoneBy = pagina.batches[0].id + 1;
    pagina.batches[1].undoneBy = null;
    pagina.batches[1].undoable = false;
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

jornada('Todas as regras não tem violação grave de acessibilidade', async ({ page }) => {
  await abrir(page, '/aprendido/regras');
  await semViolacaoGrave(page);
});
