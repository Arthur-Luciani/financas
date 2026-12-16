// O racha (#483, ADR-0048): dividir uma saída da demonstração no painel, conferir as partes no painel e na API, e o
// Pix de um amigo abatendo o saldo da conta a receber. Compara a tela com a API; a demonstração é datada.
import assert from 'node:assert/strict';

import AxeBuilder from '@axe-core/playwright';

import { abrir, api, brl, jornadas, mesFechado, texto } from './suporte.mjs';

const jornada = jornadas();

const intervalo = (periodo) => {
  const [ano, mes] = periodo.split('-').map(Number);
  const ultimo = new Date(ano, mes, 0).getDate();
  return { from: `${periodo}-01`, to: `${periodo}-${String(ultimo).padStart(2, '0')}` };
};

/** Uma saída classificada numa despesa, de um fato só, com o nome único na lista do mês. */
function saidaDividivel(linhas) {
  const nomes = linhas.map((r) => r.name);
  return linhas.toSorted((a, b) => a.transaction.entries[0].amount - b.transaction.entries[0].amount).find((r) => {
    const t = r.transaction;
    const fatos = t.entries.filter((e) => e.role === 'FACT');
    const contras = t.entries.filter((e) => e.role === 'COUNTER');
    return (
      !t.pending &&
      fatos.length === 1 &&
      fatos[0].amount <= -20 &&
      contras.length === 1 &&
      contras[0].accountClass === 'EXPENSE' &&
      nomes.filter((n) => n === r.name).length === 1
    );
  });
}

