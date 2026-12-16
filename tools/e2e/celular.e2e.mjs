// A casca do celular (#627, docs/plan/celular.md, etapa 3): em 390px, sem barra lateral; o topo com o seletor de mês
// e o olho, e as abas Mês, Revisar e Explorar embaixo. O voltar do Android fecha o painel antes de sair da tela. A
// folha de correção (etapa 4) e a Revisar no toque (etapa 6) também ficam aqui.
import assert from 'node:assert/strict';

import AxeBuilder from '@axe-core/playwright';

import { jornadasDosAtalhos } from './atalhos-do-mes.mjs';
import { BASE, abrir, api, brl, jornadas, mesFechado, texto } from './suporte.mjs';

const jornada = jornadas({ celular: true });

const aba = (page, nome) => page.locator('app-tab-bar a.tab', { hasText: nome });

/** Abre a primeira transação do Mês: a categoria e, se ela tem subcategorias, a primeira delas. */
async function abrirTransacao(page) {
  const transacao = page.locator('button.tx').first();
  if (!(await transacao.isVisible())) {
    if ((await page.locator('.bar-row.open').count()) === 0) await page.locator('.bar-btn').first().tap();
    const parte = page.locator('.part-btn').first();
    if (await parte.waitFor({ timeout: 2_000 }).then(() => true, () => false)) {
      if ((await parte.getAttribute('aria-expanded')) !== 'true') await parte.tap();
    }
  }
  await transacao.tap();
}

jornada('no celular, o app abre no Mês, sem a barra lateral, com o topo e as três abas', async ({ page }) => {
  await abrir(page, '/');
  assert.match(new URL(page.url()).pathname, /^\/mes/, 'a página inicial do celular é o Mês');
  assert.equal(await page.locator('aside.sidebar').count(), 0);
  assert.ok(await page.locator('app-top-bar app-privacy-toggle').isVisible(), 'o olho no topo');
  assert.ok(await page.locator('app-top-bar app-month-switcher .switcher').isVisible(), 'o seletor de mês no topo');
  assert.equal(await page.locator('main.content app-page-header app-month-switcher').isVisible(), false, 'sem o seletor repetido');
  assert.deepEqual(await page.locator('app-tab-bar a.tab .label').allInnerTexts(), ['Mês', 'Revisar', 'Explorar']);
  assert.equal(await aba(page, 'Mês').getAttribute('aria-current'), 'page');
  // alvos de 44px e nada passando da largura
  for (const alvo of await page.locator('app-tab-bar a.tab, app-top-bar button').all()) {
    const caixa = await alvo.boundingBox();
    if (caixa) assert.ok(caixa.height >= 44 && caixa.width >= 44, `alvo pequeno: ${await alvo.innerText()} ${JSON.stringify(caixa)}`);
  }
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura');
});

jornada('as três abas levam às três telas', async ({ page }) => {
  await abrir(page, `/mes/${await mesFechado()}`);

  await aba(page, 'Explorar').tap();
  await page.waitForURL('**/explorar');
  await page.getByRole('heading', { name: 'Explorar' }).waitFor();
  assert.equal(await aba(page, 'Explorar').getAttribute('aria-current'), 'page');
  await page.locator('app-explore-card', { hasText: 'Transações' }).waitFor();
  await page.locator('a[href="/sistema"]').waitFor();

  await aba(page, 'Mês').tap();
  await page.waitForURL(/\/mes/);
  await page.getByText('Gasto do dia a dia', { exact: true }).waitFor();

  await aba(page, 'Explorar').tap();
  await page.waitForURL('**/explorar');
  await aba(page, 'Revisar').tap();
  await page.waitForURL(/\/revisar/);
  await page.locator('app-review-page, .topbar').first().waitFor();
});

jornada('o número do Revisar é o total de pendências do /api/overview', async ({ page }) => {
  const total = (await api('/overview')).toReview.reduce((soma, r) => soma + r.count, 0);
  await abrir(page, '/mes');
  const numero = aba(page, 'Revisar').locator('.count');
  if (total === 0) {
    assert.equal(await numero.count(), 0, 'sem pendências, sem número');
  } else {
    assert.equal((await numero.innerText()).trim(), String(total));
  }
});

