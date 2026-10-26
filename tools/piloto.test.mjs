// Testes do Piloto: node --test tools/ (sem rede: o GitHub entra como dados ou como um fetch de mentira)
import assert from 'node:assert/strict';
import { describe, test } from 'node:test';
import {
  corpoDoPrFinal, depoisDoMerge, etapaDaVez, executar, handoffsDoPlano, marcarEtapa, nomeDaEntrega, planoDaIssue, portao,
  textoDoDisparo, tipoDaMaioria, vigia, deConfianca,
} from './piloto.mjs';

const CORPO = `## Problema

texto - [ ] que não é etapa

## Etapas

- [x] Docs (#300)
- [x] Verificador (#301)
- [ ] \`piloto.yml\`: portão
- [ ] Agente

## Antes e depois

- [ ] outro checklist
`;

describe('etapaDaVez e marcarEtapa', () => {
  test('a primeira etapa sem [x], de 1, só dentro de "## Etapas"', () => {
    assert.equal(etapaDaVez(CORPO), 3);
  });

  test('sem etapa pendente ou sem checklist devolve null', () => {
    assert.equal(etapaDaVez('## Etapas\n\n- [x] a\n- [X] b\n'), null);
    assert.equal(etapaDaVez('## Problema\n\n- [ ] a\n'), null);
  });

  test('marcarEtapa marca só o item k e não toca em mais nada', () => {
    const novo = marcarEtapa(CORPO, 3);
    assert.equal(novo, CORPO.replace('- [ ] `piloto.yml`', '- [x] `piloto.yml`'));
    assert.equal(etapaDaVez(novo), 4);
  });

  test('marcarEtapa é idempotente', () => {
    const uma = marcarEtapa(CORPO, 3);
    assert.equal(marcarEtapa(uma, 3), uma);
  });

  test('marcarEtapa de uma etapa que não existe devolve o corpo como está', () => {
    assert.equal(marcarEtapa(CORPO, 9), CORPO);
  });

  test('aceita fim de linha do Windows', () => {
    assert.equal(etapaDaVez(CORPO.replace(/\n/g, '\r\n')), 3);
    assert.ok(marcarEtapa(CORPO.replace(/\n/g, '\r\n'), 3).includes('- [x] `piloto.yml`'));
  });
});

const PLANO = `# Plano

Issue: [#299](https://github.com/o/r/issues/299)

## 1. Primeira

**Revisar:** não

### Parar se
—

### Pronto quando
ok

### Handoff

Feito a.

## 2. Segunda

**Revisar:** sim

### Parar se
—

### Pronto quando
ok

### Handoff
`;

describe('planoDaIssue', () => {
  const arquivos = [
    { caminho: 'docs/plan/processo.md', texto: '# Processo\n\n```\n**Revisar:** sim\n```\nIssue: [#299](x)\n' },
    { caminho: 'docs/plan/fluxo.md', texto: PLANO },
    { caminho: 'docs/plan/antigo.md', texto: '# Antigo\n\nIssue: [#299](x)\n\n## 1. a\n' },
  ];

  test('acha o plano de contrato cuja linha Issue cita #n', () => {
    const plano = planoDaIssue(arquivos, 299);
    assert.equal(plano.caminho, 'docs/plan/fluxo.md');
    assert.equal(plano.nome, 'fluxo');
    assert.equal(plano.contrato.etapas.length, 2);
  });

  test('sem plano (issue de uma etapa) devolve null', () => {
    assert.equal(planoDaIssue(arquivos, 12), null);
  });
});

describe('deConfianca', () => {
  test('só comentário de dono, membro ou colaborador vale', () => {
    const c = (author_association) => ({ body: 'x', author_association });
    assert.equal(deConfianca([c('OWNER'), c('MEMBER'), c('COLLABORATOR'), c('CONTRIBUTOR'), c('NONE'), { body: 'sem campo' }]).length, 3);
  });
});

