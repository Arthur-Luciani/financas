// Os números do Mês na tela são os do /api/month, e o contrato do back chega inteiro à tela.
import assert from 'node:assert/strict';

import { jornadasDosAtalhos } from './atalhos-do-mes.mjs';
import { abrir, api, brl, jornadas, mesFechado, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('o Mês mostra os totais que a API calcula', async ({ page }) => {
  const periodo = await mesFechado();
  const mes = await api(`/month/${periodo}`);
  assert.equal(mes.coverage, 'COVERED');
  // o contrato de front/src/app/api/types.ts (Month): se o back renomear um campo, a tela mostraria NaN sem acusar
  for (const campo of ['period', 'coverage', 'spent', 'income', 'left', 'pendingCount', 'provisionalCount', 'spending']) {
    assert.ok(campo in mes, `o /api/month perdeu o campo ${campo}`);
  }
  assert.equal(typeof mes.left, 'number');
  assert.equal(typeof mes.spent.dayToDay, 'number');

  await abrir(page, `/mes/${periodo}`);
  await page.getByText('Gasto do dia a dia', { exact: true }).waitFor();
  const tela = texto(await page.locator('.totals').innerText());

  const foraDaRotina = mes.spent.total - mes.spent.dayToDay;
  assert.ok(tela.includes(`Gasto do dia a dia ${brl(mes.spent.dayToDay)}`), `gasto do dia a dia: ${tela}`);
  assert.ok(tela.includes(`Total do mês ${brl(mes.spent.total)}`), `total do mês: ${tela}`);
  assert.ok(tela.includes(`Entradas ${brl(mes.income)}`), `entradas: ${tela}`);
  assert.ok(tela.includes(`Sobrou com o fora da rotina ${brl(mes.left, { sinal: true })}`), `sobra: ${tela}`);
  if (foraDaRotina > 0) assert.ok(tela.includes(`Fora da rotina ${brl(foraDaRotina)}`), `fora da rotina: ${tela}`);
});

jornada('cada categoria do Mês traz o total da API e abre as transações', async ({ page }) => {
  const periodo = await mesFechado();
  const mes = await api(`/month/${periodo}`);
  const contas = new Map((await api('/accounts')).map((c) => [c.id, c.name]));
  const maior = mes.spending
    .filter((s) => s.accountId !== null && s.parts.some((p) => p.accountId !== null))
    .toSorted((a, b) => b.totals.dayToDay - a.totals.dayToDay)[0];
  assert.ok(maior && maior.totals.dayToDay > 0, 'o mês fechado tem uma categoria com gasto e subcategorias');

  await abrir(page, `/mes/${periodo}`);
  const linha = page.locator('button', { hasText: contas.get(maior.accountId) }).filter({ hasText: brl(maior.totals.dayToDay) }).first();
  await linha.waitFor();

  await linha.click();
  const parte = maior.parts.find((p) => p.accountId !== null);
  await page.getByText(contas.get(parte.accountId), { exact: true }).first().waitFor();
});

jornadasDosAtalhos(jornada, { largura: '1440px' });