jornada('abrir uma transação e dar "voltar" fecha o painel sem sair do Mês', async ({ page }) => {
  const periodo = await mesFechado();
  await abrir(page, `/mes/${periodo}`);
  await abrirTransacao(page);
  const painel = page.locator('[aria-label="Corrigir transação"]');
  await painel.waitFor();

  await page.evaluate(() => history.back());
  await painel.waitFor({ state: 'detached' });
  assert.equal(new URL(page.url()).pathname, `/mes/${periodo}`, 'continua no Mês');

  // fechar pelo × tira a entrada do voltar: o histórico volta à do Mês, sem passo vazio
  await abrirTransacao(page);
  await painel.waitFor();
  await painel.getByRole('button', { name: 'Fechar' }).first().tap();
  await painel.waitFor({ state: 'detached' });
  await page.waitForFunction(() => history.state?.cofreCamada === undefined);
  assert.equal(new URL(page.url()).pathname, `/mes/${periodo}`);
});

jornada('a casca do celular não tem violação grave de acessibilidade', async ({ page }) => {
  await abrir(page, `/mes/${await mesFechado()}`);
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).include('app-top-bar').include('app-tab-bar').analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);
});

// O Explorar (#627, etapa 7): a busca e um cartão vivo por tela.

/** Espera todo cartão do Explorar sair do esqueleto. */
async function cartoesProntos(page) {
  await page.locator('app-explore-card').first().waitFor();
  await page.waitForFunction(() => document.querySelectorAll('app-explore-card a[aria-busy]').length === 0, null, { timeout: 10_000 });
}

/** Sem acento e em minúsculas, como a pessoa digitaria. */
const semAcento = (t) => t.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

jornada('no Explorar, cada cartão leva à tela dele, e o tempo até o último aparecer é medido', async ({ page }) => {
  const inicio = Date.now();
  await page.goto(`${BASE}/explorar`);
  await cartoesProntos(page);
  // a medida que o handoff da etapa 7 pede (a rota de resumo só vira issue acima de 1 s)
  console.log(`# Explorar: o último cartão apareceu em ${Date.now() - inicio} ms`);

  const destinos = [
    ['Transações', /^\/transacoes\/\d{4}-\d{2}$/],
    ['Recorrentes', /^\/recorrentes\/\d{4}-\d{2}$/],
    ['Tendências', /^\/tendencias$/],
    ['Contas', /^\/contas$/],
    ['Categorias', /^\/categorias$/],
    ['O que o Cofre aprendeu', /^\/aprendido$/],
  ];
  for (const [nome, caminho] of destinos) {
    await abrir(page, '/explorar');
    const cartao = page.locator('app-explore-card').filter({ has: page.locator('.label', { hasText: nome }) });
    const caixa = await cartao.locator('a').boundingBox();
    assert.ok(caixa.height >= 44 && caixa.width >= 44, `alvo pequeno: ${nome}`);
    await cartao.locator('a').tap();
    await page.waitForURL((url) => caminho.test(url.pathname));
  }
  await abrir(page, '/explorar');
  await page.locator('a[href="/sistema"]').tap();
  await page.waitForURL('**/sistema');
});

jornada('o total do cartão Transações bate com o /api/month, e os cartões respeitam o olho', async ({ page }) => {
  const { lastMonth } = await api('/overview');
  const mes = await api(`/month/${lastMonth}`);
  await abrir(page, '/explorar');
  await cartoesProntos(page);
  const transacoes = page.locator('app-explore-card').filter({ has: page.locator('.label', { hasText: 'Transações' }) });
  assert.equal(texto(await transacoes.locator('.value').innerText()), brl(mes.spent.total));
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura');

  await page.locator('app-top-bar app-privacy-toggle button').tap();
  await transacoes.locator('.value', { hasText: '••••' }).waitFor();
  assert.doesNotMatch(await page.locator('.cards').innerText(), /\d,\d{2}/, 'nenhum valor em reais à vista');
  const categorias = page.locator('app-explore-card').filter({ has: page.locator('.label', { hasText: 'Categorias' }) });
  assert.match(await categorias.locator('.value').innerText(), /^\d+ categorias?$/, 'as contagens ficam');
  await page.locator('app-top-bar app-privacy-toggle button').tap();
});

