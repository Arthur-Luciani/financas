// Classificar uma transação na Revisão e desfazer: a fila, o progresso e o livro andam e voltam; o nome
// digitado fica na transação e o "Sempre para" não mexe no apelido do favorecido (ADR-0033, item 2); o
// "Ao escolher" diz antes do clique as pendentes que saem junto, e são elas que saem (item 6); a
// escolhida e as que saíram vão para "Revisadas" com o como, e o desfazer as devolve (item 4); mudar uma
// revisada no cartão dela grava o que o "Ao salvar" dizia, e o desfazer volta (item 5); o palpite vem de
// para onde foram as do favorecido, com o motivo, e o ↵ o escolhe (#262).
import assert from 'node:assert/strict';

import { abrir, api, doMesmoFavorecido, jornadas, texto } from './suporte.mjs';

const jornada = jornadas();

jornada('classificar uma transação em Revisar e desfazer', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const mes = await api(`/review?month=${periodo}`);
  const fila = mes.pending;
  const revisadas = mes.reviewed.map((r) => r.transaction.id);
  const total = fila.length + revisadas.length;
  assert.ok(fila.length >= 2, 'a demonstração deixa transações para revisar');
  const alvo = fila[0].transaction.id;

  const apelidos = new Map((await api('/payees')).map((p) => [p.id, p.nickname]));

  await abrir(page, `/revisar/${periodo}`);
  const progresso = page.locator('.progress-text');
  await progresso.waitFor();
  assert.equal(texto(await progresso.innerText()), `${revisadas.length} de ${total} revisados`);
  const lembrar = page.locator('.current .remember button.on');
  assert.ok(texto(await lembrar.innerText()).startsWith('Sempre para'), 'o Lembrar começa em "Sempre para"');

  // o nome desta transação (T), com o Lembrar ligado
  await page.keyboard.press('t');
  const nome = page.getByRole('textbox', { name: 'Nome desta transação' });
  await nome.fill('Compra da jornada');
  await nome.press('Enter');

  // um gesto: busca a subcategoria pelo caminho ("mãe filha") e ↵
  const contas = await api('/accounts');
  const aberta = (c) => c && !c.archived && c.closedOn === null;
  const filha = contas.find((c) => c.klass === 'EXPENSE' && c.parentId !== null && aberta(c) && aberta(contas.find((m) => m.id === c.parentId)));
  assert.ok(filha, 'a demonstração tem uma subcategoria de despesa');
  const mae = contas.find((c) => c.id === filha.parentId);
  const busca = page.locator('.current app-category-picker .search input');
  const suspensa = page.locator('.current app-category-picker .drop');
  assert.equal(await suspensa.count(), 0, 'a lista da busca fica fechada sem o foco');
  await page.keyboard.press('/');
  await suspensa.waitFor();
  assert.ok(await busca.evaluate((el) => el === document.activeElement), '/ põe o foco na busca');
  await busca.fill(`${mae.name.slice(0, 3)} ${filha.name}`);
  const marcada = page.locator('.current .row.active');
  assert.ok(texto(await marcada.innerText()).includes(`${mae.name} › ${filha.name}`), 'o ↵ vai na subcategoria achada');
  const efeito = page.locator('.current .effect');
  assert.ok(texto(await efeito.locator('.effect-head b').innerText()).includes(filha.name), 'o "Ao escolher" acompanha a marcada');
  const iguais = fila[0].alike.map((a) => a.id).sort((a, b) => a - b);
  if (iguais.length > 0) {
    const pendentes = efeito.locator('li', { hasText: 'também (' });
    assert.equal(texto(await pendentes.locator('.effect-side').innerText()), String(iguais.length), 'o efeito conta as que saem junto');
  }
  const resposta = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo}`));
  await busca.press('Enter');
  const decisao = await (await resposta).json();
  // as de outros meses saem da fila deles: aqui contam a escolhida e as deste mês
  const doMes = new Set(fila.map((i) => i.transaction.id));
  const sairam = 1 + decisao.leftTheQueue.filter((id) => doMes.has(id)).length;
  assert.deepEqual([...decisao.leftTheQueue].sort((a, b) => a - b), iguais, 'saíram junto as que o "Ao escolher" dizia');

  await page.locator('.feedback').waitFor();
  await page.getByText(`${revisadas.length + sairam} de ${total} revisados`).waitFor();
  const depois = await api(`/review?month=${periodo}`);
  assert.ok(!depois.pending.some((item) => item.transaction.id === alvo), 'a transação saiu da fila da API');
  assert.equal(depois.pending.length, fila.length - sairam);
  // a escolhida e as que saíram junto (deste mês) estão em "Revisadas", com o como
  const escolhida = depois.reviewed.find((r) => r.transaction.id === alvo);
  assert.equal(escolhida?.how, 'PAYEE', 'a escolhida ficou "sempre para"');
  for (const id of decisao.leftTheQueue) {
    const junto = depois.reviewed.find((r) => r.transaction.id === id);
    if (junto) {
      assert.equal(junto.how, 'ALONG');
      assert.equal(junto.along.id, alvo, 'saiu junto com a escolhida');
    }
  }
  const bloco = page.locator('.month-block', { has: page.getByRole('heading', { name: /^Revisadas/ }) });
  const linha = bloco.locator('.row', { has: page.locator('.row-desc > span:first-child', { hasText: /^Compra da jornada$/ }) });
  assert.ok(texto(await linha.innerText()).includes('sempre para'), 'a lista mostra a revisada com o como');
  assert.equal((await api(`/transactions/${alvo}`)).title, 'Compra da jornada', 'o nome digitado é desta transação');
  for (const p of await api('/payees')) {
    if (apelidos.has(p.id)) {
      assert.equal(p.nickname, apelidos.get(p.id), `o apelido de ${p.name} não muda`);
    }
  }

  await page.locator('.feedback').getByRole('button', { name: /Desfazer/ }).click();
  await page.getByText(`${revisadas.length} de ${total} revisados`).waitFor();
  await page.locator('.feedback').waitFor({ state: 'detached' });
  const desfeito = await api(`/review?month=${periodo}`);
  assert.deepEqual(desfeito.pending.map((i) => i.transaction.id), fila.map((i) => i.transaction.id), 'a fila voltou como era');
  assert.deepEqual(desfeito.reviewed.map((r) => r.transaction.id), revisadas, 'o desfazer tirou de "Revisadas"');
});

/** A conta da contrapartida única da transação. */
const categoria = (tx) => tx.entries.filter((e) => e.role === 'COUNTER').map((e) => e.accountId)[0];

jornada('mudar uma revisada na própria revisão e desfazer', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const fila = (await api(`/review?month=${periodo}`)).pending;
  const contas = await api('/accounts');
  const aberta = (c) => c && !c.archived && c.closedOn === null;
  const folhas = contas.filter(
    (c) => c.klass === 'EXPENSE' && c.parentId !== null && aberta(c) && aberta(contas.find((m) => m.id === c.parentId)),
  );
  assert.ok(folhas.length >= 2, 'a demonstração tem duas subcategorias de despesa');
  const [de, para] = folhas;
  const mae = contas.find((c) => c.id === para.parentId);
  // a decisão a mudar: "Sempre para", pela API
  const item = fila.find((i) => i.remember) ?? fila[0];
  const alvo = item.transaction.id;
  const decisao = await api(`/review/${alvo}`, { metodo: 'POST', corpo: { scope: item.remember ? 'PAYEE' : 'ONLY_THIS', accountId: de.id } });

  await abrir(page, `/revisar/${periodo}`);
  const bloco = page.locator('.month-block', { has: page.getByRole('heading', { name: /^Revisadas/ }) });
  await bloco.locator('.row').first().waitFor();
  const linha = (await api(`/review?month=${periodo}`)).reviewed.find((r) => r.transaction.id === alvo);
  await bloco.locator('.row', { hasText: linha.name }).first().click();
  const cartao = page.locator('.reviewed-card');
  await cartao.waitFor();
  assert.ok(await cartao.getByRole('button', { name: /Salvar alteração/ }).isDisabled(), 'sem mudança, não há o que salvar');

  const previa = page.waitForResponse((r) => r.url().endsWith(`/api/review/${alvo}/edit/preview`));
  const busca = cartao.locator('app-category-picker .search input');
  await busca.fill(`${mae.name.slice(0, 3)} ${para.name}`);
  await busca.press('Enter');
  const oQueMuda = await (await previa).json();
  const linhas = cartao.locator('.effect-lines li');
  await linhas.first().waitFor();
  assert.ok(texto(await linhas.first().innerText()).includes(`Esta: ${contas.find((c) => c.id === de.parentId).name} › ${de.name}`), 'o "Ao salvar" diz de onde sai esta');

  const salvou = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo}/edit`));
  await cartao.getByRole('button', { name: /Salvar alteração/ }).click();
  const mudanca = await (await salvou).json();
  assert.deepEqual(mudanca.along, oQueMuda.along.map((a) => a.id), 'foram junto as que a prévia dizia');
  assert.deepEqual(mudanca.leftTheQueue, oQueMuda.pending.map((a) => a.id), 'saíram da fila as que a prévia dizia');
  await page.locator('.feedback', { hasText: 'Alterado' }).waitFor();
  assert.equal(categoria(await api(`/transactions/${alvo}`)), para.id, 'esta foi para a nova');
  for (const id of mudanca.along) {
    assert.equal(categoria(await api(`/transactions/${id}`)), para.id, 'as que saíram junto também');
  }

  await page.locator('.feedback').getByRole('button', { name: /Desfazer/ }).click();
  await page.locator('.feedback').waitFor({ state: 'detached' });
  assert.equal(categoria(await api(`/transactions/${alvo}`)), de.id, 'o desfazer volta a decisão de antes');
  await api(`/history/${decisao.batchId}/undo`, { metodo: 'POST' });
});

