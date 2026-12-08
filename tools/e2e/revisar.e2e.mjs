// Classificar uma transação na Revisão e desfazer: a fila, o progresso e o livro andam e voltam; escolher grava
// só esta (sem Lembrar nem "Ao escolher", #376) e só ela sai da fila; o nome digitado fica na transação e não
// mexe no apelido do favorecido (ADR-0033, item 2); a escolhida vai para "Revisadas" com o como, e o
// desfazer a devolve (item 4); mudar uma
// revisada no cartão dela grava o que o "Ao salvar" dizia, e o desfazer volta (item 5); o palpite vem de
// para onde foram as do favorecido, com o motivo, e o ↵ o escolhe (#262).
import assert from 'node:assert/strict';

import { abrir, api, doMesmoFavorecido, filaPendente, jornadas, texto, buscarCategoria } from './suporte.mjs';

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
  assert.equal(await page.locator('.current .remember').count(), 0, 'a pendente não tem Lembrar');
  assert.equal(await page.locator('.current .effect').count(), 0, 'nem a caixa "Ao escolher"');

  // o nome desta transação (T)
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
  await buscarCategoria(page, busca, `${mae.name.slice(0, 3)} ${filha.name}`);
  const marcada = page.locator('.current .row.active');
  assert.ok(texto(await marcada.innerText()).includes(`${mae.name} › ${filha.name}`), 'o ↵ vai na subcategoria achada');
  const resposta = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo}`));
  await busca.press('Enter');
  const decisao = await (await resposta).json();
  assert.deepEqual(decisao.leftTheQueue, [], 'escolher grava só esta: nenhuma outra sai da fila');
  const sairam = 1;

  await page.locator('.feedback').waitFor();
  await page.getByText(`${revisadas.length + sairam} de ${total} revisados`).waitFor();
  const depois = await api(`/review?month=${periodo}`);
  assert.ok(!depois.pending.some((item) => item.transaction.id === alvo), 'a transação saiu da fila da API');
  assert.equal(depois.pending.length, fila.length - sairam);
  // a escolhida está em "Revisadas", com o como
  const escolhida = depois.reviewed.find((r) => r.transaction.id === alvo);
  assert.equal(escolhida?.how, 'ONLY_THIS', 'a escolhida ficou "só esta"');
  const bloco = page.locator('.month-block', { has: page.getByRole('heading', { name: /^Revisadas/ }) });
  const linha = bloco.locator('.row', { has: page.locator('.row-desc > span:first-child', { hasText: /^Compra da jornada$/ }) });
  assert.ok(texto(await linha.innerText()).includes('só esta'), 'a lista mostra a revisada com o como');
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
  // a decisão a mudar: "só esta", pela API
  const item = fila.find((i) => i.payeeName) ?? fila[0];
  const alvo = item.transaction.id;
  const decisao = await api(`/review/${alvo}`, { metodo: 'POST', corpo: { scope: 'ONLY_THIS', accountId: de.id } });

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
  await buscarCategoria(page, busca, `${mae.name.slice(0, 3)} ${para.name}`);
  await busca.press('Enter');
  const oQueMuda = await (await previa).json();
  const linhas = cartao.locator('.effect-lines li');
  await linhas.first().waitFor();
  assert.ok(texto(await linhas.first().innerText()).includes(`Esta: ${contas.find((c) => c.id === de.parentId).name} › ${de.name}`), 'o "Ao salvar" diz de onde sai esta');

  const salvou = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${alvo}/edit`));
  await cartao.getByRole('button', { name: /Salvar alteração/ }).click();
  const mudanca = await (await salvou).json();
  assert.equal(mudanca.along, undefined, 'a mudança é só desta');
  assert.equal(oQueMuda.pending, undefined, 'a prévia não fala de pendentes');
  // o aviso diz o que o back gravou (#476): de qual categoria para qual, só desta vez
  assert.equal(mudanca.outcome.fromAccountId, de.id, 'o back diz de onde esta saiu');
  assert.equal(mudanca.outcome.accountId, para.id, 'e para onde foi');
  const aviso = page.locator('.feedback', { hasText: 'Só desta vez' });
  await aviso.waitFor();
  assert.match(texto(await aviso.locator('strong').innerText()), new RegExp(`: .*${de.name} → .*${para.name}\\.$`));
  assert.equal(categoria(await api(`/transactions/${alvo}`)), para.id, 'esta foi para a nova');
  assert.equal(await cartao.locator('app-segmented').count(), 0, 'a revisada não tem Lembrar');

  await page.locator('.feedback').getByRole('button', { name: /Desfazer/ }).click();
  await page.locator('.feedback').waitFor({ state: 'detached' });
  assert.equal(categoria(await api(`/transactions/${alvo}`)), de.id, 'o desfazer volta a decisão de antes');
  await api(`/history/${decisao.changeSetId}/undo`, { metodo: 'POST' });
});