jornada('a busca do Explorar acha a categoria (sem acento) e a transação do mês', async ({ page }) => {
  const { lastMonth } = await api('/overview');
  const fim = new Date(Date.UTC(+lastMonth.slice(0, 4), +lastMonth.slice(5, 7), 0)).toISOString().slice(0, 10);
  const { transactions } = await api(`/transactions/search?from=${lastMonth}-01&to=${fim}`);
  const comNome = transactions.find((r) => r.name);
  const grupo = (await api(`/month/${lastMonth}`)).spending.find((g) => g.accountId !== null);
  const [categoria] = (await api(`/accounts?ids=${grupo.accountId}`)).filter((c) => c.id === grupo.accountId);
  await abrir(page, '/explorar');

  // a categoria, digitada sem acento e em minúsculas
  const busca = page.locator('app-search-field input');
  let respostas = Promise.all([
    page.waitForResponse((r) => r.url().includes('/api/accounts/options/search')),
    page.waitForResponse((r) => r.url().includes('/api/transactions/search')),
  ]);
  await busca.fill(semAcento(categoria.name));
  await respostas;
  const achada = page.locator('nav a.row', { hasText: categoria.name }).first();
  await achada.waitFor();
  assert.match(await achada.getAttribute('href'), new RegExp(`^/transacoes/${lastMonth}\\?categoria=\\d+$`));

  // a transação, por uma palavra do nome dela
  const palavra = comNome.name.split(/\s+/).find((p) => p.length >= 4) ?? comNome.name;
  respostas = page.waitForResponse((r) => r.url().includes('/api/transactions/search'));
  await busca.fill(palavra);
  await respostas;
  const linhas = page.locator('button.tx');
  await linhas.first().waitFor();
  assert.ok((await linhas.count()) <= 5, 'até 5 transações');

  const resultado = await new AxeBuilder({ page }).analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);

  await page.locator('a.see-all').tap();
  await page.waitForURL((url) => url.pathname === `/transacoes/${lastMonth}` && url.searchParams.get('busca') === palavra);
  assert.equal(await page.locator('app-search-field input').inputValue(), palavra);
});

jornada('o Explorar não tem violação grave de acessibilidade', async ({ page }) => {
  await abrir(page, '/explorar');
  await cartoesProntos(page);
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);
});

// A folha de correção (#627, etapa 4): no celular, o painel da transação sobe de baixo com "Para onde foi?" no topo.

const folha = (page) => page.locator('app-side-panel.sheet[aria-label="Corrigir transação"]');

/** Um mês com pendentes que têm palpite na revisão (a mesma heurística da folha). */
async function mesComPalpite() {
  for (const { period } of (await api('/overview')).toReview) {
    const fila = (await api(`/review?month=${period}`)).pending;
    if (fila.some((item) => item.guesses.length > 0)) return period;
  }
  return null;
}

/** Abre as pendentes do mês (a barra sem categoria) e devolve as linhas delas. */
async function pendentesDoMes(page, periodo) {
  await abrir(page, `/mes/${periodo}`);
  const barra = page.locator('.bar-btn:has(.bar-name.uncategorized)');
  await barra.tap();
  const linhas = page.locator('.bar-row.open button.tx');
  await linhas.first().waitFor();
  return linhas;
}

/** Toca nas pendentes até a folha de uma ter palpite; devolve o id dela. */
async function abrirPendenteComPalpite(page, linhas) {
  const total = await linhas.count();
  for (let i = 0; i < total; i++) {
    const palpites = page.waitForResponse((r) => /\/api\/transactions\/\d+\/guesses$/.test(r.url()));
    await linhas.nth(i).tap();
    const resposta = await palpites;
    await page.locator('.where').waitFor();
    if ((await resposta.json()).length > 0) {
      await page.locator('.where .guess:not(.other)').first().waitFor();
      return Number(new URL(resposta.url()).pathname.split('/').at(-2));
    }
    await folha(page).getByRole('button', { name: 'Fechar' }).tap();
    await folha(page).waitFor({ state: 'detached' });
  }
  throw new Error('nenhuma pendente do mês com palpite');
}