describe('textoDoDisparo e nomeDaEntrega', () => {
  test('o texto do disparo é "Issue #n"', () => assert.equal(textoDoDisparo(299), 'Issue #299'));
  test('a entrega leva o número e o nome do plano', () => assert.equal(nomeDaEntrega(293, 'regras-por-especificidade'), 'entrega/293-regras-por-especificidade'));
});

const SHA = 'abc1234';
const pr = (extra = {}) => ({
  number: 7, state: 'open', base: { ref: 'entrega/299-fluxo' }, head: { sha: SHA, ref: 'chore/299-x' },
  body: 'Refs #299\n\n<!-- piloto:etapa 3 -->', mergeable_state: 'clean', updated_at: '2026-10-27T10:00:00Z', ...extra,
});
const verde = { run: { status: 'completed', conclusion: 'success' }, checks: [{ name: 'build', status: 'completed', conclusion: 'success' }] };
const aprovado = (sha = SHA) => ({ body: `parecer\n<!-- conferir-contrato: aprovado sha=${sha} -->`, created_at: '2026-10-27T10:01:00Z', author_association: 'OWNER' });
const contrato = (extra = {}) => ({ numero: 3, revisar: 'não', desenho: false, ...extra });
const entrada = (extra = {}) => ({ pr: pr(), etapaDaVez: 3, ci: verde, comentarios: [aprovado()], contrato: contrato(), ...extra });

describe('portao', () => {
  test('tudo verde, parecer do SHA atual e Revisar: não → merge', () => {
    assert.deepEqual(portao(entrada()), { merge: true, motivo: 'todos os portões passaram', daSessao: false });
  });

  test('base que não é entrega/* nunca faz merge', () => {
    const r = portao(entrada({ pr: pr({ base: { ref: 'main' } }) }));
    assert.equal(r.merge, false);
    assert.match(r.motivo, /entrega/);
  });

  test('sem o marcador da etapa não faz merge', () => {
    const r = portao(entrada({ pr: pr({ body: 'Refs #299' }) }));
    assert.equal(r.merge, false);
    assert.match(r.motivo, /marcador/);
  });

  test('marcador de outra etapa que não a da vez não faz merge', () => {
    const r = portao(entrada({ etapaDaVez: 4 }));
    assert.equal(r.merge, false);
    assert.match(r.motivo, /vez/);
  });

  test('CI: sem run, rodando, vermelho e check-run vermelho', () => {
    assert.match(portao(entrada({ ci: { run: null, checks: [] } })).motivo, /CI/);
    const rodando = portao(entrada({ ci: { run: { status: 'in_progress', conclusion: null }, checks: [] } }));
    assert.equal(rodando.merge, false);
    assert.equal(rodando.daSessao, false);
    const vermelho = portao(entrada({ ci: { run: { status: 'completed', conclusion: 'failure' }, checks: [] } }));
    assert.equal(vermelho.merge, false);
    assert.equal(vermelho.daSessao, true);
    for (const conclusion of ['failure', 'cancelled', 'timed_out']) {
      const r = portao(entrada({ ci: { ...verde, checks: [{ name: 'e2e', status: 'completed', conclusion }] } }));
      assert.equal(r.merge, false, conclusion);
      assert.equal(r.daSessao, true, conclusion);
    }
  });

  test('parecer: ausente, reprovado ou de outro SHA bloqueia, pelo último comentário', () => {
    assert.match(portao(entrada({ comentarios: [] })).motivo, /parecer/);
    assert.equal(portao(entrada({ comentarios: [aprovado('outro')] })).merge, false);
    assert.equal(portao(entrada({ comentarios: [{ body: '<!-- conferir-contrato: reprovado sha=abc1234 -->' }] })).merge, false);
    // aprovado antigo seguido de reprovado: vale o último
    assert.equal(portao(entrada({ comentarios: [aprovado(), { body: '<!-- conferir-contrato: reprovado sha=abc1234 -->' }] })).merge, false);
    // reprovado antigo seguido de aprovado: vale o último
    assert.equal(portao(entrada({ comentarios: [{ body: '<!-- conferir-contrato: reprovado sha=old -->' }, aprovado()] })).merge, true);
    assert.equal(portao(entrada({ comentarios: [] })).daSessao, true);
  });

  test('sha abreviado demais no parecer não vale', () => {
    assert.equal(portao(entrada({ comentarios: [{ body: '<!-- conferir-contrato: aprovado sha=abc -->' }] })).merge, false);
    assert.equal(portao(entrada({ comentarios: [{ body: '<!-- conferir-contrato: aprovado sha=abc1234 -->' }] })).merge, true);
  });

  test('etapa de tela: o conferir-desenho tem de estar ok para o SHA atual', () => {
    const tela = contrato({ desenho: true });
    const ok = { body: `<!-- conferir-desenho: ok sha=${SHA} -->` };
    assert.match(portao(entrada({ contrato: tela })).motivo, /desenho/);
    assert.equal(portao(entrada({ contrato: tela, comentarios: [aprovado(), { body: `<!-- conferir-desenho: diferencas sha=${SHA} -->` }] })).merge, false);
    assert.equal(portao(entrada({ contrato: tela, comentarios: [aprovado(), { body: '<!-- conferir-desenho: ok sha=velho -->' }] })).merge, false);
    assert.equal(portao(entrada({ contrato: tela, comentarios: [aprovado(), ok] })).merge, true);
  });

  test('Revisar: sim espera o usuário e não é da sessão', () => {
    const r = portao(entrada({ contrato: contrato({ revisar: 'sim' }) }));
    assert.equal(r.merge, false);
    assert.equal(r.daSessao, false);
    assert.match(r.motivo, /Revisar: sim/);
  });

  test('conflito com a entrega é da sessão', () => {
    const r = portao(entrada({ pr: pr({ mergeable_state: 'dirty' }) }));
    assert.equal(r.merge, false);
    assert.equal(r.daSessao, true);
    assert.match(r.motivo, /conflito/);
  });

  test('sem contrato da etapa não faz merge', () => {
    assert.equal(portao(entrada({ contrato: null })).merge, false);
  });
});

