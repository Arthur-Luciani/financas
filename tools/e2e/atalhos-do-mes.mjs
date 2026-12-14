// Os atalhos do Mês (#627, docs/plan/celular.md, etapa 5), conferidos nas duas larguras: o mes.e2e.mjs os registra
// no computador (1440px) e o celular.e2e.mjs no celular (390px, toque). Os atalhos são links para telas que já
// existem; a jornada confere que a tela de destino mostra o que a API diz que a categoria e o aviso contam.
import assert from 'node:assert/strict';

import AxeBuilder from '@axe-core/playwright';

import { abrir, api, mesFechado, texto } from './suporte.mjs';

/** O último dia do mês ("2026-08" → "2026-08-31"), para a busca da API. */
const fimDoMes = (periodo) => `${periodo}-${String(new Date(+periodo.slice(0, 4), +periodo.slice(5), 0).getDate()).padStart(2, '0')}`;

/** As violações sérias e críticas do axe, numa linha cada. */
async function graves(page) {
  const resultado = await new AxeBuilder({ page }).analyze();
  return resultado.violations
    .filter((v) => v.impact === 'serious' || v.impact === 'critical')
    .map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`);
}

/** "12 transações · gastos R$ …": o número que a tela de Transações mostra. */
async function quantasNaTela(page) {
  const linha = texto(await page.locator('.bar .muted').innerText());
  const numero = /^(\d+) transa/.exec(linha);
  assert.ok(numero, `o total da lista: ${linha}`);
  return Number(numero[1]);
}

/**
 * Registra as jornadas dos atalhos com o `jornada` do arquivo. `largura` entra no nome; com `toque`, toca em vez de
 * clicar.
 */
export function jornadasDosAtalhos(jornada, { largura, toque = false }) {
  const tocar = (alvo) => (toque ? alvo.tap() : alvo.click());

  jornada(`em ${largura}, "Ver em Transações" mostra as mesmas transações da categoria aberta no Mês`, async ({ page }) => {
    const periodo = await mesFechado();
    const mes = await api(`/month/${periodo}`);
    const contas = new Map((await api('/accounts')).map((c) => [c.id, c.name]));
    const maior = mes.spending.filter((s) => s.accountId !== null).toSorted((a, b) => b.totals.dayToDay - a.totals.dayToDay)[0];
    assert.ok(maior, 'o mês fechado tem uma categoria com gasto');
    const doMes = new Set(maior.parts.flatMap((p) => p.lines.map((l) => l.transactionId)));
    const busca = await api(`/transactions/search?from=${periodo}-01&to=${fimDoMes(periodo)}&categoryId=${maior.accountId}`);
    // a regra do Mês e a da busca contam as mesmas transações da categoria
    assert.deepEqual(new Set(busca.transactions.map((r) => r.transaction.id)), doMes);

    await abrir(page, `/mes/${periodo}`);
    await tocar(page.locator('.bar-btn', { hasText: contas.get(maior.accountId) }).first());
    const atalho = page.getByRole('link', { name: 'Ver em Transações →' });
    await atalho.waitFor();
    assert.deepEqual(await graves(page), [], 'o axe no Mês com a categoria aberta');
    await tocar(atalho);
    await page.waitForURL(`**/transacoes/${periodo}?categoria=${maior.accountId}`);
    await page.locator('app-skeleton').first().waitFor({ state: 'detached', timeout: 10_000 }).catch(() => {});
    await page.locator('.bar .muted').waitFor();

    assert.equal(await quantasNaTela(page), busca.total);
    assert.equal(busca.total, doMes.size);
    assert.equal(await page.locator('select.category-filter').inputValue(), String(maior.accountId), 'o filtro mostra a categoria');
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura');
  });

  jornada(`em ${largura}, o aviso de pendentes no banco leva à lista com o mesmo número do Mês`, async ({ page }) => {
    const visao = await api('/overview');
    let periodo = null;
    let mes = null;
    for (const m of visao.months.map((x) => x.period).toReversed()) {
      mes = await api(`/month/${m}`);
      if (mes.provisionalCount > 0) {
        periodo = m;
        break;
      }
    }
    assert.ok(periodo, 'a demonstração tem um mês com lançamento pendente no banco');

    await abrir(page, `/mes/${periodo}`);
    const atalho = page.getByRole('link', { name: 'Ver os pendentes →' });
    await atalho.waitFor();
    await tocar(atalho);
    await page.waitForURL(`**/transacoes/${periodo}?provisorios=1`);
    await page.locator('app-filter-chip', { hasText: 'Pendentes no banco' }).waitFor();
    await page.locator('.bar .muted').waitFor();

    assert.equal(await quantasNaTela(page), mes.provisionalCount);
    assert.equal(await page.locator('.list-row.row').count(), mes.provisionalCount);
    assert.deepEqual(await graves(page), [], 'o axe na lista dos pendentes');

    // o × tira o filtro e fica no mês
    await tocar(page.getByRole('button', { name: 'Tirar o filtro de pendentes no banco' }));
    await page.waitForURL((url) => url.pathname === `/transacoes/${periodo}` && !url.search.includes('provisorios'));
    assert.equal(await page.locator('app-filter-chip').count(), 0);
  });
}