jornada('na folha, tocar no primeiro palpite classifica: o Mês atualiza e a pendência sai do contador', async ({ page }) => {
  const periodo = await mesComPalpite();
  assert.ok(periodo, 'a demonstração tem pendente com palpite');
  const antes = (await api('/overview')).toReview.reduce((soma, r) => soma + r.count, 0);
  const linhas = await pendentesDoMes(page, periodo);
  const id = await abrirPendenteComPalpite(page, linhas);
  assert.ok(await folha(page).isVisible());
  assert.equal(await page.locator('.where-title').innerText(), 'Para onde foi?');
  const botoes = page.locator('.where .guess:not(.other)');
  assert.ok((await botoes.count()) <= 3, 'até 3 palpites');
  const categoria = texto(await botoes.first().locator('.guess-label').innerText());
  for (const alvo of await page.locator('.where .guess').all()) {
    const caixa = await alvo.boundingBox();
    assert.ok(caixa.height >= 44, `alvo pequeno: ${await alvo.innerText()}`);
  }
  // o "Fora da rotina": o botão tem os 44px de toque, e a marca dentro dele é o quadrado de 16px (#649)
  const foraDaRotina = folha(page).locator('.extra-btn');
  assert.ok((await foraDaRotina.boundingBox()).height >= 44, 'o "Fora da rotina" com alvo de 44px');
  const marca = await foraDaRotina.locator('.checkbox').boundingBox();
  assert.deepEqual([Math.round(marca.width), Math.round(marca.height)], [16, 16], `a marca é o quadrado de 16px: ${JSON.stringify(marca)}`);
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura');

  const salvo = page.waitForResponse((r) => r.url().endsWith(`/api/transactions/${id}/correction`) && r.request().method() === 'POST');
  await botoes.first().tap();
  assert.ok((await salvo).ok());
  await folha(page).waitFor({ state: 'detached' });
  const aviso = page.locator('app-toast .toast');
  await aviso.waitFor();
  assert.ok((await aviso.innerText()).includes(categoria.split(' › ').at(-1)), 'o aviso diz a categoria');
  assert.equal((await api(`/transactions/${id}`)).pending, false, 'a transação saiu da fila');
  const contador = aba(page, 'Revisar').locator('.count');
  await page.waitForFunction(
    ([seletor, esperado]) => (document.querySelector(seletor)?.textContent?.trim() ?? '0') === String(esperado),
    ['app-tab-bar a.tab[href="/revisar"] .count', antes - 1],
  );
  if (antes - 1 > 0) assert.equal((await contador.innerText()).trim(), String(antes - 1));

  // o Desfazer do aviso devolve a pendente (e a demonstração fica como estava para as outras jornadas)
  await aviso.getByRole('button', { name: 'Desfazer' }).tap();
  await page.waitForFunction(async (tx) => (await (await fetch(`/api/transactions/${tx}`)).json()).pending, id);
});

jornada('o voltar fecha a folha da categoria e depois a folha, sem sair do Mês', async ({ page }) => {
  const periodo = await mesComPalpite();
  const linhas = await pendentesDoMes(page, periodo);
  await linhas.first().tap();
  await folha(page).waitFor();
  await page.locator('.where .guess.other').tap();
  const categorias = page.locator('app-dialog[role="presentation"]', { has: page.locator('app-category-picker.sheet') });
  await categorias.waitFor();
  await categorias.locator('.sheet-body .row').first().waitFor(); // a lista à vista, sem abrir nada

  await page.evaluate(() => history.back());
  await categorias.waitFor({ state: 'detached' });
  assert.ok(await folha(page).isVisible(), 'a folha continua');

  await page.evaluate(() => history.back());
  await folha(page).waitFor({ state: 'detached' });
  assert.equal(new URL(page.url()).pathname, `/mes/${periodo}`, 'continua no Mês');
});

jornada('a folha aberta não tem violação grave de acessibilidade', async ({ page }) => {
  const linhas = await pendentesDoMes(page, await mesComPalpite());
  await linhas.first().tap();
  await folha(page).waitFor();
  await page.locator('.where').waitFor();
  await page.waitForLoadState('networkidle');
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).include('app-side-panel').analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);
});

// Puxar a folha para baixo (#643): pela alça ou pelo topo fecha; soltar cedo devolve; o corpo rola sem arrastar; com
// alteração não salva, a folha volta ao lugar.

/**
 * Arrasta um dedo de verdade (eventos de toque do Chromium) na vertical, devagar, e para antes de soltar. Devolve quanto
 * a folha tinha descido logo antes de soltar (px).
 */
async function arrastar(page, x, de, ate, { passos = 10, intervalo = 40 } = {}) {
  const cdp = await page.context().newCDPSession(page);
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y: de }] });
  for (let i = 1; i <= passos; i++) {
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y: de + ((ate - de) * i) / passos }] });
    await page.waitForTimeout(intervalo);
  }
  await page.waitForTimeout(150); // parado: solta sem velocidade, só a distância decide
  const desceu = await page.evaluate(() => {
    const el = document.querySelector('app-side-panel.sheet');
    return el ? new DOMMatrix(getComputedStyle(el).transform).m42 : 0;
  });
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
  await cdp.detach();
  return desceu;
}

