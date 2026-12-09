// O painel do favorecido como a ficha da empresa (#408, ADR-0046): a ficha com o CNPJ mascarado, o nome com a origem,
// como chega do banco com as contagens, a confirmação do "Não é este favorecido" e o "São diferentes" do "Pode ser o
// mesmo". Compara a tela com a API; a demonstração é datada, então os favorecidos saem dela.
import assert from 'node:assert/strict';

import { abrir, api, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

const mascara = (cnpj) => cnpj.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5');

async function abrirFavorecido(page, nome) {
  await abrir(page, '/aprendido');
  await page.locator('.list-row', { hasText: nome }).first().click();
  const painel = page.locator(`app-side-panel[aria-label="Favorecido ${nome}"]`);
  await painel.waitFor();
  return painel;
}

jornada('a ficha da empresa mostra a razão social, o ramo e o CNPJ com máscara; as contagens saem da API', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.id !== null && p.company?.activity);
  assert.ok(favorecido, 'a demonstração tem um favorecido com a ficha da empresa');
  const painel = await abrirFavorecido(page, favorecido.name);

  const ficha = painel.locator('.company');
  assert.match(texto(await ficha.innerText()), new RegExp(`CNPJ ${mascara(favorecido.company.cnpj).replace(/[./-]/g, '\\$&')}`));
  assert.ok(texto(await ficha.innerText()).includes(favorecido.company.activity.slice(0, 20)), 'o ramo aparece na ficha');
  assert.ok(await painel.getByText('Nome no Cofre').isVisible());

  const linhas = painel.locator('.aliases .alias');
  assert.equal(await linhas.count(), favorecido.identifiers.length);
  for (const [i, identificador] of favorecido.identifiers.entries()) {
    const n = identificador.transactionCount;
    assert.ok(texto(await linhas.nth(i).innerText()).includes(`${n} ${n === 1 ? 'transação' : 'transações'}`));
  }
  assert.equal(await painel.locator('app-rule-editor').count(), 0, 'nenhuma regra expande dentro do painel');
});

jornada('"Não é este favorecido…" pede a confirmação com a contagem e cancelar não separa', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.id !== null && p.identifiers.length > 1);
  if (!favorecido) return; // a demonstração pode não ter um favorecido com mais de um identificador
  const painel = await abrirFavorecido(page, favorecido.name);
  const identificador = favorecido.identifiers[0];

  await painel.getByRole('button', { name: `Mais sobre ${identificador.value}` }).click();
  await page.getByRole('menuitem', { name: 'Não é este favorecido…' }).click();
  const confirmacao = painel.locator('.confirm');
  const texto1 = texto(await confirmacao.innerText());
  const mostrado = identificador.kind === 'DOCUMENT' ? mascara(identificador.value) : identificador.value;
  assert.ok(texto1.includes(`Tirar ${mostrado} deste favorecido?`));
  assert.ok(texto1.includes(`As ${identificador.transactionCount} de hoje ficam como estão.`));

  await confirmacao.getByRole('button', { name: 'Cancelar' }).click();
  await confirmacao.waitFor({ state: 'detached' });
  const depois = (await api('/payees')).find((p) => p.id === favorecido.id);
  assert.equal(depois.identifiers.length, favorecido.identifiers.length, 'cancelar não separou nada');
});

jornada('"São diferentes" tira a sugestão de juntar e ela não volta', async ({ page }) => {
  const favorecido = (await api('/payees')).find((p) => p.id !== null && p.mergeSuggestions.length > 0);
  if (!favorecido) return; // a demonstração pode não ter sugestão de juntar
  const sugestao = favorecido.mergeSuggestions[0];
  const painel = await abrirFavorecido(page, favorecido.name);

  const bloco = painel.locator('.merge', { hasText: sugestao.name }).first();
  assert.ok(texto(await bloco.innerText()).includes('Este'), 'a comparação mostra os dois lados');
  await bloco.getByRole('button', { name: 'São diferentes' }).click();
  await page.waitForResponse((r) => new URL(r.url()).pathname === '/api/payees' && r.request().method() === 'GET');
  await painel.locator('.merge', { hasText: sugestao.name }).waitFor({ state: 'detached' });

  const depois = (await api('/payees')).find((p) => p.id === favorecido.id);
  assert.ok(!depois.mergeSuggestions.some((s) => s.signature === sugestao.signature), 'a sugestão não volta');
});
