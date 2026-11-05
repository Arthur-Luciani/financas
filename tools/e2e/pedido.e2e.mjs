// O "buscar de novo" do pedido no email (ADR-0045, #421): o gasto sem email achado mostra a linha "Pedido no email" no painel
// com o botão, que busca na hora e devolve o resultado. A caixa da demonstração só tem o pedido de dois gastos.
import assert from 'node:assert/strict';

import { abrir, jornadas, mesFechado } from './suporte.mjs';

const jornada = jornadas();

jornada('o gasto sem pedido no email tem o Buscar de novo, que responde na hora', async ({ page }) => {
  await abrir(page, `/transacoes/${await mesFechado()}`);
  await page.locator('.list-row', { hasText: 'Débito' }).first().click();
  const painel = page.locator('[aria-label="Corrigir transação"]');
  const linha = painel.locator('.order-row');
  await linha.waitFor();
  assert.match(await linha.innerText(), /Pedido no email: não achado/);

  const resposta = page.waitForResponse((r) => /\/api\/orders\/\d+\/search$/.test(r.url()));
  await linha.getByRole('button', { name: 'Buscar de novo' }).click();
  assert.equal((await resposta).status(), 200);
  await linha.getByRole('button', { name: 'Buscar de novo' }).waitFor();
  assert.match(await linha.innerText(), /Pedido no email: não achado/, 'a caixa da demonstração não tem pedido para ele');
});
