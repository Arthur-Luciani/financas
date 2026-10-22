// "Padronizar nomes" em O que o Cofre aprendeu: a prévia é a da API, aplicar grava os apelidos e desfazer os tira.
import assert from 'node:assert/strict';

import { abrir, api, jornadas } from './suporte.mjs';

const jornada = jornadas();

/** Um favorecido como o banco o manda: só o nome, em maiúsculas, sem apelido (a demonstração só tem apelidados). */
async function favorecidoEmMaiusculas(nome) {
  const { payee } = await api('/payees', { metodo: 'POST', corpo: { name: nome } });
  await api(`/payees/${payee.id}`, { metodo: 'PUT', corpo: { nickname: null, defaultAccountId: null, self: false } });
  return payee.id;
}

jornada('padronizar os nomes dos favorecidos e desfazer', async ({ page }) => {
  const id = await favorecidoEmMaiusculas('LOJA PADRONIZAR E2E');
  const propostas = await api('/payees/standardize');
  const minha = propostas.find((p) => p.payeeId === id);
  assert.deepEqual([minha.from, minha.to], ['LOJA PADRONIZAR E2E', 'Loja Padronizar E2E']);

  await abrir(page, '/aprendido');
  const faixa = page.locator('.standardize');
  await faixa.waitFor();
  assert.ok((await faixa.innerText()).includes(`${propostas.length} favorecido`), 'a faixa conta as propostas da API');

  await faixa.getByRole('button', { name: 'Ver como ficaria' }).click();
  await faixa.locator('li', { hasText: minha.from }).filter({ hasText: minha.to }).waitFor();

  await faixa.getByRole('button', { name: /^Padronizar / }).click();
  await page.getByText(`Padronizei o nome de ${propostas.length === 1 ? '1 favorecido' : `${propostas.length} favorecidos`}`).waitFor();
  await faixa.waitFor({ state: 'detached' });
  assert.deepEqual(await api('/payees/standardize'), [], 'nada mais a padronizar');
  assert.equal((await api('/payees')).find((p) => p.id === id).nickname, minha.to);
  await page.locator('.list-row', { hasText: minha.to }).first().waitFor();

  await page.getByRole('button', { name: 'Desfazer' }).click();
  await faixa.waitFor();
  assert.ok((await api('/payees/standardize')).some((p) => p.payeeId === id), 'desfazer devolveu a proposta');
});