jornada('escolher pelo palpite, que vem de para onde foram as do favorecido', async ({ page }) => {
  const [base, alvo] = doMesmoFavorecido(await filaPendente());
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
      `A última deste favorecido foi ${caminho}.`,
      'o motivo diz de onde veio',
    );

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
    await api(`/history/${antes.changeSetId}/undo`, { metodo: 'POST' });
  }
});

jornada('criar uma regra com R na revisão: o diálogo decide pela revisão numa alteração só, a marca de revisada aparece e o desfazer volta', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  const fila = (await api(`/review?month=${periodo}`)).pending;

  await abrir(page, `/revisar/${periodo}`);
  await page.locator('.current').waitFor();
  await page.keyboard.press('r');
  const dialogo = page.getByRole('dialog');
  await dialogo.waitFor();
  assert.equal(texto(await dialogo.getByRole('heading').first().innerText()), 'Criar regra', 'o diálogo se chama "Criar regra"');
  assert.ok(texto(await dialogo.locator('.origin').innerText()).length > 0, 'o diálogo mostra a transação de origem');
  assert.ok((await dialogo.locator('.bank').count()) > 0, 'e o que veio do banco');
  assert.ok(
    await dialogo.evaluate((el) => el.contains(document.activeElement) && document.activeElement !== el),
    'o foco vai à primeira condição',
  );

  // com o diálogo aberto, os atalhos da fila não respondem
  await page.keyboard.press('s');
  assert.equal((await api(`/review?month=${periodo}`)).pending.length, fila.length);

  // a categoria pelo card, e a regra decide pela revisão numa alteração só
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
  const alvo = (await filaPendente()).find((i) => /GRAO DOURADO/.test(JSON.stringify(i.transaction)));
  assert.ok(alvo, 'a demonstração deixa uma ida à cafeteria na fila');
  const periodo = alvo.transaction.date.slice(0, 7);
  const sugestao = (await api(`/rules/suggestions?transactionId=${alvo.transaction.id}`)).find((s) => s.kind === 'NEEDS_RULE');
  assert.ok(sugestao, 'a API devolve a sugestão "pede regra"');

  await abrir(page, `/revisar/${periodo}`);
  await page.locator('.month-block', { has: page.getByRole('heading', { name: /^A revisar/ }) }).locator('.row-desc', { hasText: /cafeteria/i }).first().click();
  const cartao = page.locator('.suggestion');
  // o card da transação aberta antes (a sugestão de outro favorecido) ainda está na tela até o clique valer: espera o texto da cafeteria
  await cartao.locator('.suggestion-text', { hasText: /5 à mão em 2 categorias diferentes/ }).waitFor();
  assert.match(texto(await cartao.locator('.suggestion-text').innerText()), /5 à mão em 2 categorias diferentes/);

  await page.locator('.suggestion .create-rule').click();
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
  const linha = page.locator('.list-row', { hasText: /cafeteria gr[aã]o dourado/i }).first();
  assert.match(texto(await linha.innerText()), /Regra sugerida/);
  await linha.click();
  const aviso = page.locator('.alert', { hasText: /5 à mão em 2 categorias diferentes/ });
  await aviso.waitFor();
  await aviso.getByRole('button', { name: 'Criar regra' }).click();
  const editor = page.locator('.editor').last();
  await editor.waitFor();
  // a cafeteria é cadastrada (sem categoria, para ter o nome do CNPJ): a condição é "é o cadastrado", com o favorecido no seletor
  // o nome do escolhido vem do servidor pelo id (#573)
  await editor.locator('.cond', { hasText: 'Favorecido' }).locator('app-payee-picker .field b').waitFor();
  const nome = await editor.locator('.cond', { hasText: 'Favorecido' }).locator('app-payee-picker .field-value').innerText();
  assert.match(nome, /cafeteria gr[aã]o dourado/i, 'o editor abre com o favorecido na condição');
  assert.equal(await editor.locator('.cond', { hasText: 'Valor' }).locator('input').first().inputValue(), '8,50', 'e com a faixa da proposta');
  assert.match(texto(await editor.locator('app-category-picker').innerText()), /Café/, 'e com a categoria dos 3 cafés');
});