jornada('escolher pelo palpite, que vem de para onde foram as do favorecido', async ({ page }) => {
  const [base, alvo] = doMesmoFavorecido((await api('/review')).pending);
  assert.ok(alvo, 'a demonstração tem duas saídas pendentes do mesmo favorecido');
  const periodo = alvo.transaction.date.slice(0, 7);
  const contas = await api('/accounts');
  const aberta = (c) => c && !c.archived && c.closedOn === null;
  const filha = contas.find((c) => c.klass === 'EXPENSE' && c.parentId !== null && aberta(c) && aberta(contas.find((m) => m.id === c.parentId)));
  const caminho = `${contas.find((c) => c.id === filha.parentId).name} › ${filha.name}`;
  // a base: uma do favorecido "Só esta" numa subcategoria
  const antes = await api(`/review/${base.transaction.id}`, { metodo: 'POST', corpo: { scope: 'ONLY_THIS', accountId: filha.id } });
  try {
    await abrir(page, `/revisar/${periodo}`);
    const bloco = page.locator('.month-block', { has: page.getByRole('heading', { name: /^A revisar/ }) });
    await bloco.locator('.row', { hasText: alvo.name }).first().click();
    const palpite = page.locator('.current .guess');
    await palpite.waitFor();
    assert.equal(texto(await palpite.innerText()), `${caminho} ↵`, 'o palpite é a subcategoria da outra');
    assert.equal(
      texto(await page.locator('.current .guess-why').innerText()),
      `A última de ${alvo.payeeName} foi ${caminho}.`,
      'o motivo diz de onde veio',
    );
    assert.ok(texto(await page.locator('.current .effect-head b').innerText()).includes(filha.name), 'o "Ao escolher" fala do palpite');

    // ↵ fora da busca escolhe o palpite: um gesto
    await page.evaluate(() => document.activeElement?.blur());
    const resposta = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo.transaction.id}`));
    await page.keyboard.press('Enter');
    const escolha = JSON.parse((await resposta).request().postData());
    assert.equal(escolha.accountId, filha.id, 'o ↵ grava o palpite');
    await page.locator('.feedback').waitFor();
    assert.equal(categoria(await api(`/transactions/${alvo.transaction.id}`)), filha.id);

    await page.locator('.feedback').getByRole('button', { name: /Desfazer/ }).click();
    await page.locator('.feedback').waitFor({ state: 'detached' });
    assert.ok((await api(`/transactions/${alvo.transaction.id}`)).pending, 'o desfazer devolve à fila');
  } finally {
    await api(`/history/${antes.batchId}/undo`, { metodo: 'POST' });
  }
});

jornada('definir uma regra com R na revisão: o diálogo decide pela revisão num lote só, a marca de revisada aparece e o desfazer volta', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const fila = (await api(`/review?month=${periodo}`)).pending;

  await abrir(page, `/revisar/${periodo}`);
  await page.locator('.current').waitFor();
  await page.keyboard.press('r');
  const dialogo = page.getByRole('dialog');
  await dialogo.waitFor();
  assert.ok(texto(await dialogo.locator('.origin').innerText()).length > 0, 'o diálogo mostra a transação de origem');
  assert.ok((await dialogo.locator('.bank').count()) > 0, 'e o que veio do banco');
  assert.ok(
    await dialogo.evaluate((el) => el.contains(document.activeElement) && document.activeElement !== el),
    'o foco vai à primeira condição',
  );

  // com o diálogo aberto, os atalhos da fila não respondem
  await page.keyboard.press('s');
  assert.equal((await api(`/review?month=${periodo}`)).pending.length, fila.length);

  // a categoria pelo card, e a regra decide pela revisão num lote só
  await dialogo.locator('app-category-picker .field').click();
  // a prévia com a categoria prova que o card já devolveu o rascunho novo antes do Ctrl+Enter
  const previa = page.waitForResponse(
    (r) => /\/api\/transactions\/\d+\/correction\/preview$/.test(r.url()) && JSON.parse(r.request().postData()).accountId,
  );
  await page.locator('.pop .row', { hasText: 'Fatura do cartão' }).click();
  await previa;
  await page.waitForFunction(() => ![...document.querySelectorAll('[role="dialog"] button')].find((b) => /Criar regra/.test(b.textContent))?.disabled);
  const resposta = page.waitForResponse((r) => r.request().method() === 'POST' && /\/api\/review\/\d+$/.test(r.url()));
  await page.keyboard.press('Control+Enter');
  const enviada = await resposta;
  const alvo = Number(enviada.url().match(/review\/(\d+)$/)[1]);
  const corpo = JSON.parse(enviada.request().postData());
  assert.equal(corpo.scope, 'RULE');

  assert.ok(corpo.accountId, 'a categoria escolhida no card vai na decisão');
  await dialogo.waitFor({ state: 'detached' });
  // a regra marca a escolhida como revisada, "por uma regra"
  const revisada = (await api(`/review?month=${periodo}`)).reviewed.find((i) => i.transaction.id === alvo);
  assert.equal(revisada?.how, 'RULE', 'a escolhida da regra está em Revisadas');
  await page.locator('.toast').getByRole('button', { name: /Desfazer/ }).click();
  await page.waitForResponse((r) => r.url().includes('/undo'));
  assert.ok((await api(`/transactions/${alvo}`)).pending, 'o desfazer devolve à fila');
});

// "Pede regra" (ADR-0039, ADR-0040): a cafeteria da demonstração teve 5 idas trocadas à mão, os lanches em Lanches e os
// 3 cafés (8,50 a 9,00) em Café, e um café está na fila. O cartão diz o motivo e R abre o diálogo com a regra proposta,
// que os 3 cafés sustentam (a faixa deles → Café).
jornada('a cafeteria pede regra: o cartão mostra o motivo e R abre o diálogo com a regra proposta', async ({ page }) => {
  const alvo = (await api('/review')).pending.find((i) => /GRAO DOURADO/.test(JSON.stringify(i.transaction)));
  assert.ok(alvo, 'a demonstração deixa uma ida à cafeteria na fila');
  const periodo = alvo.transaction.date.slice(0, 7);
  const sugestao = (await api(`/rules/suggestions?transactionId=${alvo.transaction.id}`)).find((s) => s.kind === 'NEEDS_RULE');
  assert.ok(sugestao, 'a API devolve a sugestão "pede regra"');

  await abrir(page, `/revisar/${periodo}`);
  await page.locator('.pending-desc', { hasText: /cafeteria/i }).first().click();
  const cartao = page.locator('.suggestion');
  // o card da transação aberta antes (a sugestão de outro favorecido) ainda está na tela até o clique valer: espera o texto da cafeteria
  await cartao.locator('.suggestion-text', { hasText: /5 à mão em 2 categorias diferentes/ }).waitFor();
  assert.match(texto(await cartao.locator('.suggestion-text').innerText()), /5 à mão em 2 categorias diferentes/);

  await page.locator('.define-rule').click();
  const dialogo = page.getByRole('dialog');
  await dialogo.getByText(/de R\$ 8,50 a R\$ 9,00 e saída/).waitFor();
  assert.match(texto(await dialogo.innerText()), /de R\$ 8,50 a R\$ 9,00 e saída/, 'o diálogo abre com a faixa da proposta');
  const valores = dialogo.locator('.cond', { hasText: 'Valor' }).locator('input');
  assert.deepEqual([await valores.nth(0).inputValue(), await valores.nth(1).inputValue()], ['8,50', '9,00']);
  assert.match(texto(await dialogo.locator('app-category-picker').innerText()), /Café/, 'e com a categoria dos 3 cafés');
  await page.keyboard.press('Escape');
  await dialogo.waitFor({ state: 'detached' });
});

// O mesmo favorecido em O que o Cofre aprendeu: a etiqueta, o motivo na linha aberta e "Criar regra" abrindo o editor
// com a mesma proposta da revisão (favorecido, valor e categoria).
jornada('a cafeteria em O que o Cofre aprendeu: a etiqueta "Regra sugerida" e o botão Criar regra abre o editor com a proposta', async ({ page }) => {
  await abrir(page, '/aprendido');
  const linha = page.locator('.list-row', { hasText: /cafeteria grao dourado/i }).first();
  assert.match(texto(await linha.innerText()), /Regra sugerida/);
  await linha.click();
  const aviso = page.locator('.alert', { hasText: /5 à mão em 2 categorias diferentes/ });
  await aviso.waitFor();
  await aviso.getByRole('button', { name: 'Criar regra' }).click();
  const editor = page.locator('.editor').last();
  await editor.waitFor();
  const nome = await editor.locator('.cond', { hasText: 'Favorecido' }).locator('input').first().inputValue();
  assert.match(nome, /cafeteria grao dourado/i, 'o editor abre com o favorecido na condição');
  assert.equal(await editor.locator('.cond', { hasText: 'Valor' }).locator('input').first().inputValue(), '8,50', 'e com a faixa da proposta');
  assert.match(texto(await editor.locator('app-category-picker').innerText()), /Café/, 'e com a categoria dos 3 cafés');
});