describe('depoisDoMerge', () => {
  test('ainda há etapa depois da marcada: disparar', () => {
    assert.deepEqual(depoisDoMerge({ corpo: CORPO }), { marcar: 3, proxima: 'disparar' });
  });

  test('era a última: PR final', () => {
    const ultima = CORPO.replace('- [ ] Agente', '- [x] Agente');
    assert.deepEqual(depoisDoMerge({ corpo: ultima }), { marcar: 3, proxima: 'pr-final' });
    const so = '## Etapas\n\n- [x] a\n- [ ] b\n';
    assert.deepEqual(depoisDoMerge({ corpo: so }), { marcar: 2, proxima: 'pr-final' });
  });

  test('sem etapa pendente não há o que marcar', () => {
    assert.equal(depoisDoMerge({ corpo: '## Etapas\n\n- [x] a\n' }), null);
  });
});

describe('vigia', () => {
  const agora = new Date('2026-10-27T12:00:00Z');
  const horas = (h) => new Date(agora.getTime() - h * 3600_000).toISOString();
  const corpoGrande = '## Etapas\n\n- [x] a\n- [ ] b\n- [ ] c\n';
  const corpoPequeno = '## Etapas\n\n- [ ] uma\n';
  const issue = (extra = {}) => ({ numero: 299, corpo: corpoGrande, comentarios: [], ...extra });
  const planoNaMain = [{ caminho: 'docs/plan/fluxo.md', texto: PLANO }];
  const roda = (extra = {}) => vigia({ issues: [issue()], prs: [], agora, arquivosDaMain: planoNaMain, ...extra });
  const reserva = (k, h) => ({ body: `<!-- piloto:reserva etapa=${k} -->`, created_at: horas(h) });
  const parada = (k, h) => ({ body: `<!-- piloto:parada etapa=${k} -->`, created_at: horas(h) });

  test('issue no Piloto sem PR e sem reserva dispara', () => {
    const r = roda();
    assert.equal(r.disparar.length, 1);
    assert.equal(r.disparar[0].issue, 299);
    assert.ok(r.disparar[0].motivo);
  });

  test('reserva da etapa da vez com menos de 6 horas segura o disparo', () => {
    assert.equal(roda({ issues: [issue({ comentarios: [reserva(2, 5)] })] }).disparar.length, 0);
  });

  test('reserva de 6 horas ou mais não vale mais', () => {
    assert.equal(roda({ issues: [issue({ comentarios: [reserva(2, 7)] })] }).disparar.length, 1);
  });

  test('reserva de outra etapa não conta', () => {
    assert.equal(roda({ issues: [issue({ comentarios: [reserva(1, 1)] })] }).disparar.length, 1);
  });

  test('parada depois da reserva a desfaz', () => {
    assert.equal(roda({ issues: [issue({ comentarios: [reserva(2, 3), parada(2, 2)] })] }).disparar.length, 1);
  });

  test('issue grande cujo plano não está na main não dispara', () => {
    assert.equal(roda({ arquivosDaMain: [] }).disparar.length, 0);
  });

  test('issue de uma etapa dispara sem plano', () => {
    assert.equal(roda({ issues: [issue({ numero: 12, corpo: corpoPequeno })], arquivosDaMain: [] }).disparar.length, 1);
  });

  test('issue sem etapa pendente não dispara', () => {
    assert.equal(roda({ issues: [issue({ corpo: '## Etapas\n\n- [x] a\n' })] }).disparar.length, 0);
  });

  test('issue com PR aberto que a cita não dispara', () => {
    const r = roda({ prs: [{ numero: 7, issue: 299, etapa: 2, portao: { merge: false, motivo: 'x', daSessao: false }, ultimaAtividade: horas(0.1) }] });
    assert.equal(r.disparar.length, 0);
  });

  test('PR de etapa que passa no portão é mergeado ali mesmo', () => {
    const r = roda({ prs: [{ numero: 7, issue: 299, etapa: 2, portao: { merge: true, motivo: 'ok', daSessao: false }, ultimaAtividade: horas(0.1) }] });
    assert.deepEqual(r.mergear, [7]);
    assert.equal(r.disparar.length, 0);
  });

  test('PR parado há mais de 2 horas por motivo da sessão retoma a sessão', () => {
    const parado = { numero: 7, issue: 299, etapa: 2, portao: { merge: false, motivo: 'CI vermelho', daSessao: true }, ultimaAtividade: horas(3) };
    const r = roda({ prs: [parado] });
    assert.equal(r.disparar.length, 1);
    assert.match(r.disparar[0].motivo, /CI vermelho/);
    assert.equal(roda({ prs: [{ ...parado, ultimaAtividade: horas(1) }] }).disparar.length, 0);
  });

  test('PR com Revisar: sim esperando o usuário não dispara', () => {
    const espera = { numero: 7, issue: 299, etapa: 2, portao: { merge: false, motivo: 'Revisar: sim', daSessao: false }, ultimaAtividade: horas(30) };
    assert.equal(roda({ prs: [espera] }).disparar.length, 0);
  });

  test('CI ainda rodando não conta como parado', () => {
    const rodando = { numero: 7, issue: 299, etapa: 2, portao: { merge: false, motivo: 'CI rodando', daSessao: false }, ultimaAtividade: horas(5) };
    assert.equal(roda({ prs: [rodando] }).disparar.length, 0);
  });
});