/** Abre a primeira transação do Mês como folha e devolve a caixa dela e o centro da alça. */
async function folhaAberta(page) {
  await abrir(page, `/mes/${await mesFechado()}`);
  await abrirTransacao(page);
  await folha(page).waitFor();
  await page.locator('.sheet .name-input').waitFor();
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const caixa = await folha(page).boundingBox();
  const alca = await folha(page).locator('.handle').boundingBox();
  assert.ok(alca.height >= 44, `a alça tem 44px de toque: ${alca.height}`);
  return { caixa, x: alca.x + alca.width / 2, y: alca.y + alca.height / 2 };
}

/** A folha voltou ao lugar (sem deslocamento) e continua aberta. */
async function noLugar(page) {
  await page.waitForFunction(() => {
    const el = document.querySelector('app-side-panel.sheet');
    return el !== null && el.style.transform === '' && getComputedStyle(el).transform === 'none';
  });
  assert.ok(await folha(page).isVisible(), 'a folha continua aberta');
}

jornada('puxar a folha pela alça fecha, libera o voltar e devolve o foco à linha', async ({ page }) => {
  const periodo = await mesFechado();
  const { caixa, x, y } = await folhaAberta(page);
  await arrastar(page, x, y, y + caixa.height * 0.5);
  await folha(page).waitFor({ state: 'detached' });
  await page.waitForFunction(() => history.state?.cofreCamada === undefined);
  assert.equal(new URL(page.url()).pathname, `/mes/${periodo}`, 'continua no Mês');
  assert.ok(await page.evaluate(() => document.activeElement?.matches('button.tx') ?? false), 'o foco volta para a linha');

  // pelo topo (a linha da data e do favorecido) também
  await abrirTransacao(page);
  await folha(page).waitFor();
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const meta = await folha(page).locator('.meta').boundingBox();
  await arrastar(page, meta.x + 20, meta.y + meta.height / 2, meta.y + caixa.height * 0.5);
  await folha(page).waitFor({ state: 'detached' });
});

jornada('soltar a folha antes do limite a devolve; rolar o corpo não a arrasta', async ({ page }) => {
  const { caixa, x, y } = await folhaAberta(page);
  assert.ok((await arrastar(page, x, y, y + caixa.height * 0.15)) > 40, 'a folha acompanha o dedo');
  await noLugar(page);

  const corpo = await folha(page).locator('.body').boundingBox();
  assert.equal(await arrastar(page, corpo.x + corpo.width / 2, corpo.y + 40, corpo.y + corpo.height - 10), 0, 'o corpo não arrasta');
  await noLugar(page);
});

jornada('com alteração não salva, puxar não fecha: a folha volta ao lugar, sem achado grave do axe', async ({ page }) => {
  const { caixa, x, y } = await folhaAberta(page);
  await page.locator('.sheet .name-input').fill('Nome de teste da folha');
  assert.ok((await arrastar(page, x, y, y + caixa.height * 0.6)) > caixa.height / 3, 'passou do limite');
  await noLugar(page);
  assert.equal(await page.locator('.sheet .name-input').inputValue(), 'Nome de teste da folha', 'a alteração continua');

  const resultado = await new AxeBuilder({ page }).include('app-side-panel').analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);

  // o × continua descartando, como hoje
  await folha(page).getByRole('button', { name: 'Fechar' }).tap();
  await folha(page).waitFor({ state: 'detached' });
});

jornadasDosAtalhos(jornada, { largura: '390px', toque: true });

// A Revisar no toque (#627, etapa 6): um cartão por vez, o palpite em destaque, "Outra categoria…" numa folha, o
// progresso, o aviso com Desfazer e "Tudo revisado." no fim, sem tecla nenhuma. Nenhum mês da demonstração tem palpite
// em todas as pendentes: zerar um mês toca no palpite quando há e, sem ele, em "Outra categoria…" e numa categoria.

/** A resposta da classificação de uma pendente na revisão. */
const classificou = (page) => page.waitForResponse((r) => r.request().method() === 'POST' && /\/api\/review\/\d+$/.test(r.url()));

/** Desfaz pela API, da última para a primeira: a demonstração fica como estava para as outras jornadas. */
async function desfazer(alteracoes) {
  for (const id of [...alteracoes].reverse()) await api(`/history/${id}/undo`, { metodo: 'POST' });
}

/** Os alvos do cartão têm 44px de altura, e nada passa da largura. */
async function conferirAlvos(page) {
  for (const alvo of await page.locator('.current button:visible').all()) {
    const caixa = await alvo.boundingBox();
    assert.ok(caixa.height >= 44, `alvo pequeno: ${await alvo.innerText()} ${JSON.stringify(caixa)}`);
  }
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'nada passa da largura');
}

