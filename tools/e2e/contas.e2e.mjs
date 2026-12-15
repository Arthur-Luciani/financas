// As Contas mostram o patrimônio, o saldo da conta e o mês a mês que a API calcula.
import assert from 'node:assert/strict';

import { abrir, api, brl, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('as Contas mostram o patrimônio e o saldo da conta acompanhada', async ({ page }) => {
  const patrimonio = await api('/net-worth');
  const conta = patrimonio.accounts[0];

  await abrir(page, '/contas');
  await page.getByText('Você tem hoje').waitFor();
  const cartaoPatrimonio = texto(await page.locator('.worth').innerText());
  assert.ok(cartaoPatrimonio.includes(brl(patrimonio.total)), `patrimônio: ${cartaoPatrimonio}`);

  const cartaoConta = texto(await page.locator('.hero').innerText());
  assert.ok(cartaoConta.includes(conta.name), `conta: ${cartaoConta}`);
  assert.ok(cartaoConta.includes(brl(conta.balance)), `saldo: ${cartaoConta}`);
  assert.ok(cartaoConta.includes(brl(conta.balanceWithPending)), `saldo com os pendentes: ${cartaoConta}`);
});

jornada('o mês a mês das Contas bate com a atividade da conta', async ({ page }) => {
  const conta = (await api('/net-worth')).accounts[0];
  const meses = (await api(`/accounts/${conta.accountId}/activity`)).months.filter((m) => m.coverage !== 'NONE').toReversed(); // a tabela começa no mês mais novo

  await abrir(page, `/contas/${conta.accountId}`);
  const linhas = page.locator('.ledger-row:not(.missing)');
  await linhas.first().waitFor();
  assert.equal(await linhas.count(), meses.length);
  for (const [i, mes] of meses.entries()) {
    const linha = texto(await linhas.nth(i).innerText());
    assert.equal(await linhas.nth(i).locator('a.month').getAttribute('href'), `/mes/${mes.period}`, `${mes.period}: o nome do mês abre o Mês`);
    for (const valor of [mes.opening, mes.income, mes.outflow, mes.closing]) {
      assert.ok(linha.includes(brl(valor).replace('R$ ', '')), `${mes.period}: ${linha} sem ${brl(valor)}`);
    }
  }
});