jornada('dividir uma saída: as partes aparecem no painel e o devedor entra em "A receber"', async ({ page }) => {
  const periodo = await mesFechado();
  const { from, to } = intervalo(periodo);
  const achada = saidaDividivel((await api(`/transactions/search?from=${from}&to=${to}`)).transactions);
  assert.ok(achada, 'a demonstração tem uma saída classificada para dividir');
  const id = achada.transaction.id;
  const total = Math.abs(achada.transaction.entries.find((e) => e.role === 'FACT').amount);
  const antes = await api('/receivables');
  const gastoAntes = (await api(`/month/${periodo}`)).spent.total;

  await abrir(page, `/transacoes/${periodo}`);
  await page.locator('.list-row', { hasText: achada.name }).first().click();
  const painel = page.locator('[aria-label="Corrigir transação"]');
  await painel.waitFor();
  await painel.getByRole('button', { name: 'Dividir', exact: true }).click();

  const dialogo = page.getByRole('dialog', { name: 'Dividir esta conta' });
  await dialogo.waitFor();
  await dialogo.getByLabel('Quem deve').fill('Racha E2E');
  // por partes: o devedor leva 2 das 3 partes (a sua é 1)
  await dialogo.getByLabel('Partes', { exact: true }).fill('2');
  await dialogo.getByRole('button', { name: 'Dividir', exact: true }).click();
  await dialogo.waitFor({ state: 'detached' });

  const depois = await api(`/transactions/${id}`);
  const contras = depois.entries.filter((e) => e.role === 'COUNTER');
  assert.equal(contras.length, 2, 'a sua parte e a conta do devedor');
  const receber = contras.find((e) => e.accountType === 'RECEIVABLE');
  assert.ok(receber, 'uma parte vai para a conta a receber');
  assert.ok(Math.abs(receber.amount - (total * 2) / 3) <= 0.01, 'o devedor fica com 2 das 3 partes');
  const gastoDepois = (await api(`/month/${periodo}`)).spent.total;
  assert.ok(Math.abs(gastoAntes - gastoDepois - receber.amount) <= 0.01, 'o Mês perdeu o valor do devedor');

  const lista = await api('/receivables');
  const devedor = lista.debtors.find((d) => d.name === 'Racha E2E');
  assert.ok(devedor, '/api/receivables traz o devedor');
  assert.equal(devedor.balance, receber.amount);
  assert.ok(lista.total > antes.total);

  // o painel (reaberto) mostra as partes
  await page.locator('.list-row', { hasText: achada.name }).first().click();
  await painel.waitFor();
  await painel.getByRole('button', { name: 'Editar divisão' }).waitFor();
  assert.equal(await painel.locator('.legs .leg').count(), 2);
  assert.ok(await page.locator('.list-row', { hasText: achada.name }).first().getByText('Dividida').isVisible());

  // o Pix de um amigo abate o saldo: uma entrada da demonstração, à mão para a conta do devedor
  const entrada = (await api(`/transactions/search?from=${Number(periodo.slice(0, 4)) - 1}-${periodo.slice(5)}-01&to=${to}`)).transactions.find((r) => {
    const fatos = r.transaction.entries.filter((e) => e.role === 'FACT');
    return fatos.length === 1 && fatos[0].amount > 0 && fatos[0].amount < devedor.balance;
  });
  assert.ok(entrada, 'a demonstração tem uma entrada menor que o saldo do devedor para abater');
  {
    const valor = entrada.transaction.entries.find((e) => e.role === 'FACT').amount;
    await api(`/transactions/${entrada.transaction.id}/correction`, {
      metodo: 'POST',
      corpo: { scope: 'ONLY_THIS', accountId: receber.accountId },
    });
    const abatido = (await api('/receivables')).debtors.find((d) => d.name === 'Racha E2E');
    assert.ok(Math.abs(abatido.balance - (devedor.balance - valor)) <= 0.01, 'o saldo caiu o valor do Pix');
  }

  // as Contas mostram o bloco "A receber" com o que a API traz, e o link leva às transações da conta, de qualquer mês
  const atual = await api('/receivables');
  await abrir(page, '/contas');
  const bloco = page.locator('.receivables');
  await bloco.waitFor();
  // o bloco visível não tem violação grave de acessibilidade (a animação de entrada muda o contraste medido)
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const graves = (await new AxeBuilder({ page }).analyze()).violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help}`), []);
  const linha = bloco.locator('.debtor', { hasText: 'Racha E2E' });
  const dele = atual.debtors.find((d) => d.name === 'Racha E2E');
  assert.ok(texto(await linha.textContent()).includes(brl(Math.abs(dele.balance))), 'as Contas mostram o saldo do devedor');
  assert.equal(await bloco.locator('.debtor').count(), atual.debtors.length);
  assert.ok(texto(await bloco.locator('.receivables-total').textContent()).includes(brl(atual.total)), 'o total bate com a API');
  assert.ok(!texto(await page.locator('.worth').textContent()).includes('A receber'), 'fora do "Você tem hoje"');
  await linha.click();
  await page.waitForURL(new RegExp(`/transacoes\\?conta=${dele.accountId}$`));
  await page.locator('app-filter-chip', { hasText: 'Racha E2E' }).waitFor();
  await page.locator('.list-row').first().waitFor();
  assert.ok((await page.locator('.list-row').count()) >= 2, 'o racha e o Pix aparecem, de qualquer mês');
});

jornada('a lista suspensa do diálogo passa por cima do corpo e do pé, também com a janela baixa (#500)', async ({ page }) => {
  const periodo = await mesFechado();
  const { from, to } = intervalo(periodo);
  const achada = saidaDividivel((await api(`/transactions/search?from=${from}&to=${to}`)).transactions);
  assert.ok(achada, 'a demonstração tem uma saída classificada para dividir');

  await page.setViewportSize({ width: 1280, height: 600 });
  await abrir(page, `/transacoes/${periodo}`);
  await page.locator('.list-row', { hasText: achada.name }).first().click();
  const painel = page.locator('[aria-label="Corrigir transação"]');
  await painel.waitFor();
  await painel.getByRole('button', { name: 'Dividir', exact: true }).click();
  const dialogo = page.getByRole('dialog', { name: 'Dividir esta conta' });
  await dialogo.waitFor();
  await dialogo.getByLabel('Quem deve').fill('Lista E2E');
  // devedores a mais, para o corpo do diálogo rolar na janela baixa
  for (let i = 0; i < 3; i++) await dialogo.getByRole('button', { name: '+ Outro devedor' }).click();

  // a lista de favorecidos do primeiro devedor
  const campo = dialogo.getByRole('button', { name: /^Favorecido cadastrado/ }).first();
  await campo.click();
  const lista = dialogo.locator('app-payee-picker app-popover').first();
  await lista.waitFor();
  // os mais usados vêm do servidor ao abrir (#573)
  await lista.locator('.row').first().waitFor();
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const caixa = await lista.boundingBox();
  assert.ok(caixa.y + caixa.height <= 600, 'a lista cabe na janela baixa');
  const pe = await dialogo.locator('.dialog-foot').boundingBox();
  const naFrente = (alvo) =>
    page.evaluate(([x, y]) => document.elementFromPoint(x, y)?.closest('app-popover') !== null, [alvo.x, alvo.y]);
  // o ponto da lista que cai sobre o pé do diálogo (se a lista o alcança) é da lista, não do pé
  const ponto = { x: caixa.x + caixa.width / 2, y: Math.min(caixa.y + caixa.height - 4, pe.y + pe.height / 2) };
  assert.ok(await naFrente(ponto), 'a lista fica por cima do corpo e do pé do diálogo');
  const dentro = await lista.evaluate((el) => {
    const caixa = el.getBoundingClientRect();
    const linhas = [...el.querySelectorAll('.row')].filter((r) => r.getBoundingClientRect().bottom <= caixa.bottom + 1);
    return { linhas: linhas.length };
  });
  assert.ok(dentro.linhas > 0, 'há opções à vista dentro da caixa');

  // rolar o corpo leva a lista junto com o campo
  const corpo = dialogo.locator('.dialog-body');
  const folga = async () => (await lista.boundingBox()).y - ((await campo.boundingBox()).y + (await campo.boundingBox()).height);
  const antes = await folga();
  assert.ok(Math.abs(antes - 4) <= 1, `a lista fica 4px abaixo do campo (ficou ${antes})`);
  await corpo.evaluate((el) => el.scrollBy(0, 40));
  await page.waitForTimeout(100);
  assert.ok((await corpo.evaluate((el) => el.scrollTop)) > 0, 'o corpo do diálogo rolou');
  assert.notEqual(await lista.evaluate((el) => el.style.visibility), 'hidden', 'o campo continua à vista');
  assert.ok(Math.abs((await folga()) - antes) <= 1, 'a lista acompanha o campo ao rolar o corpo');

  await page.keyboard.press('Escape');
  await lista.waitFor({ state: 'detached' });
  await dialogo.getByRole('button', { name: 'Cancelar' }).click();
  await dialogo.waitFor({ state: 'detached' });
});
