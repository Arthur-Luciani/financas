// Testes do Piloto: node --test tools/ (sem rede: o GitHub entra como dados ou como um fetch de mentira)
import assert from 'node:assert/strict';
import { describe, test } from 'node:test';
import {
  contratoDaIssue, corpoDoPrFinal, depoisDoMerge, etapaDaVez, executar, handoffsDoPlano, marcarEtapa, nomeDaEntrega, planoDaIssue,
  portao, textoDoDisparo, tipoDaMaioria, vigia, deConfianca,
} from './piloto.mjs';

/** O contrato mínimo de uma issue do Piloto (processo.md, item 3): o que o vigia exige antes de disparar. */
const VALIDO = `## Problema

algo que dói

## Em aberto

Nada.

## Pronto quando

- o teste afirma o comportamento

## Etapas

- [ ] uma
`;
const TIPO = ['manutenção'];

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

  describe('"### Etapas", como o formulário de melhoria gera (#424)', () => {
    const TRES = CORPO.replace(/^## /gm, '### ');

    test('etapaDaVez e marcarEtapa acham o checklist sob `###`', () => {
      assert.equal(etapaDaVez(TRES), 3);
      const novo = marcarEtapa(TRES, 3);
      assert.equal(novo, TRES.replace('- [ ] `piloto.yml`', '- [x] `piloto.yml`'));
      assert.equal(etapaDaVez(novo), 4);
    });

    test('"### Etapas" termina no próximo `###` ou `##`, e `####` dentro continua nela', () => {
      assert.equal(etapaDaVez('### Etapas\n\n- [x] a\n\n## Depois\n\n- [ ] fora\n'), null);
      assert.equal(etapaDaVez('### Etapas\n\n- [x] a\n#### Detalhe\n- [ ] b\n'), 2);
    });

    test('`####` Etapas não é o checklist', () => {
      assert.equal(etapaDaVez('#### Etapas\n\n- [ ] a\n'), null);
    });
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
  number: 7, state: 'open', base: { ref: 'entrega/299-fluxo' }, head: { sha: SHA, ref: 'chore/299-x', repo: { full_name: 'o/r' } },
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

describe('contratoDaIssue', () => {
  const confere = (corpo, rotulos = TIPO) => contratoDaIssue({ corpo, rotulos });
  const semSecao = (nome) => VALIDO.replace(new RegExp(`## ${nome}\\n[\\s\\S]*?(?=\\n## |$)`), '');

  test('o contrato completo é válido', () => {
    assert.deepEqual(confere(VALIDO), { valido: true, faltas: [] });
  });

  test('issue com todas as etapas em [x] continua válida: é uma entrega esperando o PR final', () => {
    assert.equal(confere(VALIDO.replace('- [ ] uma', '- [x] uma')).valido, true);
  });

  test('sem "## Etapas" ou com o checklist vazio, falta o checklist', () => {
    assert.match(confere(semSecao('Etapas')).faltas.join('\n'), /Etapas/);
    assert.match(confere(VALIDO.replace('- [ ] uma\n', '')).faltas.join('\n'), /Etapas/);
  });

  test('sem "## Pronto quando", ou com a seção vazia, falta o critério de pronto', () => {
    assert.match(confere(semSecao('Pronto quando')).faltas.join('\n'), /Pronto quando/);
    assert.match(confere(VALIDO.replace('- o teste afirma o comportamento\n', '\n')).faltas.join('\n'), /Pronto quando/);
  });

  test('"Em aberto" com item pendente reprova; vazio, ausente e "Nada" passam', () => {
    assert.match(confere(VALIDO.replace('Nada.', '- Qual das duas?')).faltas.join('\n'), /Em aberto/);
    assert.equal(confere(VALIDO.replace('Nada.', 'nada, decidido em 2026-10-27')).valido, true);
    assert.equal(confere(VALIDO.replace('Nada.', '')).valido, true);
    assert.equal(confere(semSecao('Em aberto')).valido, true);
  });

  test('exatamente um rótulo de tipo; outros rótulos não contam', () => {
    assert.match(confere(VALIDO, []).faltas.join('\n'), /rótulo de tipo/);
    assert.match(confere(VALIDO, ['bug', 'melhoria']).faltas.join('\n'), /rótulo de tipo/);
    assert.match(confere(VALIDO.replace('## Etapas', '## etapas')).faltas.join('\n'), /Etapas/);
    assert.equal(confere(VALIDO, ['bug']).valido, true);
    assert.equal(confere(VALIDO, ['melhoria', 'autorelease: pending']).valido, true);
  });

  test('"ideia" não entra no Piloto, sozinha ou com outro tipo', () => {
    const r = confere(VALIDO, ['ideia']);
    assert.equal(r.valido, false);
    assert.match(r.faltas.join('\n'), /ideia/);
    assert.match(confere(VALIDO, ['ideia', 'melhoria']).faltas.join('\n'), /ideia/);
  });

  test('"Pronto quando" só com o placeholder do formulário ou um comentário HTML não conta', () => {
    assert.match(confere(VALIDO.replace('- o teste afirma o comportamento', '_No response_')).faltas.join('\n'), /Pronto quando/);
    assert.match(confere(VALIDO.replace('- o teste afirma o comportamento', '<!-- descreva -->')).faltas.join('\n'), /Pronto quando/);
  });

  test('"Em aberto" aceita as formas de dizer que não há nada', () => {
    for (const texto of ['Nenhuma.', 'Nada. Decidido em 2026-10-27.', 'Sem pendências.', '—']) {
      assert.equal(confere(VALIDO.replace('Nada.', texto)).valido, true, texto);
    }
  });

  describe('corpo do formulário do GitHub (seções `###`)', () => {
    const FORMULARIO = (emAberto, pronto) => `### O que acontece

algo que dói

### Em aberto

${emAberto}

### Pronto quando

${pronto}

## Etapas

- [ ] uma
`;

    test('o corpo como o formulário gera é válido', () => {
      assert.deepEqual(confere(FORMULARIO('_No response_', '- o teste afirma o comportamento')), { valido: true, faltas: [] });
      assert.equal(confere(FORMULARIO('Nada.', '- o teste afirma o comportamento')).valido, true);
    });

    test('"### Em aberto" com decisão pendente reprova', () => {
      assert.match(confere(FORMULARIO('- Qual das duas?', '- ok')).faltas.join('\n'), /Em aberto/);
    });

    test('"### Pronto quando" só com o placeholder do formulário não conta', () => {
      assert.match(confere(FORMULARIO('Nada.', '_No response_')).faltas.join('\n'), /Pronto quando/);
    });

    test('a seção termina no próximo `###` ou `##`: o texto da vizinha não vaza para ela', () => {
      // "Pronto quando" vazio, seguido de uma seção com texto, não pode herdar o texto da vizinha.
      assert.match(confere(FORMULARIO('Nada.', '_No response_').replace('## Etapas', '### Cuidados\n\ntexto\n\n## Etapas')).faltas.join('\n'), /Pronto quando/);
      // "Em aberto" vazio, seguido de "Pronto quando" com texto, não herda o critério.
      assert.equal(confere(FORMULARIO('_No response_', '- decisão pendente?')).valido, true);
    });

    test('o corpo com quebras de linha CRLF (como o GitHub devolve) também vale', () => {
      assert.equal(confere(FORMULARIO('_No response_', '- ok').replace(/\n/g, '\r\n')).valido, true);
      assert.match(confere(FORMULARIO('- Qual?', '- ok').replace(/\n/g, '\r\n')).faltas.join('\n'), /Em aberto/);
    });

    test('`####` dentro da seção continua sendo parte dela', () => {
      assert.equal(confere(FORMULARIO('Nada.', '#### Testes\n\n- o teste afirma')).valido, true);
    });

    test('o checklist sob "### Etapas", depois de "### Pronto quando", vale (#424)', () => {
      const corpo = FORMULARIO('_No response_', '- o teste afirma').replace('## Etapas', '### Etapas');
      assert.deepEqual(confere(corpo), { valido: true, faltas: [] });
      assert.equal(confere(corpo.replace(/\n/g, '\r\n')).valido, true);
      assert.match(confere(corpo.replace('- [ ] uma\n', '')).faltas.join('\n'), /Etapas/);
    });

    test('seção `##` inclui os `###` dentro dela', () => {
      assert.match(confere(VALIDO.replace('Nada.', '### Dúvida\n\n- Qual das duas?')).faltas.join('\n'), /Em aberto/);
    });
  });

  test('as faltas se acumulam, uma por problema', () => {
    const r = confere('texto solto', []);
    assert.equal(r.valido, false);
    assert.equal(r.faltas.length, 3);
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

  test('só o disparo de "nada anda" leva semPr: é nele que o contrato da issue é conferido', () => {
    assert.equal(roda().disparar[0].semPr, true);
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
    issue: { number: 299, title: 'Trabalho grande anda sozinho', state: 'open', body: VALIDO.replace('- [ ] uma\n', '- [x] a\n- [ ] b\n- [ ] c\n'), labels: [{ name: 'manutenção' }], milestone: { title: 'Piloto' } },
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
    const alvo = metodo === 'PATCH' ? (dados.issues ?? [dados.issue]).find((i) => caminho === `/issues/${i.number}`) : null;
    if (alvo) { Object.assign(alvo, JSON.parse(init.body)); return resposta(alvo); }
    if (metodo === 'DELETE' && caminho.startsWith('/git/refs/heads/')) return dados.falharDelete ? resposta({ message: 'Reference does not exist' }, 422) : { ok: true, status: 204, json: async () => { throw new Error('sem corpo'); }, text: async () => '' };
    if (metodo === 'PUT' && caminho === '/pulls/7/merge') return dados.falharMerge ? resposta({ message: 'conflito' }, 409) : resposta({ merged: true });
    if (metodo === 'POST' && caminho === '/pulls') return dados.falharPrFinal ? resposta({ message: 'erro' }, 500) : resposta({ number: 50, html_url: 'https://x/50' });
    if (caminho === '/issues/299') return resposta(dados.issue);
    const outra = /^\/issues\/(\d+)$/.exec(caminho);
    if (outra && (dados.issues ?? []).some((i) => i.number === Number(outra[1]))) return resposta(dados.issues.find((i) => i.number === Number(outra[1])));
    if (metodo === 'POST' && dados.falharAviso && /^\/issues\/\d+\/comments$/.test(caminho)) return resposta({ message: 'erro' }, 500);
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

  test('depois do squash apaga a branch da etapa', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'workflow_run', eventoCi);
    const apagou = gh.escritas.filter((e) => e.metodo === 'DELETE');
    assert.deepEqual(apagou.map((e) => e.caminho), ['/git/refs/heads/chore/299-x']);
    assert.ok(gh.escritas.findIndex((e) => e.metodo === 'DELETE') > gh.escritas.findIndex((e) => e.caminho === '/pulls/7/merge'));
  });

  test('branch de fork não é apagada', async () => {
    const gh = githubDeMentira({ pr: pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->', head: { sha: SHA, ref: 'chore/299-x', repo: { full_name: 'fulano/r' } } }) });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.ok(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'));
    assert.equal(gh.escritas.some((e) => e.metodo === 'DELETE'), false);
  });

  test('a entrega/* nunca é apagada', async () => {
    const gh = githubDeMentira({ pr: pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->', head: { sha: SHA, ref: 'entrega/299-fluxo', repo: { full_name: 'o/r' } } }) });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.equal(gh.escritas.some((e) => e.metodo === 'DELETE'), false);
  });

  test('falha ao apagar a branch não derruba o job: o [x] e o disparo seguem', async () => {
    const gh = githubDeMentira({ falharDelete: true });
    const logs = [];
    await executar({ nome: 'workflow_run', evento: eventoCi, ambiente: AMBIENTE, fetch: gh.fetch, agora: new Date('2026-10-27T12:00:00Z'), log: (m) => logs.push(m) });
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.ok(gh.escritas.some((e) => e.url.startsWith('https://gatilho')));
    assert.ok(logs.some((m) => m.startsWith('::warning::') && m.includes('chore/299-x')));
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
    const outra = { number: 12, title: 'pequena', state: 'open', body: VALIDO, labels: [{ name: 'bug' }], milestone: { title: 'Piloto' } };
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

  test('issue sem contrato válido: não dispara, sai do milestone, ganha o aviso e o job falha apontando a issue', async () => {
    const gh = githubDeMentira();
    Object.assign(gh.dados.issue, { body: '## Etapas\n\n- [ ] uma\n' });
    await assert.rejects(rodar(gh, 'schedule', {}), /#299.*Pronto quando/s);
    assert.equal(gh.escritas.filter((e) => e.url.startsWith('https://gatilho')).length, 0);
    const [avisar, tirar] = gh.escritas;
    assert.deepEqual([tirar.metodo, tirar.caminho, tirar.corpo], ['PATCH', '/issues/299', { milestone: null }]);
    assert.deepEqual([avisar.metodo, avisar.caminho], ['POST', '/issues/299/comments']);
    assert.match(avisar.corpo.body, /<!-- piloto:invalida -->/);
    assert.match(avisar.corpo.body, /Pronto quando/);
    assert.equal(gh.dados.issue.milestone, null);
  });

  test('se o aviso falha, a issue continua no milestone para a próxima rodada tentar de novo', async () => {
    const gh = githubDeMentira({ falharAviso: true });
    Object.assign(gh.dados.issue, { body: '## Etapas\n\n- [ ] uma\n' });
    await assert.rejects(rodar(gh, 'schedule', {}), /#299/);
    assert.equal(gh.dados.issue.milestone.title, 'Piloto');
  });

  test('issue já em andamento (reserva válida) não é tirada do milestone se o corpo for editado', async () => {
    const gh = githubDeMentira({ comentarios: [{ body: '<!-- piloto:reserva etapa=2 -->', created_at: '2026-10-27T11:30:00Z' }] });
    Object.assign(gh.dados.issue, { body: gh.dados.issue.body.replace('Nada.', '- Qual das duas?'), labels: [] });
    await rodar(gh, 'schedule', {});
    assert.deepEqual(gh.escritas, []);
    assert.equal(gh.dados.issue.milestone.title, 'Piloto');
  });

  test('"ideia" no milestone é recusada do mesmo jeito', async () => {
    const gh = githubDeMentira();
    gh.dados.issue.labels = [{ name: 'ideia' }];
    await assert.rejects(rodar(gh, 'issues', { milestone: { title: 'Piloto' } }), /#299.*ideia/s);
    assert.equal(gh.escritas.filter((e) => e.url.startsWith('https://gatilho')).length, 0);
    assert.equal(gh.dados.issue.milestone, null);
  });

  test('a issue inválida não impede o disparo da válida', async () => {
    const invalida = { number: 13, title: 'sem checklist', state: 'open', body: 'só texto', labels: [], milestone: { title: 'Piloto' } };
    const valida = { number: 12, title: 'pequena', state: 'open', body: VALIDO, labels: [{ name: 'bug' }], milestone: { title: 'Piloto' } };
    const gh = githubDeMentira();
    gh.dados.issues = [invalida, valida];
    await assert.rejects(rodar(gh, 'schedule', {}), /#13/);
    assert.deepEqual(gh.escritas.filter((e) => e.url.startsWith('https://gatilho')).map((d) => d.corpo.text), ['Issue #12']);
    assert.equal(invalida.milestone, null);
    assert.equal(valida.milestone.title, 'Piloto');
  });

  test('workflow_dispatch com issue não valida o contrato: é o disparo de teste', async () => {
    const gh = githubDeMentira();
    Object.assign(gh.dados.issue, { body: 'só texto', labels: [] });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    assert.equal(gh.escritas.filter((e) => e.url.startsWith('https://gatilho')).length, 1);
    assert.equal(gh.dados.issue.milestone.title, 'Piloto');
  });

  test('workflow_dispatch com issue dispara essa issue direto', async () => {
    const gh = githubDeMentira({ comentarios: [{ body: '<!-- piloto:reserva etapa=2 -->', created_at: '2026-10-27T11:30:00Z' }] });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    assert.equal(gh.escritas.filter((e) => e.url.startsWith('https://gatilho')).length, 1);
  });
});