jornada('a Revisar zera um mês só no toque, com o progresso e "Tudo revisado.", e o número da aba Revisar acompanha', async ({ page }) => {
  const meses = (await api('/overview')).toReview;
  const { period: periodo, count } = [...meses].sort((a, b) => a.count - b.count)[0];
  const antes = meses.reduce((soma, r) => soma + r.count, 0);
  const mes = await api(`/review?month=${periodo}`);
  const total = mes.pending.length + mes.reviewed.length;
  const alteracoes = [];
  try {
    await abrir(page, `/revisar/${periodo}`);
    const progresso = page.locator('.phone-progress .progress-text');
    assert.equal(texto(await progresso.innerText()), `${mes.reviewed.length} de ${total} revisados`);
    assert.equal(await page.locator('kbd:visible').count(), 0, 'nenhuma tecla à vista');
    await conferirAlvos(page);

    // até o mês acabar: uma classificação pode tirar mais de uma da fila (`leftTheQueue`)
    for (let vez = 0; vez < mes.pending.length; vez++) {
      if ((await page.locator('.current').count()) === 0) break;
      const resposta = classificou(page);
      if ((await page.locator('.current .guess').count()) > 0) {
        await page.locator('.current .guess').tap();
      } else {
        await page.locator('.current .other').tap();
        const folhaDaCategoria = page.locator('app-dialog', { has: page.locator('app-category-picker.sheet') });
        // os grupos vêm fechados: toca no primeiro (que abre o grupo, ou escolhe a categoria sem subcategoria) e, se
        // ele abriu, na primeira subcategoria
        await folhaDaCategoria.locator('.sheet-body .row').first().tap();
        if (await folhaDaCategoria.locator('.sheet-body .row.sub').first().waitFor({ timeout: 2_000 }).then(() => true, () => false)) {
          await folhaDaCategoria.locator('.sheet-body .row.sub').first().tap();
        }
      }
      const r = await resposta;
      assert.ok(r.ok());
      alteracoes.push((await r.json()).changeSetId);
      const revisadas = (await api(`/review?month=${periodo}`)).reviewed.length;
      await page.waitForFunction(
        (esperado) => document.querySelector('.phone-progress .progress-text')?.textContent?.replace(/\s+/g, ' ').trim() === esperado,
        `${revisadas} de ${total} revisados`,
      );
      await page.locator('.feedback').getByRole('button', { name: 'Desfazer' }).waitFor();
    }

    await page.getByText('Tudo revisado.', { exact: true }).waitFor();
    assert.equal(texto(await progresso.innerText()), `${total} de ${total} revisados`);
    assert.equal((await api(`/review?month=${periodo}`)).pending.length, 0, 'o mês zerou');
    await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
    const resultado = await new AxeBuilder({ page }).include('app-review-page').analyze();
    const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
    assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);

    await page.locator('app-empty-state .btn').tap();
    await page.waitForURL(new RegExp(`/mes/${periodo}`));
    await page.waitForFunction(
      ([seletor, esperado]) => (document.querySelector(seletor)?.textContent?.trim() ?? '0') === String(esperado),
      ['app-tab-bar a.tab[href="/revisar"] .count', antes - count],
    );
  } finally {
    await desfazer(alteracoes);
  }
});