// A fila de um mês com mais pendentes que uma página (#558, etapa 2): "A revisar" mostra 50 por vez, com a paginação no
// fim, na ordem da fila; decidir a última pendente da página abre a próxima, e a lista vai junto. As pendentes são
// lançadas à mão num mês antes da demonstração e desfeitas no fim, para as outras jornadas acharem a demo como era.
jornada('a fila com mais de uma página: a paginação no fim de "A revisar" e decidir a última da página leva à próxima', async ({ page }) => {
  const periodo = '2025-01';
  const conta = (await api('/accounts')).find((c) => c.klass === 'ASSET' && c.type === 'CHECKING');
  assert.ok(conta, 'a demonstração tem uma conta corrente acompanhada');
  const alteracoes = [];
  try {
    for (let i = 1; i <= 55; i++) {
      const lancada = await api('/transactions', {
        metodo: 'POST',
        corpo: { accountId: conta.id, amount: -(10 + i), postedOn: `${periodo}-15`, description: `Compra paginada ${i}` },
      });
      alteracoes.push(lancada.changeSetId);
    }
    const fila = (await api(`/review?month=${periodo}`)).pending;
    assert.equal(fila.length, 55);

    await abrir(page, `/revisar/${periodo}`);
    const bloco = page.locator('.month-block', { has: page.getByRole('heading', { name: /^A revisar/ }) });
    await bloco.getByRole('heading', { name: 'A revisar · 55' }).waitFor();
    assert.equal(await bloco.locator('.row').count(), 50, 'a primeira página tem 50');
    const paginas = bloco.locator('app-pagination');
    assert.deepEqual((await paginas.locator('button').allInnerTexts()).map(texto), ['‹', '1', '2', '›']);

    await paginas.getByRole('button', { name: '2', exact: true }).click();
    await bloco.locator('.row-desc', { hasText: /^Compra paginada 51$/ }).waitFor();
    assert.equal(await bloco.locator('.row').count(), 5, 'a segunda página tem o resto');
    assert.deepEqual(
      (await bloco.locator('.row-desc').allInnerTexts()).map(texto),
      fila.slice(50).map((item) => texto(item.name)),
      'na ordem da fila',
    );
    await paginas.getByRole('button', { name: '1', exact: true }).click();
    await bloco.locator('.row-desc', { hasText: /^Compra paginada 50$/ }).waitFor();

    // a última pendente da primeira página
    await bloco.locator('.row').nth(49).click();
    const nome = page.getByRole('textbox', { name: 'Nome desta transação' });
    await page.waitForFunction(() => document.querySelector('.current .name-input')?.value === 'Compra paginada 50');
    const contas = await api('/accounts');
    const despesa = contas.find((c) => c.klass === 'EXPENSE' && c.parentId === null && !c.archived && c.closedOn === null && c.system === null);
    assert.ok(despesa, 'a demonstração tem uma categoria de despesa');
    await page.keyboard.press('/');
    const busca = page.locator('.current app-category-picker .search input');
    await buscarCategoria(page, busca, despesa.name);
    const resposta = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/review/${fila[49].transaction.id}`));
    await busca.press('Enter');
    const decisao = await (await resposta).json();
    alteracoes.push(decisao.changeSetId);

    await bloco.getByRole('heading', { name: 'A revisar · 54' }).waitFor();
    await page.waitForFunction(() => document.querySelector('.current .name-input')?.value === 'Compra paginada 51');
    assert.equal(texto(await nome.inputValue()), 'Compra paginada 51', 'o cartão abre a próxima');
    const ativa = bloco.locator('.row[aria-current="true"]');
    assert.equal(texto(await ativa.locator('.row-desc').innerText()), 'Compra paginada 51', 'e a lista mostra ela aberta');
  } finally {
    for (const id of alteracoes.reverse()) {
      await api(`/history/${id}/undo`, { metodo: 'POST', corpo: {} });
    }
  }
  assert.equal((await api(`/review?month=${periodo}`)).pending.length, 0, 'a demo voltou como era');
});
