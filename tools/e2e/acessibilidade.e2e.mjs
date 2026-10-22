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
const DESLIGADAS_EM_TODAS = ['color-contrast']; // #231
const DESLIGADAS_POR_TELA = { Transações: ['select-name'] }; // #232

for (const [nome, rota] of TELAS) {
  jornada(`${nome} não tem violação grave de acessibilidade`, async ({ page }) => {
    const visao = await api('/overview');
    await abrir(page, rota(visao.toReview[0]?.period ?? visao.lastMonth));
    // a animação de entrada muda o contraste medido: espera todas terminarem
    await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
    const resultado = await new AxeBuilder({ page }).disableRules([...DESLIGADAS_EM_TODAS, ...(DESLIGADAS_POR_TELA[nome] ?? [])]).analyze();
    const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
    assert.deepEqual(
      graves.map((v) => `${v.id} (${v.impact}): ${v.help} → ${v.nodes.slice(0, 3).map((n) => n.target.join(' ')).join(' | ')}`),
      [],
    );
  });
}