jornada('na Revisar, Pular leva à próxima, o palpite classifica e o Desfazer volta o cartão', async ({ page }) => {
  const periodo = await mesComPalpite();
  const fila = (await api(`/review?month=${periodo}`)).pending;
  assert.ok(fila.length >= 2, 'o mês tem mais de uma pendente');
  const alteracoes = [];
  try {
    await abrir(page, `/revisar/${periodo}`);
    const aberta = () => page.locator('details.month-details .row[aria-current="true"] .row-desc').innerText();
    const primeira = await aberta();
    await page.locator('.current .skip').tap();
    await page.waitForFunction((antes) => document.querySelector('details.month-details .row[aria-current="true"] .row-desc')?.textContent?.trim() !== antes, primeira);

    // a pendente com palpite, pela lista do mês (recolhida embaixo do cartão)
    // a primeira página da lista, com nome único (a linha se acha pelo nome)
    const nomes = fila.map((i) => i.name);
    const alvo = fila.find((i, n) => n < 50 && i.guesses.length > 0 && nomes.indexOf(i.name) === nomes.lastIndexOf(i.name));
    assert.ok(alvo, 'uma pendente com palpite na primeira página');
    await page.locator('details.month-details summary').tap();
    await page.locator('details.month-details .month-block').first().locator('.row', { hasText: alvo.name }).first().tap();
    await page.locator('.current .guess').waitFor();
    await conferirAlvos(page);
    const resultado = await new AxeBuilder({ page }).include('app-review-page').analyze();
    const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
    assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);

    const resposta = classificou(page);
    await page.locator('.current .guess').tap();
    const r = await resposta;
    alteracoes.push((await r.json()).changeSetId);
    const aviso = page.locator('.feedback');
    await aviso.waitFor();
    const desfeito = page.waitForResponse((x) => /\/api\/history\/\d+\/undo$/.test(x.url()));
    await aviso.getByRole('button', { name: 'Desfazer' }).tap();
    assert.ok((await desfeito).ok());
    alteracoes.pop();
    await page.waitForFunction((nome) => document.querySelector('details.month-details .row[aria-current="true"] .row-desc')?.textContent?.trim() === nome, alvo.name);
    await page.locator('.current .guess').waitFor();
  } finally {
    await desfazer(alteracoes);
  }
});

jornada('a folha da categoria da Revisar não tem violação grave de acessibilidade, e o voltar a fecha', async ({ page }) => {
  const periodo = (await api('/overview')).toReview[0].period;
  await abrir(page, `/revisar/${periodo}`);
  await page.locator('.current .other').tap();
  const folhaDaCategoria = page.locator('app-dialog', { has: page.locator('app-category-picker.sheet') });
  await folhaDaCategoria.locator('.sheet-body .row').first().waitFor();
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => {}))));
  const resultado = await new AxeBuilder({ page }).analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), []);

  // o voltar fecha a folha da categoria sem sair da Revisar
  await page.evaluate(() => history.back());
  await folhaDaCategoria.waitFor({ state: 'detached' });
  assert.match(new URL(page.url()).pathname, new RegExp(`/revisar/${periodo}`));
});

// As outras telas cabem no celular (#627, etapa 8): cada tela que o Explorar abre, em 390px, sem rolagem de lado,
// com alvos de 44px, o axe sem achado grave e o ‹ do topo que volta ao Explorar.

/** Os alvos de toque à vista no conteúdo e no topo menores que 44px (o "?" da dica tem o alvo num ::before). */
async function alvosPequenos(page) {
  return page.evaluate(() => {
    const pequenos = [];
    for (const alvo of document.querySelectorAll('main a, main button, main input, main select, main summary, app-top-bar a, app-top-bar button')) {
      const caixa = alvo.getBoundingClientRect();
      if (caixa.width === 0 || caixa.height === 0 || alvo.closest('[hidden], .phone-line')) continue;
      if (getComputedStyle(alvo).visibility === 'hidden') continue;
      if (alvo.type === 'checkbox' || alvo.type === 'radio') continue;
      if (caixa.height < 44 || caixa.width < 44) {
        pequenos.push(`${alvo.tagName.toLowerCase()} "${(alvo.innerText || alvo.getAttribute('aria-label') || '').trim().slice(0, 30)}" ${Math.round(caixa.width)}×${Math.round(caixa.height)}`);
      }
    }
    return [...new Set(pequenos)];
  });
}

const TELAS_DO_EXPLORAR = [
  ['Transações', (p) => p.locator('app-explore-card').filter({ has: p.locator('.label', { hasText: 'Transações' }) }).locator('a'), /^\/transacoes/],
  ['Recorrentes', (p) => p.locator('app-explore-card').filter({ has: p.locator('.label', { hasText: 'Recorrentes' }) }).locator('a'), /^\/recorrentes/],
  ['Tendências', (p) => p.locator('app-explore-card').filter({ has: p.locator('.label', { hasText: 'Tendências' }) }).locator('a'), /^\/tendencias/],
  ['Contas', (p) => p.locator('app-explore-card').filter({ has: p.locator('.label', { hasText: 'Contas' }) }).locator('a'), /^\/contas/],
  ['Categorias', (p) => p.locator('app-explore-card').filter({ has: p.locator('.label', { hasText: 'Categorias' }) }).locator('a'), /^\/categorias/],
  ['O que o Cofre aprendeu', (p) => p.locator('app-explore-card').filter({ has: p.locator('.label', { hasText: 'O que o Cofre aprendeu' }) }).locator('a'), /^\/aprendido$/],
  ['Sistema', (p) => p.locator('a[href="/sistema"]'), /^\/sistema/],
];