describe('PR final', () => {
  test('o tipo é o da maioria dos PRs de etapa', () => {
    assert.equal(tipoDaMaioria(['feat(a): x (#1)', 'chore(b): y', 'feat: z']), 'feat');
    assert.equal(tipoDaMaioria(['sem tipo']), 'chore');
    assert.equal(tipoDaMaioria([]), 'chore');
  });

  test('handoffsDoPlano devolve o texto de cada etapa', () => {
    const h = handoffsDoPlano(PLANO);
    assert.equal(h.length, 2);
    assert.equal(h[0].numero, 1);
    assert.equal(h[0].texto, 'Feito a.');
    assert.equal(h[1].texto, '');
  });

  test('o corpo fecha a issue, lista as etapas e copia os Handoffs', () => {
    const corpo = corpoDoPrFinal({ numero: 299, plano: PLANO, etapas: [{ numero: 7, titulo: 'chore: a', url: 'https://x/7' }] });
    assert.match(corpo, /^Closes #299/);
    assert.match(corpo, /\[#7\]\(https:\/\/x\/7\)/);
    assert.match(corpo, /Feito a\./);
    assert.match(corpo, /sem Handoff/);
  });
});

// ---------- executar: o GitHub e o gatilho de mentira ----------

/** Um GitHub mínimo em memória: responde só ao que o `executar` pergunta e registra as escritas. */
function githubDeMentira(estado = {}) {
  const escritas = [];
  const dados = {
    issue: { number: 299, title: 'Trabalho grande anda sozinho', state: 'open', body: '## Etapas\n\n- [x] a\n- [ ] b\n- [ ] c\n', milestone: { title: 'Piloto' } },
    comentarios: [aprovado()],
    pr: pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->' }),
    ci: verde,
    plano: PLANO.replace('**Revisar:** sim', '**Revisar:** não'),
    ...estado,
  };
  const resposta = (corpo, status = 200) => ({ ok: status < 300, status, json: async () => corpo, text: async () => (typeof corpo === 'string' ? corpo : JSON.stringify(corpo)) });
  const fetch = async (url, init = {}) => {
    const metodo = init.method ?? 'GET';
    const caminho = new URL(url).pathname.replace('/repos/o/r', '');
    if (metodo !== 'GET') escritas.push({ metodo, caminho, corpo: init.body ? JSON.parse(init.body) : null, token: init.headers?.Authorization, url });
    if (url.startsWith('https://gatilho')) return resposta({ claude_code_session_url: 'https://claude.ai/code/s' });
    if (metodo === 'PATCH' && caminho === '/issues/299') { dados.issue = { ...dados.issue, ...JSON.parse(init.body) }; return resposta(dados.issue); }
    if (metodo === 'PUT' && caminho === '/pulls/7/merge') return dados.falharMerge ? resposta({ message: 'conflito' }, 409) : resposta({ merged: true });
    if (metodo === 'POST' && caminho === '/pulls') return dados.falharPrFinal ? resposta({ message: 'erro' }, 500) : resposta({ number: 50, html_url: 'https://x/50' });
    if (caminho === '/issues/299') return resposta(dados.issue);
    const outra = /^\/issues\/(\d+)$/.exec(caminho);
    if (outra && (dados.issues ?? []).some((i) => i.number === Number(outra[1]))) return resposta(dados.issues.find((i) => i.number === Number(outra[1])));
    if (/^\/issues\/\d+\/comments$/.test(caminho)) return resposta(dados.comentarios);
    if (caminho === '/pulls/7') return resposta(dados.pr);
    if (caminho === '/pulls') return resposta(new URL(url).searchParams.get('state') === 'closed' ? (dados.fechados ?? []) : (dados.abertos ?? []));
    if (caminho.startsWith('/commits/') && caminho.endsWith('/pulls')) return resposta([dados.pr]);
    if (caminho.startsWith('/actions/runs')) return resposta({ workflow_runs: dados.ci.run ? [{ name: 'CI', ...dados.ci.run }] : [] });
    if (caminho.endsWith('/check-runs')) return resposta({ check_runs: dados.ci.checks });
    if (caminho === '/contents/docs/plan') return resposta([{ type: 'file', name: 'fluxo.md', path: 'docs/plan/fluxo.md' }]);
    if (caminho === '/contents/docs/plan/fluxo.md') return resposta(dados.plano);
    if (caminho === '/milestones') return resposta([{ number: 1, title: 'Piloto' }]);
    if (caminho === '/issues') return resposta(dados.issues ?? [dados.issue]);
    return resposta({ message: `sem rota ${metodo} ${caminho}` }, 404);
  };
  return { fetch, escritas, dados };
}

const AMBIENTE = { GITHUB_REPOSITORY: 'o/r', GITHUB_TOKEN: 't', PILOTO_GATILHO_URL: 'https://gatilho/fire', PILOTO_GATILHO_TOKEN: 'g', PILOTO_GH_TOKEN: 'p' };
const eventoCi = { workflow_run: { head_sha: SHA, pull_requests: [{ number: 7 }] } };
const rodar = (gh, nome, evento, ambiente = AMBIENTE) => executar({ nome, evento, ambiente, fetch: gh.fetch, agora: new Date('2026-10-27T12:00:00Z'), log: () => {} });

describe('executar', () => {
  test('workflow_run com portões verdes: squash na entrega, [x] na issue e disparo da próxima etapa', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'workflow_run', eventoCi);
    const merge = gh.escritas.find((e) => e.caminho === '/pulls/7/merge');
    assert.equal(merge.corpo.merge_method, 'squash');
    assert.equal(merge.corpo.sha, SHA);
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    const disparo = gh.escritas.find((e) => e.url.startsWith('https://gatilho'));
    assert.deepEqual(disparo.corpo, { text: 'Issue #299' });
    assert.equal(disparo.token, 'Bearer g');
  });

  test('portão fechado: não faz merge nem marca nada', async () => {
    const gh = githubDeMentira({ comentarios: [] });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.deepEqual(gh.escritas, []);
  });

  test('Revisar: sim: espera o merge do usuário', async () => {
    const gh = githubDeMentira({ plano: PLANO });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.deepEqual(gh.escritas, []);
  });

  test('sem os segredos do gatilho, marca o [x] e pula o disparo sem falhar', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'workflow_run', eventoCi, { GITHUB_REPOSITORY: 'o/r', GITHUB_TOKEN: 't' });
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.equal(gh.escritas.some((e) => e.url.startsWith('https://gatilho')), false);
  });

  test('o merge do usuário numa etapa Revisar: sim marca o [x] e dispara a próxima', async () => {
    const gh = githubDeMentira();
    const evento = { action: 'closed', pull_request: { ...gh.dados.pr, merged: true, state: 'closed' } };
    await rodar(gh, 'pull_request', evento);
    assert.equal(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'), false);
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.ok(gh.escritas.some((e) => e.url.startsWith('https://gatilho')));
  });

  test('PR fechado sem merge não marca nada', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'pull_request', { action: 'closed', pull_request: { ...gh.dados.pr, merged: false } });
    assert.deepEqual(gh.escritas, []);
  });

  test('o evento repetido não marca a etapa seguinte', async () => {
    const gh = githubDeMentira({ issue: { number: 299, title: 't', state: 'open', body: '## Etapas\n\n- [x] a\n- [x] b\n- [ ] c\n', milestone: { title: 'Piloto' } } });
    await rodar(gh, 'pull_request', { action: 'closed', pull_request: { ...gh.dados.pr, merged: true } });
    assert.deepEqual(gh.escritas, []);
  });

  test('a última etapa abre o PR final com o PILOTO_GH_TOKEN e Closes', async () => {
    const gh = githubDeMentira({ issue: { number: 299, title: 'Trabalho grande', state: 'open', body: '## Etapas\n\n- [x] a\n- [ ] b\n', milestone: { title: 'Piloto' } } });
    await rodar(gh, 'workflow_run', eventoCi);
    const final = gh.escritas.find((e) => e.caminho === '/pulls');
    assert.equal(final.token, 'Bearer p');
    assert.equal(final.corpo.base, 'main');
    assert.equal(final.corpo.head, 'entrega/299-fluxo');
    assert.match(final.corpo.body, /^Closes #299/);
    assert.match(final.corpo.title, /^\w+: Trabalho grande \(#299\)$/);
  });

  test('sem PR para o SHA não faz nada', async () => {
    const gh = githubDeMentira();
    gh.dados.pr = null;
    const fetch = async (url, init) => (/\/commits\/.+\/pulls/.test(url) ? { ok: true, status: 200, json: async () => [], text: async () => '[]' } : gh.fetch(url, init));
    await executar({ nome: 'workflow_run', evento: { workflow_run: { head_sha: SHA, pull_requests: [] } }, ambiente: AMBIENTE, fetch, agora: new Date(), log: () => {} });
    assert.deepEqual(gh.escritas, []);
  });

  test('parecer de quem não tem acesso ao repositório não libera o merge', async () => {
    const gh = githubDeMentira({ comentarios: [{ ...aprovado(), author_association: 'NONE' }] });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.deepEqual(gh.escritas, []);
  });

  test('o PR final que falha não deixa o [x] da última etapa para trás', async () => {
    const gh = githubDeMentira({ falharPrFinal: true, issue: { number: 299, title: 't', state: 'open', body: '## Etapas\n\n- [x] a\n- [ ] b\n', milestone: { title: 'Piloto' } } });
    await assert.rejects(rodar(gh, 'workflow_run', eventoCi), /falha/);
    assert.match(gh.dados.issue.body, /- \[ \] b/);
  });

  test('o vigia cobre o merge perdido na fila: marca o [x] e dispara uma vez só', async () => {
    const gh = githubDeMentira({
      fechados: [{ number: 7, merged_at: '2026-10-27T11:00:00Z', base: { ref: 'entrega/299-fluxo' }, body: 'Refs #299\n<!-- piloto:etapa 2 -->', title: 'chore: x' }],
    });
    await rodar(gh, 'schedule', {});
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.equal(gh.escritas.filter((e) => e.url.startsWith('https://gatilho')).length, 1);
  });

  test('um item que falha no vigia não impede os outros nem esconde o erro', async () => {
    const outra = { number: 12, title: 'pequena', state: 'open', body: '## Etapas\n\n- [ ] uma\n', milestone: { title: 'Piloto' } };
    const gh = githubDeMentira({ falharMerge: true, abertos: [pr({ body: 'Refs #299\n<!-- piloto:etapa 2 -->' })] });
    gh.dados.issues = [gh.dados.issue, outra];
    await assert.rejects(rodar(gh, 'schedule', {}), /PR #7/);
    const disparos = gh.escritas.filter((e) => e.url.startsWith('https://gatilho'));
    assert.deepEqual(disparos.map((d) => d.corpo.text), ['Issue #12']);
  });

  test('o vigia dispara a issue do Piloto em que nada anda', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'schedule', {});
    const disparos = gh.escritas.filter((e) => e.url.startsWith('https://gatilho'));
    assert.equal(disparos.length, 1);
    assert.equal(disparos[0].corpo.text, 'Issue #299');
  });

  test('workflow_dispatch com issue dispara essa issue direto', async () => {
    const gh = githubDeMentira({ comentarios: [{ body: '<!-- piloto:reserva etapa=2 -->', created_at: '2026-10-27T11:30:00Z' }] });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    assert.equal(gh.escritas.filter((e) => e.url.startsWith('https://gatilho')).length, 1);
  });
});
