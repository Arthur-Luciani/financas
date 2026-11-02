// A seção Configuração do Sistema (#422, ADR-0044): os três cartões mostram o que a API diz, sem segredo, e a demonstração
// avisa que nada é gravado nem testado.
import assert from 'node:assert/strict';

import { abrir, api, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('a seção Configuração mostra Pluggy, Gmail e modelo local contra a API, e a demo não grava', async ({ page }) => {
  const pluggy = await api('/connections/settings');
  const pedidos = await api('/orders/settings');
  await abrir(page, '/sistema#configuracao');

  const secao = page.locator('#configuracao');
  await secao.locator('section.setting').nth(2).waitFor();
  const cartoes = secao.locator('section.setting');
  assert.equal(await cartoes.count(), 3);
  assert.match(texto(await cartoes.nth(0).innerText()), /Pluggy/);
  assert.match(texto(await cartoes.nth(1).innerText()), /Gmail/);
  assert.match(texto(await cartoes.nth(2).innerText()), /Modelo local/);

  assert.equal(await secao.locator('#p-client-id').inputValue(), pluggy.clientId);
  assert.equal(await secao.locator('#g-user').inputValue(), pedidos.user);
  assert.equal(await secao.locator('#m-ollama').inputValue(), pedidos.ollama);
  assert.equal(await secao.locator('#m-model').inputValue(), pedidos.model);
  assert.equal(await secao.locator('#p-secret').inputValue(), '', 'o segredo nunca volta');
  assert.equal(texto(await cartoes.nth(0).locator('code.path').innerText()), pluggy.file);

  assert.match(texto(await secao.locator('.demo-notice').innerText()), /Na demonstração nada é gravado nem testado\./);
  for (const botao of await secao.locator('button').all()) {
    assert.ok(await botao.isDisabled(), 'na demonstração os botões ficam desligados');
  }
});