for (const [nome, link, caminho] of TELAS_DO_EXPLORAR) {
  jornada(`no celular, ${nome} abre do Explorar sem rolar de lado, com alvos de 44px, e o ‹ volta ao Explorar`, async ({ page }) => {
    await abrir(page, '/explorar');
    await cartoesProntos(page);
    await link(page).tap();
    await page.waitForURL((url) => caminho.test(url.pathname));
    await page.waitForLoadState('networkidle');
    await page.locator('app-skeleton').first().waitFor({ state: 'detached', timeout: 10_000 }).catch(() => {});
    await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished)));

    assert.ok(
      await page.evaluate(() => document.documentElement.scrollWidth === document.documentElement.clientWidth),
      `${nome}: a página rola de lado`,
    );
    assert.deepEqual(await alvosPequenos(page), [], `${nome}: alvos menores que 44px`);
    assert.equal(await page.locator('main kbd:visible').count(), 0, `${nome}: atalho de teclado à vista`);
    const campos = await page.evaluate(() =>
      [...document.querySelectorAll('main input:not([type=checkbox]):not([type=radio]), main select, main textarea')]
        .filter((c) => c.getBoundingClientRect().width > 0 && parseFloat(getComputedStyle(c).fontSize) < 16).length,
    );
    assert.equal(campos, 0, `${nome}: campo com letra menor que 16px`);

    const resultado = await new AxeBuilder({ page }).analyze();
    const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
    assert.deepEqual(graves.map((v) => `${v.id}: ${v.help} → ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`), [], nome);

    const voltar = page.locator('app-top-bar button[aria-label="Voltar"]');
    const caixa = await voltar.boundingBox();
    assert.ok(caixa.height >= 44 && caixa.width >= 44, 'o ‹ com alvo de 44px');
    await voltar.tap();
    await page.waitForURL('**/explorar');
  });
}

jornada('no celular, Todas as regras e um favorecido aberto cabem na tela; o voltar fecha o painel', async ({ page }) => {
  await abrir(page, '/aprendido/regras');
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth === document.documentElement.clientWidth), 'Todas as regras rola de lado');
  assert.deepEqual(await alvosPequenos(page), [], 'Todas as regras: alvos menores que 44px');

  // aberta direto, sem nada antes, o ‹ leva ao Explorar
  await page.locator('app-top-bar button[aria-label="Voltar"]').tap();
  await page.waitForURL('**/explorar');

  await abrir(page, '/aprendido');
  await page.locator('button.list-row').nth(1).tap();
  const painel = page.locator('app-side-panel');
  await painel.waitFor();
  const caixa = await painel.boundingBox();
  assert.equal(Math.round(caixa.width), 390, 'o painel ocupa a largura');
  assert.ok(await painel.locator('button[aria-label="Voltar"]').isVisible(), 'o ‹ no painel');
  const pequenos = await painel.evaluate((p) =>
    [...p.querySelectorAll('button, a, input')]
      .filter((b) => { const c = b.getBoundingClientRect(); return c.width > 0 && (c.width < 44 || c.height < 44); })
      .map((b) => (b.innerText || b.getAttribute('aria-label') || '').trim()),
  );
  assert.deepEqual(pequenos, [], 'alvos do painel menores que 44px');
  const resultado = await new AxeBuilder({ page }).include('app-side-panel').analyze();
  const graves = resultado.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical');
  assert.deepEqual(graves.map((v) => `${v.id}: ${v.help}`), []);
  await page.evaluate(() => history.back());
  await painel.waitFor({ state: 'detached' });
  assert.match(new URL(page.url()).pathname, /^\/aprendido$/);
});

jornada('no celular, tocar no gráfico das Contas mostra o saldo do dia', async ({ page }) => {
  await abrir(page, '/contas');
  const grafico = page.locator('app-balance-chart svg');
  await grafico.waitFor();
  await grafico.scrollIntoViewIfNeeded();
  await page.evaluate(() => scrollBy(0, 150)); // longe do topo parado
  const caixa = await grafico.boundingBox();
  await page.touchscreen.tap(caixa.x + caixa.width / 2, caixa.y + caixa.height / 2);
  await page.locator('app-balance-chart .tip-balance').waitFor();
  assert.match(texto(await page.locator('app-balance-chart .tip-balance').innerText()), /R\$/);
});
