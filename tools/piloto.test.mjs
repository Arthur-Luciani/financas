// Testes do Piloto: node --test tools/ (sem rede: o GitHub entra como dados ou como um fetch de mentira)
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, test } from 'node:test';
import { TIPOS_IMPLEMENTAVEIS, lerFormulario } from './verificar.mjs';
import {
  DISPARO_HORAS, MAX_HISTORICO, MAX_TENTATIVAS, PARADO_HORAS, SEM_SINAL_HORAS,
  comDebrief, contratoDaIssue, corpoDoPrFinal, deConfianca, etapaDaVez, eventoDaSessao, eventoDoVigia, executar, handoffsDoPlano, marcarEtapa, mensagemDoCommit,
  haQuanto, lerComando, nomeDaEntrega, perguntaDoPiloto, planoDaIssue, portao, textoDaEntrega, textoDaParada, textoDaRecusa, textoDoDisparo,
  textoDoPainel, tipoDaMaioria, transicao,
  LIMITES_DA_PROVA, falaDaSessao, marcadorDaIdeia, textoDaIdeia, textoDaProva,
  donoDoRepositorio, marcadorDaRevisao, textoDaRevisao,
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
const contrato = (extra = {}) => ({ numero: 3, revisar: 'não', ...extra });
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

// ---------- a máquina de estados: uma linha da tabela do plano (docs/plan/piloto-legivel.md) por teste ----------

const AGORA = new Date('2026-11-11T12:00:00Z');
const horasAtras = (h) => new Date(AGORA.getTime() - h * 3600_000).toISOString();
/** O contexto de uma issue grande com o plano na main, na etapa 2 de 3. */
const ctxDe = (extra = {}) => ({
  agora: AGORA, issue: 514, contrato: { valido: true, faltas: [] }, grande: true, planoNaMain: true,
  etapaDaVez: 2, proximaEtapa: 3, entrega: 'entrega/514-piloto-legivel', prDaEtapa: null, ...extra,
});
const est = (estado, extra = {}) => ({
  versao: 1, issue: 514, estado, etapa: 2, desde: horasAtras(0.5), tentativas: 0, entrega: 'entrega/514-piloto-legivel', pr: null,
  painel: 9, sessao: null, pergunta: null, resposta: null, anterior: null, historico: [], ...extra,
});
/** Os efeitos como texto curto, para comparar o conjunto: `reagir:entendi`, `comentar:parada`, `disparar`. */
const efeitos = (r) => r.efeitos.map((e) => [e.tipo, e.reacao ?? e.texto].filter(Boolean).join(':')).sort();
const PERGUNTA = { texto: 'A ou B?', porque: 'x', opcoes: [{ letra: 'A', texto: 'a', recomendada: true }], feito: 'tudo', branch: 'feat/514-x' };

describe('transicao: as linhas da tabela', () => {
  for (const de of [null, 'pausada', 'concluida']) {
    const anterior = de === 'pausada' ? est('pausada', { anterior: 'executando', historico: [{ em: horasAtras(3), de: 'executando', para: 'pausada', evento: 'pausar', nota: '' }] })
      : de === 'concluida' ? est('concluida', { pr: 30, tentativas: 2, historico: [{ em: horasAtras(3), de: 'em_revisao', para: 'concluida', evento: 'fechada', nota: '' }] })
        : null;

    test(`${de ?? 'sem estado'} + iniciar, contrato inválido: estado igual e a recusa com as faltas`, () => {
      const r = transicao(anterior, { tipo: 'iniciar' }, ctxDe({ contrato: { valido: false, faltas: ['`## Pronto quando`'] } }));
      assert.equal(r.valida, true);
      assert.equal(r.estado?.estado ?? null, de);
      assert.deepEqual(r.efeitos, [{ tipo: 'comentar', texto: 'recusa', faltas: ['`## Pronto quando`'] }]);
    });

    test(`${de ?? 'sem estado'} + iniciar, grande sem plano na main: aguardando_plano`, () => {
      const r = transicao(anterior, { tipo: 'iniciar' }, ctxDe({ planoNaMain: false, entrega: null }));
      assert.equal(r.estado.estado, 'aguardando_plano');
      assert.deepEqual(efeitos(r), ['painel', 'reagir:entendi']);
    });

    test(`${de ?? 'sem estado'} + iniciar, com o PR da etapa aberto: em_revisao, guardando o PR`, () => {
      const r = transicao(anterior, { tipo: 'iniciar' }, ctxDe({ prDaEtapa: 77 }));
      assert.equal(r.estado.estado, 'em_revisao');
      assert.equal(r.estado.pr, 77);
      assert.deepEqual(efeitos(r), ['painel', 'reagir:entendi']);
    });

    test(`${de ?? 'sem estado'} + iniciar, plano na main (ou issue pequena): disparada na etapa da vez`, () => {
      for (const extra of [{}, { grande: false, planoNaMain: false, entrega: null }]) {
        const r = transicao(anterior, { tipo: 'iniciar' }, ctxDe(extra));
        assert.equal(r.estado.estado, 'disparada');
        assert.equal(r.estado.etapa, 2);
        assert.equal(r.estado.tentativas, 0);
        assert.equal(r.estado.anterior, null);
        assert.equal(r.estado.desde, AGORA.toISOString());
        assert.equal(r.estado.entrega, extra.grande === false ? null : 'entrega/514-piloto-legivel');
        assert.deepEqual(efeitos(r), ['disparar', 'painel', 'reagir:entendi']);
      }
    });
  }

  test('iniciar em pausada guarda o painel e o histórico', () => {
    const r = transicao(est('pausada', { anterior: 'executando', painel: 42, historico: [{ evento: 'pausar' }] }), { tipo: 'iniciar' }, ctxDe());
    assert.equal(r.estado.painel, 42);
    assert.deepEqual(r.estado.historico.map((h) => h.evento), ['pausar', 'iniciar']);
  });

  test('iniciar em concluida (a issue reaberta) recomeça como sem estado, guardando o painel e o histórico', () => {
    const r = transicao(est('concluida', { painel: 42, pr: 30, tentativas: 2, pergunta: PERGUNTA, resposta: 'A', historico: [{ evento: 'fechada' }] }), { tipo: 'iniciar' }, ctxDe());
    assert.equal(r.valida, true);
    assert.equal(r.estado.estado, 'disparada');
    assert.equal(r.estado.painel, 42);
    assert.equal(r.estado.pr, null);
    assert.equal(r.estado.tentativas, 0);
    assert.equal(r.estado.pergunta, null);
    assert.equal(r.estado.resposta, null);
    assert.deepEqual(r.estado.historico.map((h) => [h.evento, h.de, h.para]), [['fechada', undefined, undefined], ['iniciar', 'concluida', 'disparada']]);
  });

  test('aguardando_plano + plano: disparada, com a entrega', () => {
    const r = transicao(est('aguardando_plano', { entrega: null }), { tipo: 'plano' }, ctxDe());
    assert.equal(r.estado.estado, 'disparada');
    assert.equal(r.estado.entrega, 'entrega/514-piloto-legivel');
    assert.deepEqual(efeitos(r), ['disparar', 'painel']);
  });

  test('disparada + comecei: executando', () => {
    const r = transicao(est('disparada', { tentativas: 1 }), { tipo: 'comecei' }, ctxDe());
    assert.equal(r.estado.estado, 'executando');
    assert.equal(r.estado.tentativas, 1);
    assert.deepEqual(efeitos(r), ['painel']);
  });

  for (const de of ['disparada', 'executando']) {
    test(`${de} + parei: parada, com a pergunta`, () => {
      const r = transicao(est(de), { tipo: 'parei', pergunta: PERGUNTA }, ctxDe());
      assert.equal(r.estado.estado, 'parada');
      assert.deepEqual(r.estado.pergunta, PERGUNTA);
      assert.deepEqual(efeitos(r), ['comentar:parada', 'painel']);
    });

    test(`${de} + pr: em_revisao, com o PR, e as tentativas voltam a 0`, () => {
      const r = transicao(est(de, { tentativas: 2 }), { tipo: 'pr', numero: 520 }, ctxDe());
      assert.equal(r.estado.estado, 'em_revisao');
      assert.equal(r.estado.pr, 520);
      assert.equal(r.estado.tentativas, 0);
      assert.deepEqual(efeitos(r), ['painel']);
    });
  }

  test('parada + seguir: disparada, com a resposta junto da pergunta (a sessão lê as opções); as tentativas voltam a 0', () => {
    const r = transicao(est('parada', { pergunta: PERGUNTA, tentativas: 2 }), { tipo: 'seguir', texto: 'A' }, ctxDe());
    assert.equal(r.estado.estado, 'disparada');
    assert.equal(r.estado.resposta, 'A');
    assert.deepEqual(r.estado.pergunta, PERGUNTA);
    assert.equal(r.estado.tentativas, 0);
    assert.deepEqual(efeitos(r), ['disparar', 'painel', 'reagir:entendi']);
  });

  test('em_revisao + aprovado: estado igual e o merge do PR', () => {
    const anterior = est('em_revisao', { pr: 520 });
    const r = transicao(anterior, { tipo: 'aprovado', numero: 520, sha: 'abc1234' }, ctxDe());
    assert.equal(r.estado.estado, 'em_revisao');
    assert.equal(r.estado.desde, anterior.desde);
    assert.deepEqual(r.efeitos, [{ tipo: 'mergear', numero: 520, sha: 'abc1234' }]);
  });

  test('em_revisao + mergeada, com próxima etapa: disparada na seguinte, com o [x]', () => {
    const r = transicao(est('em_revisao', { pr: 520, tentativas: 1, resposta: 'A' }), { tipo: 'mergeada', numero: 520, etapa: 2 }, ctxDe());
    assert.equal(r.estado.estado, 'disparada');
    assert.equal(r.estado.etapa, 3);
    assert.equal(r.estado.pr, null);
    assert.equal(r.estado.resposta, null);
    assert.equal(r.estado.tentativas, 0);
    assert.deepEqual(efeitos(r), ['disparar', 'marcar', 'painel']);
    assert.deepEqual(r.efeitos.find((e) => e.tipo === 'marcar'), { tipo: 'marcar', etapa: 2 });
  });

  test('em_revisao + mergeada, na última etapa: debrief, com o [x], a sessão do debrief e o painel, sem o PR final', () => {
    const r = transicao(est('em_revisao', { pr: 520, tentativas: 1, resposta: 'A' }), { tipo: 'mergeada', numero: 520, etapa: 2 }, ctxDe({ proximaEtapa: null }));
    assert.equal(r.estado.estado, 'debrief');
    assert.equal(r.estado.pr, null);
    assert.equal(r.estado.resposta, null);
    assert.equal(r.estado.tentativas, 0);
    assert.equal(r.estado.desde, AGORA.toISOString());
    assert.deepEqual(efeitos(r), ['disparar', 'marcar', 'painel']);
  });

  test('em_revisao + mergeada, na última etapa da issue reaberta: o debrief da entrega anterior sai, e a prova dele também', () => {
    const antigos = [{ tipo: 'mapa', url: URL_MAPA, em: horasAtras(90) }, { tipo: 'debrief', url: URL_DEBRIEF, em: horasAtras(80) }];
    const r = transicao(est('em_revisao', { pr: 520, artefatos: antigos, provaDoDebrief: 'respondida' }), { tipo: 'mergeada', numero: 520, etapa: 2 }, ctxDe({ proximaEtapa: null }));
    assert.equal(r.estado.estado, 'debrief');
    assert.deepEqual(r.estado.artefatos.map((a) => a.tipo), ['mapa']);
    assert.equal(r.estado.provaDoDebrief, null);
    const prazo = transicao({ ...r.estado, desde: horasAtras(SEM_SINAL_HORAS + 1) }, { tipo: 'relogio', prParado: null }, ctxDe());
    assert.equal(textoDaEntrega({ ...prazo.estado, pr: 50 }), 'Entrega pronta para a sua revisão: PR #50.\n\nO debrief não chegou no prazo: o PR final abriu sem ele.');
  });

  test('em_revisao + mergeada, na última etapa de um estado sem entrega: entrega_aberta, com o PR final e o aviso, como antes', () => {
    const r = transicao(est('em_revisao', { pr: 520, entrega: null }), { tipo: 'mergeada', numero: 520, etapa: 2 }, ctxDe({ proximaEtapa: null }));
    assert.equal(r.estado.estado, 'entrega_aberta');
    assert.deepEqual(efeitos(r), ['comentar:entrega', 'marcar', 'painel', 'pr_final']);
  });

  test('debrief + artefato debrief: entrega_aberta, o PR final (antes do aviso), a prova do debrief pendente e o painel', () => {
    const r = transicao(est('debrief', { etapa: 3 }), { tipo: 'artefato', artefato: { tipo: 'debrief', url: URL_DEBRIEF } }, ctxDe());
    assert.equal(r.estado.estado, 'entrega_aberta');
    assert.equal(r.estado.provaDoDebrief, 'pendente');
    assert.deepEqual(r.estado.artefatos, [{ tipo: 'debrief', url: URL_DEBRIEF, em: AGORA.toISOString() }]);
    assert.deepEqual(r.efeitos.map((e) => e.texto ? `${e.tipo}:${e.texto}` : e.tipo), ['pr_final', 'comentar:entrega', 'painel']);
  });

  test(`debrief + relogio, há mais de ${SEM_SINAL_HORAS} horas: entrega_aberta com o PR final sem o link, sem nova tentativa`, () => {
    const r = transicao(est('debrief', { desde: horasAtras(SEM_SINAL_HORAS + 0.1) }), { tipo: 'relogio', prParado: null }, ctxDe());
    assert.equal(r.estado.estado, 'entrega_aberta');
    assert.equal(r.estado.tentativas, 0);
    assert.equal(r.estado.provaDoDebrief ?? null, null);
    assert.deepEqual(r.efeitos.map((e) => e.texto ? `${e.tipo}:${e.texto}` : e.tipo), ['pr_final', 'comentar:entrega', 'painel']);
  });

  test('debrief + relogio dentro do prazo: nada', () => {
    const antes = est('debrief', { desde: horasAtras(SEM_SINAL_HORAS - 0.1) });
    const r = transicao(antes, { tipo: 'relogio', prParado: null }, ctxDe());
    assert.equal(r.nada, true);
    assert.equal(r.estado, antes);
  });

  test('entrega_aberta + artefato debrief (depois do prazo): o mesmo estado, o link no PR final e o painel; a prova do debrief pendente', () => {
    const antes = est('entrega_aberta', { pr: 560 });
    const r = transicao(antes, { tipo: 'artefato', artefato: { tipo: 'debrief', url: URL_DEBRIEF } }, ctxDe());
    assert.equal(r.estado.estado, 'entrega_aberta');
    assert.equal(r.estado.desde, antes.desde);
    assert.equal(r.estado.provaDoDebrief, 'pendente');
    assert.deepEqual(r.estado.artefatos.map((a) => a.url), [URL_DEBRIEF]);
    assert.deepEqual(efeitos(r), ['debrief_no_pr_final', 'painel']);
    const respondida = transicao(est('entrega_aberta', { provaDoDebrief: 'respondida' }), { tipo: 'artefato', artefato: { tipo: 'debrief', url: URL_DEBRIEF } }, ctxDe());
    assert.equal(respondida.estado.provaDoDebrief, 'respondida', 'a prova já respondida não volta a pendente');
  });

  test('debrief: o pausar e o /piloto prova são inválidos (😕); o status e o fechada valem', () => {
    for (const tipo of ['pausar', 'prova']) {
      const r = transicao(est('debrief'), { tipo }, ctxDe());
      assert.equal(r.valida, false, tipo);
      assert.deepEqual(r.efeitos, [{ tipo: 'reagir', reacao: 'confuso' }], tipo);
    }
    assert.equal(transicao(est('debrief'), { tipo: 'status' }, ctxDe()).valida, true);
    assert.equal(transicao(est('debrief'), { tipo: 'fechada' }, ctxDe()).estado.estado, 'concluida');
  });

  test(`disparada + relogio, há mais de ${DISPARO_HORAS} hora: dispara de novo e soma a tentativa`, () => {
    const r = transicao(est('disparada', { desde: horasAtras(DISPARO_HORAS + 0.1) }), { tipo: 'relogio', prParado: null }, ctxDe());
    assert.equal(r.estado.estado, 'disparada');
    assert.equal(r.estado.tentativas, 1);
    assert.equal(r.estado.desde, AGORA.toISOString());
    assert.deepEqual(efeitos(r), ['disparar', 'painel']);
  });

  test(`executando + relogio, sem sinal há mais de ${SEM_SINAL_HORAS} horas: disparada, tentativa + 1`, () => {
    const r = transicao(est('executando', { desde: horasAtras(SEM_SINAL_HORAS + 0.1) }), { tipo: 'relogio', prParado: null }, ctxDe());
    assert.equal(r.estado.estado, 'disparada');
    assert.equal(r.estado.tentativas, 1);
    assert.deepEqual(efeitos(r), ['disparar', 'painel']);
  });

  test('em_revisao + relogio com o PR parado: disparada, tentativa + 1, guardando o PR', () => {
    const r = transicao(est('em_revisao', { pr: 520, desde: horasAtras(30) }), { tipo: 'relogio', prParado: 'o CI terminou em failure' }, ctxDe());
    assert.equal(r.estado.estado, 'disparada');
    assert.equal(r.estado.tentativas, 1);
    assert.equal(r.estado.pr, 520);
    assert.deepEqual(efeitos(r), ['disparar', 'painel']);
  });

  for (const [de, extra, evento] of [
    ['disparada', { desde: horasAtras(DISPARO_HORAS + 1) }, { prParado: null }],
    ['executando', { desde: horasAtras(SEM_SINAL_HORAS + 1) }, { prParado: null }],
    ['em_revisao', { pr: 520 }, { prParado: 'conflito com a entrega' }],
  ]) {
    test(`${de} + relogio na ${MAX_TENTATIVAS}ª tentativa: parada, com a pergunta do próprio Piloto`, () => {
      const r = transicao(est(de, { tentativas: MAX_TENTATIVAS - 1, ...extra }), { tipo: 'relogio', ...evento }, ctxDe());
      assert.equal(r.estado.estado, 'parada');
      assert.deepEqual(r.estado.pergunta, perguntaDoPiloto(2));
      assert.deepEqual(efeitos(r), ['comentar:parada', 'painel']);
    });
  }

  for (const de of ['aguardando_plano', 'disparada', 'executando', 'parada', 'em_revisao', 'entrega_aberta']) {
    test(`${de} + pausar: pausada, guardando o anterior`, () => {
      const r = transicao(est(de), { tipo: 'pausar' }, ctxDe());
      assert.equal(r.estado.estado, 'pausada');
      assert.equal(r.estado.anterior, de);
      assert.deepEqual(efeitos(r), ['painel', 'reagir:entendi']);
    });
  }

  for (const de of ['aguardando_plano', 'disparada', 'executando', 'parada', 'em_revisao', 'entrega_aberta', 'pausada']) {
    test(`${de} + status: estado igual, o painel e a reação`, () => {
      const anterior = est(de);
      const r = transicao(anterior, { tipo: 'status' }, ctxDe());
      assert.equal(r.estado.estado, de);
      assert.equal(r.estado.desde, anterior.desde);
      assert.deepEqual(efeitos(r), ['painel', 'reagir:entendi']);
    });

    test(`${de} + fechada: concluida`, () => {
      const r = transicao(est(de), { tipo: 'fechada' }, ctxDe());
      assert.equal(r.estado.estado, 'concluida');
      assert.deepEqual(efeitos(r), ['painel']);
    });
  }
});

describe('transicao: os pares inválidos', () => {
  const invalido = (estado, evento, contexto = ctxDe()) => {
    const r = transicao(estado, evento, contexto);
    assert.equal(r.valida, false, `${estado?.estado} + ${evento.tipo}`);
    assert.equal(r.estado, estado, 'o estado não muda');
    assert.ok(r.aviso);
    return r;
  };

  test('seguir fora de parada: o estado não muda e o comando ganha 😕', () => {
    for (const de of ['aguardando_plano', 'disparada', 'executando', 'em_revisao', 'entrega_aberta', 'pausada', 'concluida']) {
      assert.deepEqual(invalido(est(de), { tipo: 'seguir', texto: 'A' }).efeitos, [{ tipo: 'reagir', reacao: 'confuso' }]);
    }
    assert.deepEqual(invalido(null, { tipo: 'seguir', texto: 'A' }).efeitos, [{ tipo: 'reagir', reacao: 'confuso' }]);
  });

  test('comecei em parada e pr em aguardando_plano: só o aviso, sem reação', () => {
    assert.deepEqual(invalido(est('parada'), { tipo: 'comecei' }).efeitos, []);
    assert.deepEqual(invalido(est('aguardando_plano'), { tipo: 'pr', numero: 1 }).efeitos, []);
  });

  test('qualquer evento em concluida, menos o iniciar, o artefato e a prova, é inválido (o relogio também)', () => {
    for (const tipo of ['seguir', 'pausar', 'status', 'plano', 'comecei', 'parei', 'pr', 'aprovado', 'mergeada', 'fechada', 'relogio']) {
      const r = invalido(est('concluida'), { tipo });
      assert.deepEqual(r.efeitos, ['seguir', 'pausar', 'status'].includes(tipo) ? [{ tipo: 'reagir', reacao: 'confuso' }] : [], tipo);
    }
  });

  test('iniciar com a issue já no Piloto é inválido', () => {
    for (const de of ['aguardando_plano', 'disparada', 'executando', 'parada', 'em_revisao', 'entrega_aberta']) {
      assert.deepEqual(invalido(est(de), { tipo: 'iniciar' }).efeitos, [{ tipo: 'reagir', reacao: 'confuso' }]);
    }
  });

  test('iniciar sem etapa pendente (tudo em [x]) é inválido, sem estado, em pausada ou em concluida', () => {
    for (const anterior of [null, est('pausada', { anterior: 'entrega_aberta' }), est('concluida')]) {
      assert.deepEqual(invalido(anterior, { tipo: 'iniciar' }, ctxDe({ etapaDaVez: null, proximaEtapa: null })).efeitos, [{ tipo: 'reagir', reacao: 'confuso' }]);
    }
  });

  test('pausar em pausada, e os eventos sem estado que não são o iniciar', () => {
    invalido(est('pausada'), { tipo: 'pausar' });
    for (const tipo of ['status', 'pausar', 'fechada', 'comecei', 'mergeada', 'relogio']) invalido(null, { tipo });
  });

  test('mergeada de outra etapa (o evento repetido) não marca a seguinte', () => {
    const r = invalido(est('em_revisao', { etapa: 3 }), { tipo: 'mergeada', numero: 520, etapa: 2 });
    assert.deepEqual(r.efeitos, []);
    assert.match(r.aviso, /etapa 2/);
  });

  test('mergeada e aprovado fora de em_revisao', () => {
    invalido(est('disparada'), { tipo: 'mergeada', numero: 520, etapa: 2 });
    invalido(est('executando'), { tipo: 'aprovado', numero: 520 });
  });
});

describe('transicao: o relógio, as tentativas e o histórico', () => {
  test('relogio dentro do prazo, ou com o PR esperando o usuário, não muda nada e não avisa', () => {
    for (const [de, extra, prParado] of [['disparada', { desde: horasAtras(0.5) }, null], ['executando', { desde: horasAtras(5) }, null], ['em_revisao', {}, null]]) {
      const anterior = est(de, extra);
      const r = transicao(anterior, { tipo: 'relogio', prParado }, ctxDe());
      assert.equal(r.valida, true);
      assert.equal(r.nada, true);
      assert.equal(r.estado, anterior);
      assert.deepEqual(r.efeitos, []);
      assert.equal(r.aviso, null);
    }
  });

  test('relogio em parada, pausada, aguardando_plano e entrega_aberta não faz nada', () => {
    for (const de of ['parada', 'pausada', 'aguardando_plano', 'entrega_aberta']) {
      const r = transicao(est(de, { desde: horasAtras(100) }), { tipo: 'relogio', prParado: 'x' }, ctxDe());
      assert.equal(r.nada, true, de);
    }
  });

  test(`${MAX_TENTATIVAS} relogio seguidos em executando sem sinal levam a parada`, () => {
    let estado = est('executando');
    let agora = AGORA;
    const estados = [];
    for (let i = 0; i < MAX_TENTATIVAS; i++) {
      agora = new Date(agora.getTime() + (SEM_SINAL_HORAS + 1) * 3600_000);
      estado = transicao(estado, { tipo: 'relogio', prParado: null }, ctxDe({ agora })).estado;
      estados.push(`${estado.estado}:${estado.tentativas}`);
      if (estado.estado === 'disparada') estado = transicao(estado, { tipo: 'comecei' }, ctxDe({ agora })).estado;
    }
    assert.deepEqual(estados, ['disparada:1', 'disparada:2', 'parada:2']);
    assert.equal(estado.pergunta.texto, perguntaDoPiloto(2).texto);
  });

  test('pr, mergeada e seguir zeram a contagem', () => {
    assert.equal(transicao(est('executando', { tentativas: 2 }), { tipo: 'pr', numero: 1 }, ctxDe()).estado.tentativas, 0);
    assert.equal(transicao(est('em_revisao', { tentativas: 2 }), { tipo: 'mergeada', numero: 1, etapa: 2 }, ctxDe()).estado.tentativas, 0);
    assert.equal(transicao(est('parada', { tentativas: 2 }), { tipo: 'seguir', texto: '' }, ctxDe()).estado.tentativas, 0);
  });

  test('o histórico ganha uma entrada por transição válida', () => {
    const r = transicao(est('disparada', { historico: [{ evento: 'iniciar' }] }), { tipo: 'comecei' }, ctxDe());
    assert.deepEqual(r.estado.historico.at(-1), { em: AGORA.toISOString(), de: 'disparada', para: 'executando', evento: 'comecei', nota: 'etapa 2' });
    assert.equal(r.estado.historico.length, 2);
    assert.equal(transicao(null, { tipo: 'iniciar' }, ctxDe()).estado.historico[0].de, null);
  });

  test(`o histórico fica nas últimas ${MAX_HISTORICO} transições`, () => {
    const cheio = Array.from({ length: MAX_HISTORICO }, (_, i) => ({ evento: `e${i}` }));
    const r = transicao(est('disparada', { historico: cheio }), { tipo: 'comecei' }, ctxDe());
    assert.equal(r.estado.historico.length, MAX_HISTORICO);
    assert.equal(r.estado.historico[0].evento, 'e1');
    assert.equal(r.estado.historico.at(-1).evento, 'comecei');
  });

  test('a transição não muda o estado que recebeu', () => {
    const anterior = est('disparada');
    const copia = structuredClone(anterior);
    transicao(anterior, { tipo: 'comecei' }, ctxDe());
    assert.deepEqual(anterior, copia);
  });

  test('a mensagem do commit diz a issue, de onde, para onde e o evento', () => {
    assert.equal(mensagemDoCommit(514, 'disparada', 'executando', 'comecei'), 'piloto: #514 disparada → executando (comecei)');
    assert.equal(mensagemDoCommit(514, null, 'disparada', 'iniciar'), 'piloto: #514 sem estado → disparada (iniciar)');
  });
});

describe('eventoDaSessao: o client_payload do repository_dispatch', () => {
  const estado = (extra = {}) => est('executando', { etapa: 2, ...extra });
  const pergunta = { texto: 'A ou B?', porque: 'x', opcoes: [{ letra: 'A', texto: 'a', recomendada: true }], feito: 'tudo', branch: 'feat/514-x' };

  test('comecei, parei e pr viram o evento da máquina com os mesmos campos', () => {
    assert.deepEqual(eventoDaSessao({ issue: 514, etapa: 2, evento: 'comecei' }, estado()), { evento: { tipo: 'comecei', etapa: 2 } });
    assert.deepEqual(eventoDaSessao({ issue: 514, etapa: 2, evento: 'parei', dados: { pergunta } }, estado()), { evento: { tipo: 'parei', etapa: 2, pergunta } });
    assert.deepEqual(eventoDaSessao({ issue: 514, etapa: 2, evento: 'pr', dados: { numero: 520 } }, estado()), { evento: { tipo: 'pr', etapa: 2, numero: 520 } });
  });

  test('a issue e a etapa podem vir como texto (o JSON do gh api)', () => {
    assert.deepEqual(eventoDaSessao({ issue: '514', etapa: '2', evento: 'comecei' }, estado()), { evento: { tipo: 'comecei', etapa: 2 } });
  });

  test('sem issue, sem etapa ou com evento desconhecido: aviso', () => {
    for (const payload of [null, {}, { etapa: 2, evento: 'comecei' }, { issue: 'x', etapa: 2, evento: 'comecei' }, { issue: 514, evento: 'comecei' }, { issue: 514, etapa: 0, evento: 'comecei' }]) {
      assert.ok(eventoDaSessao(payload, estado()).aviso, JSON.stringify(payload));
    }
    for (const evento of [undefined, 'iniciar', 'seguir', 'mergeada', 'aprovado', 'relogio', 'acabei']) {
      assert.match(eventoDaSessao({ issue: 514, etapa: 2, evento }, estado()).aviso, /evento/);
    }
  });

  test('parei exige a pergunta com texto e ao menos uma opção', () => {
    for (const dados of [undefined, {}, { pergunta: {} }, { pergunta: { texto: '  ', opcoes: pergunta.opcoes } }, { pergunta: { texto: 'A?' } }, { pergunta: { texto: 'A?', opcoes: [] } }]) {
      assert.match(eventoDaSessao({ issue: 514, etapa: 2, evento: 'parei', dados }, estado()).aviso, /pergunta|opç/, JSON.stringify(dados));
    }
  });

  test('parei recusa a opção sem letra ou sem texto', () => {
    for (const opcoes of [[null], ['A'], [{ letra: 'A' }], [{ texto: 'a' }], [{ letra: ' ', texto: 'a' }], [pergunta.opcoes[0], { letra: 'B', texto: 2 }]]) {
      assert.match(eventoDaSessao({ issue: 514, etapa: 2, evento: 'parei', dados: { pergunta: { texto: 'A?', opcoes } } }, estado()).aviso, /opção/, JSON.stringify(opcoes));
    }
  });

  test('pr exige o número do PR', () => {
    for (const dados of [undefined, {}, { numero: 'abc' }, { numero: 0 }]) {
      assert.match(eventoDaSessao({ issue: 514, etapa: 2, evento: 'pr', dados }, estado()).aviso, /número/, JSON.stringify(dados));
    }
  });

  test('a etapa tem de ser a do estado; sem estado, a issue não está no Piloto', () => {
    assert.match(eventoDaSessao({ issue: 514, etapa: 3, evento: 'comecei' }, estado()).aviso, /etapa 3.*etapa 2/);
    assert.match(eventoDaSessao({ issue: 514, etapa: 2, evento: 'comecei' }, null).aviso, /não está no Piloto/);
  });
});

describe('lerComando: o comando no comentário do usuário', () => {
  test('/piloto iniciar, pausar e status, sem diferenciar maiúsculas', () => {
    assert.deepEqual(lerComando('/piloto iniciar'), { tipo: 'iniciar' });
    assert.deepEqual(lerComando('/piloto pausar'), { tipo: 'pausar' });
    assert.deepEqual(lerComando('/piloto status'), { tipo: 'status' });
    assert.deepEqual(lerComando('/PILOTO Iniciar'), { tipo: 'iniciar' });
    assert.deepEqual(lerComando('  /piloto   status  \n'), { tipo: 'status' });
  });

  test('/seguir leva o texto inteiro depois da palavra, com as maiúsculas dele', () => {
    assert.deepEqual(lerComando('/seguir A'), { tipo: 'seguir', texto: 'A' });
    assert.deepEqual(lerComando('/seguir pode ir com a A, mas sem o campo X'), { tipo: 'seguir', texto: 'pode ir com a A, mas sem o campo X' });
    assert.deepEqual(lerComando('/Seguir B'), { tipo: 'seguir', texto: 'B' });
  });

  test('/seguir sozinho segue a recomendada: texto vazio', () => {
    assert.deepEqual(lerComando('/seguir'), { tipo: 'seguir', texto: '' });
    assert.deepEqual(lerComando('/seguir   '), { tipo: 'seguir', texto: '' });
  });

  test('só a primeira linha é o comando; o resto do comentário vai com o /seguir como contexto', () => {
    assert.deepEqual(lerComando('/seguir A\r\n\r\nE renomeie o campo para `valor`.'), { tipo: 'seguir', texto: 'A\n\nE renomeie o campo para `valor`.' });
    assert.deepEqual(lerComando('/seguir\nsegue a A'), { tipo: 'seguir', texto: 'segue a A' });
    assert.deepEqual(lerComando('/piloto pausar\nvou olhar à mão'), { tipo: 'pausar' });
    assert.equal(lerComando('Olha isto:\n/piloto iniciar'), null);
  });

  test('o que não é comando dá null', () => {
    for (const texto of ['/piloto qualquer', '/piloto', '/piloto iniciar agora', '/seguirA', 'piloto iniciar', 'seguir A', '', null, undefined]) {
      assert.equal(lerComando(texto), null, String(texto));
    }
  });
});

describe('eventoDoVigia', () => {
  const agora = AGORA.getTime();
  const base = { aberta: true, planoNaMain: false, pr: null, avaliado: null, agora };
  const prAberto = { number: 520, state: 'open', merged_at: null, etapa: 2, head: { sha: 'abc1234' } };
  const avaliado = (portao, h = 3) => ({ numero: 520, portao, ultimaAtividade: horasAtras(h) });

  test('issue fechada vira fechada; concluida não recebe nada', () => {
    assert.deepEqual(eventoDoVigia({ ...base, estado: est('executando'), aberta: false }), { tipo: 'fechada' });
    assert.equal(eventoDoVigia({ ...base, estado: est('concluida'), aberta: false }), null);
  });

  test('aguardando_plano recebe o plano quando ele chega à main, e nada antes', () => {
    assert.deepEqual(eventoDoVigia({ ...base, estado: est('aguardando_plano'), planoNaMain: true }), { tipo: 'plano' });
    assert.equal(eventoDoVigia({ ...base, estado: est('aguardando_plano') }), null);
  });

  test('parada, pausada e entrega_aberta não recebem o relógio', () => {
    for (const de of ['parada', 'pausada', 'entrega_aberta']) assert.equal(eventoDoVigia({ ...base, estado: est(de) }), null, de);
  });

  test('disparada, executando e debrief recebem o relógio', () => {
    for (const de of ['disparada', 'executando', 'debrief']) assert.deepEqual(eventoDoVigia({ ...base, estado: est(de) }), { tipo: 'relogio', prParado: null });
  });

  test('em_revisao: o PR mergeado vira mergeada; o que passa no portão, aprovado', () => {
    const estado = est('em_revisao', { pr: 520 });
    assert.deepEqual(eventoDoVigia({ ...base, estado, pr: { ...prAberto, state: 'closed', merged_at: horasAtras(1) } }), { tipo: 'mergeada', numero: 520, etapa: 2 });
    assert.deepEqual(eventoDoVigia({ ...base, estado, pr: prAberto, avaliado: avaliado({ merge: true }) }), { tipo: 'aprovado', numero: 520, sha: 'abc1234' });
  });

  test('em_revisao: o PR fechado sem merge conta como parado', () => {
    const fechado = { ...prAberto, state: 'closed', merged_at: null };
    assert.deepEqual(eventoDoVigia({ ...base, estado: est('em_revisao', { pr: 520 }), pr: fechado }), { tipo: 'relogio', prParado: 'o PR #520 foi fechado sem merge' });
  });

  test(`em_revisao: o PR parado há mais de ${PARADO_HORAS} horas por motivo da sessão vira o relógio com o motivo`, () => {
    const estado = est('em_revisao', { pr: 520 });
    const daSessao = { merge: false, motivo: 'o CI terminou em failure', daSessao: true };
    assert.deepEqual(eventoDoVigia({ ...base, estado, pr: prAberto, avaliado: avaliado(daSessao, PARADO_HORAS + 1) }), { tipo: 'relogio', prParado: 'o CI terminou em failure' });
    assert.deepEqual(eventoDoVigia({ ...base, estado, pr: prAberto, avaliado: avaliado(daSessao, 1) }), { tipo: 'relogio', prParado: null });
    const doUsuario = { merge: false, motivo: 'Revisar: sim', daSessao: false };
    assert.deepEqual(eventoDoVigia({ ...base, estado, pr: prAberto, avaliado: avaliado(doUsuario, 30) }), { tipo: 'relogio', prParado: null });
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

  test('com o debrief, a seção ## Debrief com o link vem logo depois do Closes; sem ele, o corpo de sempre', () => {
    const etapas = [{ numero: 7, titulo: 'chore: a', url: 'https://x/7' }];
    const sem = corpoDoPrFinal({ numero: 299, plano: PLANO, etapas });
    const com = corpoDoPrFinal({ numero: 299, plano: PLANO, etapas, debrief: 'https://claude.ai/artifact/D1' });
    assert.doesNotMatch(sem, /## Debrief/);
    assert.equal(com, sem.replace('Closes #299\n\n', 'Closes #299\n\n## Debrief\n\nhttps://claude.ai/artifact/D1\n\n'));
  });

  test('comDebrief põe a seção uma vez só, e só com link', () => {
    const corpo = 'Closes #299\n\n## Etapas\n\n- x\n';
    const com = comDebrief(corpo, 'https://claude.ai/artifact/D1');
    assert.equal(com, 'Closes #299\n\n## Debrief\n\nhttps://claude.ai/artifact/D1\n\n## Etapas\n\n- x\n');
    assert.equal(comDebrief(com, 'https://claude.ai/artifact/D2'), com);
    assert.equal(comDebrief(corpo, null), corpo);
    assert.equal(comDebrief('Closes #299', 'https://claude.ai/artifact/D1'), 'Closes #299\n\n## Debrief\n\nhttps://claude.ai/artifact/D1\n');
    assert.equal(comDebrief('## Resumo\n\nx', 'https://claude.ai/artifact/D1'), '## Debrief\n\nhttps://claude.ai/artifact/D1\n\n## Resumo\n\nx', 'sem Closes: no topo');
    assert.equal(comDebrief('', 'https://claude.ai/artifact/D1'), '## Debrief\n\nhttps://claude.ai/artifact/D1\n');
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

const b64 = (obj) => Buffer.from(JSON.stringify(obj), 'utf8').toString('base64');

/**
 * Um GitHub mínimo em memória: responde só ao que o `executar` pergunta e registra as escritas. A branch `piloto` e os
 * `estado/<N>.json` ficam em `dados.estados` (o objeto, por issue); `dados.branchDoEstado` diz se a branch existe.
 */
function githubDeMentira(estado = {}) {
  const escritas = [];
  let proximoId = 1000, proximaIssue = 600;
  const dados = {
    issue: { number: 299, title: 'Trabalho grande anda sozinho', state: 'open', body: VALIDO.replace('- [ ] uma\n', '- [x] a\n- [ ] b\n- [ ] c\n'), labels: [{ name: 'manutenção' }] },
    comentarios: [aprovado()],
    pr: pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->' }),
    ci: verde,
    plano: PLANO.replace('**Revisar:** sim', '**Revisar:** não'),
    estados: {},
    branchDoEstado: true,
    ...estado,
  };
  const resposta = (corpo, status = 200) => ({ ok: status < 300, status, json: async () => corpo, text: async () => (typeof corpo === 'string' ? corpo : JSON.stringify(corpo)) });
  const semCorpo = () => ({ ok: true, status: 204, json: async () => { throw new Error('sem corpo'); }, text: async () => '' });
  const fetch = async (url, init = {}) => {
    const metodo = init.method ?? 'GET';
    const u = new URL(url);
    const caminho = u.pathname.replace('/repos/o/r', '');
    const corpo = init.body ? JSON.parse(init.body) : null;
    if (metodo !== 'GET') escritas.push({ metodo, caminho, corpo, token: init.headers?.Authorization, url });
    if (url.startsWith('https://gatilho')) return dados.falharDisparo ? resposta({ message: 'fora' }, 503) : resposta({ claude_code_session_url: 'https://claude.ai/code/s' });

    // a branch piloto e o estado
    if (caminho === '/git/ref/heads/piloto') return dados.branchDoEstado ? resposta({ object: { sha: 'raiz' } }) : resposta({ message: 'Not Found' }, 404);
    if (metodo === 'POST' && caminho === '/git/trees') return resposta({ sha: 'arvore' });
    if (metodo === 'POST' && caminho === '/git/commits') return resposta({ sha: 'commit' });
    if (metodo === 'POST' && caminho === '/git/refs') { dados.branchDoEstado = true; return resposta({ ref: corpo.ref }); }
    const doEstado = /^\/contents\/estado\/(\d+)\.json$/.exec(caminho);
    if (doEstado) {
      const n = Number(doEstado[1]);
      if (metodo === 'PUT') {
        if (!dados.branchDoEstado) return resposta({ message: 'Branch piloto not found' }, 404);
        dados.estados[n] = JSON.parse(Buffer.from(corpo.content, 'base64').toString('utf8'));
        return resposta({ content: { sha: `sha-${escritas.length}` } });
      }
      return dados.branchDoEstado && dados.estados[n] ? resposta({ content: b64(dados.estados[n]), sha: 'sha-lido' }) : resposta({ message: 'Not Found' }, 404);
    }
    if (caminho === '/contents/estado') return dados.branchDoEstado ? resposta(Object.keys(dados.estados).map((n) => ({ name: `${n}.json` }))) : resposta({ message: 'Not Found' }, 404);

    const alvo = metodo === 'PATCH' ? (dados.issues ?? [dados.issue]).find((i) => caminho === `/issues/${i.number}`) : null;
    if (alvo) { Object.assign(alvo, corpo); return resposta(alvo); }
    if (metodo === 'DELETE' && caminho.startsWith('/git/refs/heads/')) return dados.falharDelete ? resposta({ message: 'Reference does not exist' }, 422) : semCorpo();
    if (metodo === 'PUT' && caminho === `/pulls/${dados.pr.number}/merge`) {
      if (dados.falharMerge) return resposta({ message: 'conflito' }, 409);
      // No ensaio de mesa, o merge fecha o PR e o põe entre os fechados da entrega, como o GitHub faria.
      if (dados.registrarMerges) {
        Object.assign(dados.pr, { state: 'closed', merged_at: AGORA_EXEC.toISOString() });
        dados.fechados = [...(dados.fechados ?? []), { ...dados.pr, title: `chore: etapa do PR ${dados.pr.number}`, html_url: `https://x/${dados.pr.number}` }];
      }
      return resposta({ merged: true });
    }
    if (metodo === 'POST' && caminho === '/pulls') return dados.falharPrFinal ? resposta({ message: 'erro' }, 500) : resposta({ number: 50, html_url: 'https://x/50' });
    if (metodo === 'PATCH' && /^\/issues\/comments\/\d+$/.test(caminho)) return dados.falharPainel ? resposta({ message: 'não' }, dados.falharPainel) : resposta({ id: Number(caminho.split('/').pop()) });
    if (metodo === 'POST' && /^\/issues\/comments\/\d+\/reactions$/.test(caminho)) return resposta({ id: 1 });
    if (caminho === '/issues' && metodo === 'GET') return resposta(dados.ideias ?? []);
    if (caminho === '/issues' && metodo === 'POST') return resposta({ number: proximaIssue++ });
    if (caminho === '/issues/299') return resposta(dados.issue);
    const outra = /^\/issues\/(\d+)$/.exec(caminho);
    if (outra && (dados.issues ?? []).some((i) => i.number === Number(outra[1]))) return resposta(dados.issues.find((i) => i.number === Number(outra[1])));
    if (metodo === 'POST' && /^\/issues\/\d+\/comments$/.test(caminho)) {
      if (dados.falharComentario) return resposta({ message: 'erro' }, 500);
      // Com `comentariosDaIssue`, o comentário escrito na issue passa a ser lido de volta, como o GitHub faria.
      if (dados.comentariosDaIssue && caminho === `/issues/${dados.issue.number}/comments`) dados.comentariosDaIssue.push({ body: corpo.body, author_association: 'NONE' });
      return resposta({ id: proximoId++ });
    }
    if (dados.comentariosDaIssue && caminho === `/issues/${dados.issue.number}/comments`) return resposta(dados.comentariosDaIssue);
    if (/^\/issues\/\d+\/comments$/.test(caminho)) return resposta(dados.comentarios);
    if (metodo === 'POST' && /^\/pulls\/\d+\/requested_reviewers$/.test(caminho)) return dados.falharRevisor ? resposta({ message: 'Reviews may only be requested from collaborators' }, 422) : resposta({ number: Number(caminho.split('/')[2]) });
    if (caminho === `/pulls/${dados.pr.number}`) return resposta(dados.pr);
    if (caminho === '/pulls/50' && dados.finalAberto) {
      if (metodo === 'PATCH') dados.corpoDoFinal = corpo.body;
      return resposta({ number: 50, body: dados.corpoDoFinal ?? 'Closes #299\n\n## Etapas\n' });
    }
    if (caminho === '/pulls') {
      const estadoPedido = u.searchParams.get('state');
      if (estadoPedido === 'closed') return resposta(dados.fechados ?? []);
      if (u.searchParams.get('base') === 'main') return resposta(dados.finalAberto ? [{ number: 50 }] : []);
      return resposta(dados.abertos ?? []);
    }
    if (caminho.startsWith('/commits/') && caminho.endsWith('/pulls')) return resposta([dados.pr]);
    if (caminho.startsWith('/actions/runs')) return resposta({ workflow_runs: dados.ci.run ? [{ name: 'CI', ...dados.ci.run }] : [] });
    if (caminho.endsWith('/check-runs')) return resposta({ check_runs: dados.ci.checks });
    if (caminho === '/contents/docs/plan') return resposta(dados.semPlano ? [] : [{ type: 'file', name: 'fluxo.md', path: 'docs/plan/fluxo.md' }]);
    if (caminho === '/contents/docs/plan/fluxo.md') return resposta(dados.plano);
    return resposta({ message: `sem rota ${metodo} ${caminho}` }, 404);
  };
  return { fetch, escritas, dados };
}

const AMBIENTE = { GITHUB_REPOSITORY: 'o/r', GITHUB_TOKEN: 't', PILOTO_GATILHO_URL: 'https://gatilho/fire', PILOTO_GATILHO_TOKEN: 'g', PILOTO_APP_TOKEN: 'p' };
const eventoCi = { workflow_run: { head_sha: SHA, pull_requests: [{ number: 7 }] } };
const AGORA_EXEC = new Date('2026-10-27T12:00:00Z');
const rodar = (gh, nome, evento, ambiente = AMBIENTE, log = () => {}) => executar({ nome, evento, ambiente, fetch: gh.fetch, agora: AGORA_EXEC, log });
const disparos = (gh) => gh.escritas.filter((e) => e.url.startsWith('https://gatilho'));
const gravacoes = (gh) => gh.escritas.filter((e) => e.metodo === 'PUT' && e.caminho.startsWith('/contents/estado/'));
/** O estado da #299 em revisão do PR 7, na etapa 2. */
const emRevisao = (extra = {}) => ({
  versao: 1, issue: 299, estado: 'em_revisao', etapa: 2, desde: '2026-10-27T09:00:00Z', tentativas: 0, entrega: 'entrega/299-fluxo', pr: 7,
  painel: 77, sessao: null, pergunta: null, resposta: null, anterior: null, historico: [], ...extra,
});

describe('executar: a entrada no Piloto', () => {
  test('workflow_dispatch com número cria a branch piloto, grava estado/<N>.json em disparada e dispara', async () => {
    const gh = githubDeMentira({ branchDoEstado: false });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    const commit = gh.escritas.find((e) => e.caminho === '/git/commits');
    assert.deepEqual(commit.corpo.parents, []);
    const arvore = gh.escritas.find((e) => e.caminho === '/git/trees');
    assert.deepEqual(arvore.corpo.tree.map((t) => t.path), ['README.md']);
    assert.equal(gh.escritas.find((e) => e.caminho === '/git/refs').corpo.ref, 'refs/heads/piloto');
    const [primeira] = gravacoes(gh);
    assert.equal(primeira.corpo.branch, 'piloto');
    assert.equal(primeira.corpo.message, 'piloto: #299 sem estado → disparada (iniciar)');
    assert.equal(primeira.token, 'Bearer t');
    const salvo = gh.dados.estados[299];
    assert.equal(salvo.estado, 'disparada');
    assert.equal(salvo.etapa, 2);
    assert.equal(salvo.entrega, 'entrega/299-fluxo');
    assert.equal(salvo.sessao, 'https://claude.ai/code/s');
    assert.equal(salvo.painel, 1000);
    assert.deepEqual(disparos(gh).map((d) => d.corpo), [{ text: 'Issue #299' }]);
    assert.equal(disparos(gh)[0].token, 'Bearer g');
  });

  test('o disparo vem depois da gravação, e o painel antes dela', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    const ordem = gh.escritas.map((e) => (e.url.startsWith('https://gatilho') ? 'disparar' : e.caminho.startsWith('/contents/estado') ? 'gravar' : e.caminho));
    assert.deepEqual(ordem, ['/issues/299/comments', 'gravar', 'disparar', 'gravar']);
  });

  test('a issue grande sem plano na main fica em aguardando_plano, sem disparo', async () => {
    const gh = githubDeMentira({ semPlano: true });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    assert.equal(gh.dados.estados[299].estado, 'aguardando_plano');
    assert.equal(disparos(gh).length, 0);
  });

  test('contrato inválido: a recusa com as faltas, nenhum estado gravado e nenhum disparo', async () => {
    const gh = githubDeMentira();
    Object.assign(gh.dados.issue, { body: '## Etapas\n\n- [ ] uma\n' });
    const logs = [];
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } }, AMBIENTE, (m) => logs.push(m));
    assert.deepEqual(gh.escritas.map((e) => e.caminho), ['/issues/299/comments']);
    assert.match(gh.escritas[0].corpo.body, /Pronto quando/);
    assert.equal(gh.dados.estados[299], undefined);
    assert.ok(logs.some((m) => m.startsWith('::warning::') && m.includes('Pronto quando')));
  });

  test('com o PR da etapa já aberto, entra em em_revisao sem disparar', async () => {
    const gh = githubDeMentira({ abertos: [pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->' })] });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    assert.equal(gh.dados.estados[299].estado, 'em_revisao');
    assert.equal(gh.dados.estados[299].pr, 7);
    assert.equal(disparos(gh).length, 0);
  });

  test('iniciar numa issue fechada não grava nem dispara', async () => {
    const gh = githubDeMentira();
    gh.dados.issue.state = 'closed';
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    assert.deepEqual(gh.escritas, []);
  });

  test('iniciar com a issue já no Piloto não muda nada', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'executando', pr: null }) } });
    const logs = [];
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } }, AMBIENTE, (m) => logs.push(m));
    assert.deepEqual(gh.escritas, []);
    assert.ok(logs.some((m) => m.startsWith('::warning::#299: o evento iniciar não vale no estado executando')));
  });

  test('sem os segredos do gatilho, grava disparada e pula o disparo sem falhar', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } }, { GITHUB_REPOSITORY: 'o/r', GITHUB_TOKEN: 't' });
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(disparos(gh).length, 0);
  });

  test('o disparo que falha deixa disparada gravada, para o relógio redisparar', async () => {
    const gh = githubDeMentira({ falharDisparo: true });
    await assert.rejects(rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } }), /disparo da #299: 503/);
    assert.equal(gh.dados.estados[299].estado, 'disparada');
  });

  test('o efeito que falha antes da gravação não grava a transição', async () => {
    const gh = githubDeMentira({ falharComentario: true });
    await assert.rejects(rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } }), /500/);
    assert.equal(gh.dados.estados[299], undefined);
    assert.equal(disparos(gh).length, 0);
  });
});

describe('executar: o portão e o merge', () => {
  test('CI verde com parecer aprovado: squash, [x], disparada na etapa seguinte e o disparo', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() } });
    await rodar(gh, 'workflow_run', eventoCi);
    const merge = gh.escritas.find((e) => e.caminho === '/pulls/7/merge');
    assert.equal(merge.corpo.merge_method, 'squash');
    assert.equal(merge.corpo.sha, SHA);
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    const salvo = gh.dados.estados[299];
    assert.equal(salvo.estado, 'disparada');
    assert.equal(salvo.etapa, 3);
    assert.equal(salvo.pr, null);
    assert.deepEqual(salvo.historico.map((h) => `${h.de}→${h.para} (${h.evento})`), ['em_revisao→em_revisao (aprovado)', 'em_revisao→disparada (mergeada)']);
    assert.deepEqual(gravacoes(gh).map((g) => g.corpo.message), [
      'piloto: #299 em_revisao → em_revisao (aprovado)', 'piloto: #299 em_revisao → disparada (mergeada)', 'piloto: #299 sessão da etapa 3',
    ]);
    assert.deepEqual(disparos(gh).map((d) => d.corpo), [{ text: 'Issue #299' }]);
    assert.ok(gh.escritas.some((e) => e.metodo === 'PATCH' && e.caminho === '/issues/comments/77'), 'o painel é editado no lugar');
  });

  test('depois do squash apaga a branch da etapa', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() } });
    await rodar(gh, 'workflow_run', eventoCi);
    const apagou = gh.escritas.filter((e) => e.metodo === 'DELETE');
    assert.deepEqual(apagou.map((e) => e.caminho), ['/git/refs/heads/chore/299-x']);
    assert.ok(gh.escritas.findIndex((e) => e.metodo === 'DELETE') > gh.escritas.findIndex((e) => e.caminho === '/pulls/7/merge'));
  });

  test('branch de fork não é apagada', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, pr: pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->', head: { sha: SHA, ref: 'chore/299-x', repo: { full_name: 'fulano/r' } } }) });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.ok(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'));
    assert.equal(gh.escritas.some((e) => e.metodo === 'DELETE'), false);
  });

  test('a entrega/* nunca é apagada', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, pr: pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->', head: { sha: SHA, ref: 'entrega/299-fluxo', repo: { full_name: 'o/r' } } }) });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.equal(gh.escritas.some((e) => e.metodo === 'DELETE'), false);
  });

  test('falha ao apagar a branch não derruba o job: o [x] e o disparo seguem', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, falharDelete: true });
    const logs = [];
    await rodar(gh, 'workflow_run', eventoCi, AMBIENTE, (m) => logs.push(m));
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.equal(disparos(gh).length, 1);
    assert.ok(logs.some((m) => m.startsWith('::warning::') && m.includes('chore/299-x')));
  });

  test('portão fechado: não faz merge, nem marca, nem grava', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, comentarios: [] });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.deepEqual(gh.escritas, []);
  });

  test('Revisar: sim: espera o merge do usuário e avisa o dono uma vez por PR, com a menção e o link (#654)', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, plano: PLANO, comentariosDaIssue: [] });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.equal(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'), false);
    assert.equal(gravacoes(gh).length, 0);
    const [aviso, ...outros] = gh.escritas;
    assert.deepEqual(outros, []);
    assert.equal(aviso.caminho, '/issues/299/comments');
    assert.equal(aviso.token, 'Bearer p');
    assert.equal(aviso.corpo.body, [
      '<!-- piloto:revisar etapa=2 pr=7 -->',
      '@o, o PR #7 da etapa 2 passou nos portões e espera a sua revisão: com `Revisar: sim`, o merge na entrega é seu.',
    ].join('\n'));
    // A segunda avaliação do mesmo PR: o parecer de outro push, o vigia de hora em hora e o CI de novo.
    await rodar(gh, 'issue_comment', { issue: { number: 7, pull_request: {} }, comment: { body: aprovado().body } });
    await rodar(gh, 'schedule', {});
    await rodar(gh, 'workflow_run', eventoCi);
    assert.equal(gh.escritas.filter((e) => e.caminho === '/issues/299/comments').length, 1);
  });

  test('Revisar: sim: o vigia também avisa, e o PR de outro número ganha o seu aviso', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, plano: PLANO, comentariosDaIssue: [{ body: '<!-- piloto:revisar etapa=2 pr=6 -->\n@o, …', author_association: 'NONE' }] });
    await rodar(gh, 'schedule', {});
    assert.deepEqual(gh.escritas.filter((e) => e.caminho === '/issues/299/comments').map((e) => e.corpo.body.split('\n')[0]), ['<!-- piloto:revisar etapa=2 pr=7 -->']);
    await rodar(gh, 'schedule', {});
    assert.equal(gh.escritas.filter((e) => e.caminho === '/issues/299/comments').length, 1);
  });

  test('o aviso de revisão que falha não segura o vigia: a issue fechada vai para concluida, e fica o aviso no log', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, plano: PLANO, comentariosDaIssue: [], falharComentario: true });
    gh.dados.issue.state = 'closed';
    const logs = [];
    await rodar(gh, 'schedule', {}, AMBIENTE, (m) => logs.push(m));
    assert.ok(logs.some((m) => m.startsWith('::warning::#299: não avisei a revisão do PR #7')));
    assert.equal(gh.dados.estados[299].estado, 'concluida');
  });

  test('Revisar: sim sem a issue em revisão desse PR não avisa (o pr da sessão ainda não chegou)', async () => {
    for (const estados of [{}, { 299: emRevisao({ estado: 'executando', pr: null }) }]) {
      const gh = githubDeMentira({ estados, plano: PLANO, comentariosDaIssue: [] });
      await rodar(gh, 'workflow_run', eventoCi);
      assert.deepEqual(gh.escritas, []);
    }
  });

  test('o portão que falha por outro motivo não avisa o dono', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, plano: PLANO, comentarios: [], comentariosDaIssue: [] });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.deepEqual(gh.escritas, []);
  });

  test('parecer de quem não tem acesso ao repositório não libera o merge', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, comentarios: [{ ...aprovado(), author_association: 'NONE' }] });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.deepEqual(gh.escritas, []);
  });

  test('o portão aprovado numa issue fora do Piloto não faz nada', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'workflow_run', eventoCi);
    assert.deepEqual(gh.escritas, []);
  });

  test('o comentário de parecer num PR também passa pelo portão', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() } });
    await rodar(gh, 'issue_comment', { issue: { number: 7, pull_request: {} }, comment: { body: aprovado().body } });
    assert.ok(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'));
  });

  test('sem PR para o SHA não faz nada', async () => {
    const gh = githubDeMentira();
    const fetch = async (url, init) => (/\/commits\/.+\/pulls/.test(url) ? { ok: true, status: 200, json: async () => [], text: async () => '[]' } : gh.fetch(url, init));
    await executar({ nome: 'workflow_run', evento: { workflow_run: { head_sha: SHA, pull_requests: [] } }, ambiente: AMBIENTE, fetch, agora: new Date(), log: () => {} });
    assert.deepEqual(gh.escritas, []);
  });

  test('o merge do usuário numa etapa Revisar: sim marca o [x] e dispara a próxima', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() } });
    await rodar(gh, 'pull_request', { action: 'closed', pull_request: { ...gh.dados.pr, merged: true, state: 'closed' } });
    assert.equal(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'), false);
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(disparos(gh).length, 1);
  });

  test('PR fechado sem merge não marca nada', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() } });
    await rodar(gh, 'pull_request', { action: 'closed', pull_request: { ...gh.dados.pr, merged: false } });
    assert.deepEqual(gh.escritas, []);
  });

  test('o mergeada refeito depois de o [x] já ter sido escrito não pula a etapa seguinte', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() } });
    gh.dados.issue.body = gh.dados.issue.body.replace('- [ ] b', '- [x] b');
    await rodar(gh, 'pull_request', { action: 'closed', pull_request: { ...gh.dados.pr, merged: true } });
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(gh.dados.estados[299].etapa, 3);
    assert.match(gh.dados.issue.body, /- \[ \] c/);
  });

  test('o evento de merge repetido não marca a etapa seguinte', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'disparada', etapa: 3, pr: null }) } });
    await rodar(gh, 'pull_request', { action: 'closed', pull_request: { ...gh.dados.pr, merged: true } });
    assert.deepEqual(gh.escritas, []);
  });

  test('a última etapa marca o [x], grava debrief e pede a sessão do debrief, sem o PR final', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, issue: { number: 299, title: 'Trabalho grande', state: 'open', body: '## Etapas\n\n- [x] a\n- [ ] b\n' } });
    await rodar(gh, 'workflow_run', eventoCi);
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.equal(gh.dados.estados[299].estado, 'debrief');
    assert.equal(gh.dados.estados[299].pr, null);
    assert.equal(gh.escritas.some((e) => e.metodo === 'POST' && e.caminho === '/pulls'), false);
    assert.equal(gh.escritas.some((e) => e.caminho === '/issues/299/comments'), false, 'só o painel, editado');
    assert.equal(disparos(gh).length, 1);
    assert.deepEqual(JSON.parse(disparos(gh)[0].corpo ? JSON.stringify(disparos(gh)[0].corpo) : '{}'), { text: 'Issue #299' });
  });

  test('o artefato do debrief abre o PR final com o token do App e o link, e grava entrega_aberta com ele', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'debrief', pr: null }) }, issue: { number: 299, title: 'Trabalho grande', state: 'open', body: '## Etapas\n\n- [x] a\n- [x] b\n' } });
    await rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, evento: 'artefato', dados: { tipo: 'debrief', url: URL_DEBRIEF } } });
    const final = gh.escritas.find((e) => e.caminho === '/pulls');
    assert.equal(final.token, 'Bearer p');
    assert.equal(final.corpo.base, 'main');
    assert.equal(final.corpo.head, 'entrega/299-fluxo');
    assert.match(final.corpo.body, new RegExp(`^Closes #299\n\n## Debrief\n\n${URL_DEBRIEF}\n\n## Etapas\n`));
    assert.match(final.corpo.title, /^\w+: Trabalho grande \(#299\)$/);
    const salvo = gh.dados.estados[299];
    assert.equal(salvo.estado, 'entrega_aberta');
    assert.equal(salvo.pr, 50);
    assert.equal(salvo.provaDoDebrief, 'pendente');
    const aviso = gh.escritas.find((e) => e.caminho === '/issues/299/comments');
    assert.equal(aviso.corpo.body, `@o, a entrega está pronta para a sua revisão: PR #50.\n\nDebrief: ${URL_DEBRIEF}`);
    const revisao = gh.escritas.find((e) => e.caminho === '/pulls/50/requested_reviewers');
    assert.deepEqual(revisao.corpo, { reviewers: ['o'] });
    assert.equal(revisao.token, 'Bearer p');
    assert.equal(disparos(gh).length, 0);
  });

  test('a revisão do dono que falha só avisa no log: o PR final, a entrega e o comentário seguem (#654)', async () => {
    const gh = githubDeMentira({ falharRevisor: true, estados: { 299: emRevisao({ estado: 'debrief', pr: null }) }, issue: { number: 299, title: 'Trabalho grande', state: 'open', body: '## Etapas\n\n- [x] a\n- [x] b\n' } });
    const logs = [];
    await rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, evento: 'artefato', dados: { tipo: 'debrief', url: URL_DEBRIEF } } }, AMBIENTE, (m) => logs.push(m));
    assert.ok(logs.some((m) => m.startsWith('::warning::PR final #50: não pedi a revisão de o')));
    assert.equal(gh.dados.estados[299].estado, 'entrega_aberta');
    assert.equal(gh.dados.estados[299].pr, 50);
    assert.match(gh.escritas.find((e) => e.caminho === '/issues/299/comments').corpo.body, /^@o, a entrega está pronta/);
  });

  test('o PR final que já existe não pede a revisão de novo', async () => {
    const gh = githubDeMentira({ finalAberto: true, estados: { 299: emRevisao({ estado: 'debrief', pr: null }) }, issue: { number: 299, title: 'Trabalho grande', state: 'open', body: '## Etapas\n\n- [x] a\n- [x] b\n' } });
    await rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, evento: 'artefato', dados: { tipo: 'debrief', url: URL_DEBRIEF } } });
    assert.equal(gh.escritas.some((e) => e.caminho.endsWith('/requested_reviewers')), false);
    assert.equal(gh.dados.estados[299].pr, 50);
  });

  test('o prazo do debrief vencido abre o PR final sem o link, com o aviso, e não pede outra sessão', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'debrief', pr: null, desde: '2026-10-27T05:00:00Z' }) }, issue: { number: 299, title: 'Trabalho grande', state: 'open', body: '## Etapas\n\n- [x] a\n- [x] b\n' } });
    await rodar(gh, 'schedule', {});
    const final = gh.escritas.find((e) => e.caminho === '/pulls');
    assert.doesNotMatch(final.corpo.body, /## Debrief/);
    assert.equal(gh.dados.estados[299].estado, 'entrega_aberta');
    assert.equal(gh.dados.estados[299].pr, 50);
    assert.equal(gh.escritas.find((e) => e.caminho === '/issues/299/comments').corpo.body,
      '@o, a entrega está pronta para a sua revisão: PR #50.\n\nO debrief não chegou no prazo: o PR final abriu sem ele.');
    assert.equal(disparos(gh).length, 0);
  });

  test('o vigia não mexe no debrief dentro do prazo', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'debrief', pr: null, desde: '2026-10-27T07:00:00Z' }) } });
    await rodar(gh, 'schedule', {});
    assert.equal(gravacoes(gh).length, 0);
    assert.equal(gh.escritas.some((e) => e.caminho === '/pulls'), false);
  });

  test('o debrief que chega depois do prazo entra no corpo do PR final aberto, uma vez só, e no painel', async () => {
    const gh = githubDeMentira({ finalAberto: true, estados: { 299: emRevisao({ estado: 'entrega_aberta', pr: 50 }) } });
    const artefato = { action: 'piloto', client_payload: { issue: 299, evento: 'artefato', dados: { tipo: 'debrief', url: URL_DEBRIEF } } };
    await rodar(gh, 'repository_dispatch', artefato);
    const edicao = gh.escritas.find((e) => e.metodo === 'PATCH' && e.caminho === '/pulls/50');
    assert.equal(edicao.token, 'Bearer p');
    assert.equal(edicao.corpo.body, `Closes #299\n\n## Debrief\n\n${URL_DEBRIEF}\n\n## Etapas\n`);
    assert.equal(gh.dados.estados[299].estado, 'entrega_aberta');
    assert.equal(gh.dados.estados[299].provaDoDebrief, 'pendente');
    assert.match(gh.escritas.find((e) => e.metodo === 'PATCH' && e.caminho === '/issues/comments/77').corpo.body, /- Debrief: https:\/\/claude\.ai\/code\/artifact\/0b5e-debrief/);
    await rodar(gh, 'repository_dispatch', artefato);
    assert.equal(gh.escritas.filter((e) => e.metodo === 'PATCH' && e.caminho === '/pulls/50').length, 1);
  });

  test('o PR final que falha não grava entrega_aberta: o debrief repetido (ou o vigia) refaz', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'debrief', pr: null }) }, falharPrFinal: true, issue: { number: 299, title: 't', state: 'open', body: '## Etapas\n\n- [x] a\n- [x] b\n' } });
    await assert.rejects(rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, evento: 'artefato', dados: { tipo: 'debrief', url: URL_DEBRIEF } } }), /POST \/pulls: 500/);
    assert.equal(gh.dados.estados[299].estado, 'debrief');
  });
});

describe('executar: os eventos da sessão', () => {
  const despacho = (client_payload, action = 'piloto') => ({ action, client_payload });
  const disparada = (extra = {}) => emRevisao({ estado: 'disparada', pr: null, ...extra });

  test('comecei leva disparada a executando, sem comentar na issue', async () => {
    const gh = githubDeMentira({ estados: { 299: disparada() } });
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, etapa: 2, evento: 'comecei' }));
    assert.equal(gh.dados.estados[299].estado, 'executando');
    assert.equal(gravacoes(gh)[0].corpo.message, 'piloto: #299 disparada → executando (comecei)');
    assert.equal(gh.escritas.filter((e) => e.metodo === 'POST' && /\/issues\/\d+\/comments$/.test(e.caminho)).length, 0);
    assert.deepEqual(disparos(gh), []);
  });

  test('parei grava parada com a pergunta do payload', async () => {
    const gh = githubDeMentira({ estados: { 299: disparada({ estado: 'executando' }) } });
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, etapa: 2, evento: 'parei', dados: { pergunta: PERGUNTA } }));
    assert.equal(gh.dados.estados[299].estado, 'parada');
    assert.deepEqual(gh.dados.estados[299].pergunta, PERGUNTA);
  });

  test('pr leva a em_revisao com o número', async () => {
    const gh = githubDeMentira({ estados: { 299: disparada({ estado: 'executando', tentativas: 2 }) } });
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, etapa: 2, evento: 'pr', dados: { numero: 7 } }));
    assert.equal(gh.dados.estados[299].estado, 'em_revisao');
    assert.equal(gh.dados.estados[299].pr, 7);
    assert.equal(gh.dados.estados[299].tentativas, 0);
  });

  test('payload sem issue, com evento desconhecido ou de outra etapa: aviso no log, estado intacto', async () => {
    for (const payload of [{ etapa: 2, evento: 'comecei' }, { issue: 299, etapa: 2, evento: 'acabei' }, { issue: 299, etapa: 3, evento: 'comecei' }, { issue: 299, etapa: 2, evento: 'pr', dados: {} }]) {
      const gh = githubDeMentira({ estados: { 299: disparada() } });
      const linhas = [];
      await rodar(gh, 'repository_dispatch', despacho(payload), AMBIENTE, (l) => linhas.push(l));
      assert.deepEqual(gh.escritas, [], JSON.stringify(payload));
      assert.equal(gh.dados.estados[299].estado, 'disparada');
      assert.ok(linhas.some((l) => l.startsWith('::warning::')), JSON.stringify(payload));
    }
  });

  test('o evento válido no payload mas fora da tabela (comecei em parada) só avisa', async () => {
    const gh = githubDeMentira({ estados: { 299: disparada({ estado: 'parada', pergunta: PERGUNTA }) } });
    const linhas = [];
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, etapa: 2, evento: 'comecei' }), AMBIENTE, (l) => linhas.push(l));
    assert.deepEqual(gh.escritas, []);
    assert.ok(linhas.some((l) => /::warning::#299: o evento comecei não vale no estado parada/.test(l)));
  });

  test('repository_dispatch de outro event_type é ignorado', async () => {
    const gh = githubDeMentira({ estados: { 299: disparada() } });
    const linhas = [];
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, etapa: 2, evento: 'comecei' }, 'outro'), AMBIENTE, (l) => linhas.push(l));
    assert.deepEqual(gh.escritas, []);
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.ok(linhas.some((l) => /ignorado/.test(l)));
  });
});

describe('executar: o vigia e os outros eventos', () => {
  test('push na main com o plano leva aguardando_plano a disparada', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'aguardando_plano', entrega: null, pr: null }) } });
    await rodar(gh, 'push', {});
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(gh.dados.estados[299].entrega, 'entrega/299-fluxo');
    assert.equal(disparos(gh).length, 1);
  });

  test('aguardando_plano sem o plano na main continua esperando', async () => {
    const gh = githubDeMentira({ semPlano: true, estados: { 299: emRevisao({ estado: 'aguardando_plano', entrega: null, pr: null }) } });
    await rodar(gh, 'push', {});
    assert.deepEqual(gh.escritas, []);
  });

  test('issues: closed grava concluida', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'executando', pr: null }) } });
    await rodar(gh, 'issues', { action: 'closed', issue: { number: 299 } });
    assert.equal(gh.dados.estados[299].estado, 'concluida');
    assert.equal(gravacoes(gh)[0].corpo.message, 'piloto: #299 executando → concluida (fechada)');
  });

  test('issues: closed numa issue fora do Piloto não grava nada', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'issues', { action: 'closed', issue: { number: 299 } });
    assert.deepEqual(gh.escritas, []);
  });

  test('o vigia sem a branch piloto não faz nada', async () => {
    const gh = githubDeMentira({ branchDoEstado: false });
    await rodar(gh, 'schedule', {});
    assert.deepEqual(gh.escritas, []);
  });

  test('o vigia redispara a sessão que não disse comecei em 1 hora', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'disparada', pr: null, desde: '2026-10-27T10:00:00Z' }) } });
    await rodar(gh, 'schedule', {});
    assert.equal(gh.dados.estados[299].tentativas, 1);
    assert.equal(disparos(gh).length, 1);
  });

  test('o vigia não mexe na sessão dentro do prazo, nem nas paradas', async () => {
    const gh = githubDeMentira({ estados: {
      299: emRevisao({ estado: 'executando', pr: null, desde: '2026-10-27T10:00:00Z' }),
      300: emRevisao({ issue: 300, estado: 'parada', desde: '2026-10-20T10:00:00Z' }),
    } });
    gh.dados.issues = [gh.dados.issue, { number: 300, title: 'x', state: 'open', body: VALIDO, labels: [{ name: 'bug' }] }];
    await rodar(gh, 'schedule', {});
    assert.deepEqual(gh.escritas, []);
  });

  test('o vigia cobre o merge perdido na fila: marca o [x] e dispara uma vez só', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, pr: pr({ state: 'closed', merged_at: '2026-10-27T11:00:00Z', body: 'Refs #299\n<!-- piloto:etapa 2 -->' }) });
    await rodar(gh, 'schedule', {});
    assert.match(gh.dados.issue.body, /- \[x\] b/);
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(disparos(gh).length, 1);
  });

  test('o vigia faz o merge do PR em revisão que passa no portão', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() } });
    await rodar(gh, 'schedule', {});
    assert.ok(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'));
    assert.equal(gh.dados.estados[299].etapa, 3);
  });

  test('o vigia retoma o PR parado há mais de 2 horas por motivo da sessão', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao() }, ci: { run: { status: 'completed', conclusion: 'failure' }, checks: [] }, comentarios: [], pr: pr({ body: 'Refs #299\n\n<!-- piloto:etapa 2 -->', updated_at: '2026-10-27T09:00:00Z' }) });
    await rodar(gh, 'schedule', {});
    assert.equal(gh.escritas.some((e) => e.caminho === '/pulls/7/merge'), false);
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(gh.dados.estados[299].tentativas, 1);
    assert.equal(disparos(gh).length, 1);
  });

  test('o vigia leva a issue fechada a concluida', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'executando', pr: null }) } });
    gh.dados.issue.state = 'closed';
    await rodar(gh, 'schedule', {});
    assert.equal(gh.dados.estados[299].estado, 'concluida');
  });

  test('um item que falha no vigia não impede os outros nem esconde o erro', async () => {
    const outra = { number: 12, title: 'pequena', state: 'open', body: VALIDO, labels: [{ name: 'bug' }] };
    const gh = githubDeMentira({ falharMerge: true, estados: {
      299: emRevisao(),
      12: emRevisao({ issue: 12, estado: 'disparada', etapa: 1, entrega: null, pr: null, desde: '2026-10-27T09:00:00Z' }),
    } });
    gh.dados.issues = [gh.dados.issue, outra];
    await assert.rejects(rodar(gh, 'schedule', {}), /#299/);
    assert.deepEqual(disparos(gh).map((d) => d.corpo.text), ['Issue #12']);
  });
});

// Os instantâneos do Markdown: o texto é a interface com o usuário, e mudar o formato tem de aparecer neste diff.
describe('os textos do App na issue', () => {
  const AGORA_TEXTO = new Date('2026-11-11T18:00:00Z');
  const ISSUE = { body: '## Etapas\n\n- [x] Máquina de estados\n- [x] Sinais da sessão\n- [ ] O App na issue\n- [ ] Comandos | milestone\n\n## Pronto quando\n\nx\n' };
  const NO_PAINEL = { versao: 1, issue: 514, estado: 'em_revisao', etapa: 3, desde: '2026-11-11T17:35:00Z', entrega: 'entrega/514-piloto-legivel', pr: 521, sessao: 'https://claude.ai/code/s1' };
  const MERGEADOS = [{ etapa: 1, numero: 518 }, { etapa: 2, numero: 519 }];

  test('painel: estado com emoji, etapa k de n, há quanto tempo, sessão, entrega, PR, a tabela, o marcador e os comandos', () => {
    assert.equal(textoDoPainel(NO_PAINEL, ISSUE, MERGEADOS, AGORA_TEXTO), [
      '**🔍 PR da etapa em revisão** · etapa 3 de 4 · há 25 min',
      '',
      '- Sessão: https://claude.ai/code/s1',
      '- Entrega: `entrega/514-piloto-legivel`',
      '- PR: #521',
      '',
      '| # | Etapa | | PR |',
      '|---|---|---|---|',
      '| 1 | Máquina de estados | ✅ | #518 |',
      '| 2 | Sinais da sessão | ✅ | #519 |',
      '| 3 | O App na issue | ▶️ | #521 |',
      '| 4 | Comandos \\| milestone | — | — |',
      '',
      '<!-- piloto:painel -->',
      'Comandos: `/piloto pausar` · `/piloto status`',
    ].join('\n'));
  });

  test('painel parado: ⏸️ na etapa da vez e o /seguir entre os comandos', () => {
    const texto = textoDoPainel({ ...NO_PAINEL, estado: 'parada', pr: null, sessao: null, desde: '2026-11-11T15:00:00Z' }, ISSUE, MERGEADOS, AGORA_TEXTO);
    assert.equal(texto, [
      '**⏸️ Parada: espera a sua decisão** · etapa 3 de 4 · há 3 h',
      '',
      '- Entrega: `entrega/514-piloto-legivel`',
      '',
      '| # | Etapa | | PR |',
      '|---|---|---|---|',
      '| 1 | Máquina de estados | ✅ | #518 |',
      '| 2 | Sinais da sessão | ✅ | #519 |',
      '| 3 | O App na issue | ⏸️ | — |',
      '| 4 | Comandos \\| milestone | — | — |',
      '',
      '<!-- piloto:painel -->',
      'Comandos: `/seguir <letra>` · `/piloto pausar` · `/piloto status`',
    ].join('\n'));
  });

  test('painel em cada estado: o nome, e os comandos que a tabela aceita nele', () => {
    const primeira = (estado) => textoDoPainel({ ...NO_PAINEL, estado }, ISSUE, MERGEADOS, AGORA_TEXTO).split('\n')[0];
    const comandos = (estado) => textoDoPainel({ ...NO_PAINEL, estado }, ISSUE, MERGEADOS, AGORA_TEXTO).split('\n').at(-1);
    assert.equal(primeira('aguardando_plano'), '**⏳ Esperando o merge do plano na `main`** · etapa 3 de 4 · há 25 min');
    assert.equal(primeira('disparada'), '**🚀 Sessão pedida** · etapa 3 de 4 · há 25 min');
    assert.equal(primeira('executando'), '**🛠️ Sessão em andamento** · etapa 3 de 4 · há 25 min');
    assert.equal(primeira('debrief'), '**📝 Debrief da entrega: a sessão compara a entrega com a `main`** · há 25 min');
    assert.equal(comandos('debrief'), 'Comandos: `/piloto status`');
    assert.equal(primeira('entrega_aberta'), '**📦 Entrega pronta para a sua revisão** · há 25 min');
    assert.equal(primeira('pausada'), '**💤 Pausada** · etapa 3 de 4 · há 25 min');
    assert.equal(primeira('concluida'), '**✅ Concluída** · há 25 min');
    assert.equal(comandos('pausada'), 'Comandos: `/piloto iniciar` · `/piloto status`');
    assert.equal(comandos('concluida'), '<!-- piloto:painel -->');
  });

  test('painel da issue de uma etapa: sem entrega, o PR do estado na única linha', () => {
    const texto = textoDoPainel({ ...NO_PAINEL, entrega: null, etapa: 1, pr: 30 }, { body: '## Etapas\n\n- [ ] corrigir\n' }, [], AGORA_TEXTO);
    assert.match(texto, /^\*\*🔍 PR da etapa em revisão\*\* · etapa 1 de 1/);
    assert.ok(!texto.includes('Entrega:'));
    assert.match(texto, /\| 1 \| corrigir \| ▶️ \| #30 \|/);
  });

  test('painel sem checklist nem data: sem o "de n" e sem o "há"', () => {
    assert.equal(textoDoPainel({ ...NO_PAINEL, desde: null }, { body: '' }, [], AGORA_TEXTO).split('\n')[0], '**🔍 PR da etapa em revisão** · etapa 3');
  });

  test('haQuanto arredonda para baixo, em min, h e dias', () => {
    const desde = '2026-11-11T12:00:00Z';
    const em = (iso) => haQuanto(desde, new Date(iso));
    assert.equal(em('2026-11-11T12:00:30Z'), 'agora há pouco');
    assert.equal(em('2026-11-11T12:59:59Z'), 'há 59 min');
    assert.equal(em('2026-11-11T13:00:00Z'), 'há 1 h');
    assert.equal(em('2026-11-12T11:59:00Z'), 'há 23 h');
    assert.equal(em('2026-11-12T12:00:00Z'), 'há 1 dia');
    assert.equal(em('2026-11-14T12:00:00Z'), 'há 3 dias');
    assert.equal(haQuanto(undefined, AGORA_TEXTO), null);
  });

  test('parada: título, pergunta e porquê, a tabela com a recomendada, a resposta pronta e o feito num <details>', () => {
    const pergunta = {
      texto: 'Desfazer apaga o favorecido?', porque: 'Ele nasce fora da alteração.',
      opcoes: [{ letra: 'A', texto: 'O favorecido fica', recomendada: true }, { letra: 'B', texto: 'Só nasce na alteração', recomendada: false }],
      feito: 'Tudo o mais da etapa.', branch: 'feat/483-x',
    };
    assert.equal(textoDaParada({ etapa: 2, pergunta }), [
      '<!-- piloto:parada etapa=2 -->',
      '## ⏸️ Etapa 2 parada: preciso de uma decisão',
      '',
      '**Desfazer apaga o favorecido?**',
      '',
      'Ele nasce fora da alteração.',
      '',
      '| | Opção |',
      '|---|---|',
      '| **A** | **O favorecido fica** (recomendada) |',
      '| B | Só nasce na alteração |',
      '',
      'Responda `/seguir A` (ou `/seguir` e o que quiser dizer).',
      '',
      '<details><summary>O que já foi feito</summary>',
      '',
      'Tudo o mais da etapa.',
      '',
      'Branch: `feat/483-x`',
      '',
      '</details>',
    ].join('\n'));
  });

  test('parada com o dono: a menção antes do título, depois do marcador (#654)', () => {
    const texto = textoDaParada({ etapa: 2, pergunta: perguntaDoPiloto(2) }, 'dono');
    assert.match(texto, /^<!-- piloto:parada etapa=2 -->\n@dono, a etapa 2 parou e espera a sua decisão\.\n\n## ⏸️ Etapa 2 parada: preciso de uma decisão\n/);
    assert.equal(texto.replace('@dono, a etapa 2 parou e espera a sua decisão.\n\n', ''), textoDaParada({ etapa: 2, pergunta: perguntaDoPiloto(2) }));
  });

  test('parada do próprio Piloto: sem feito nem branch, sem o <details>', () => {
    const texto = textoDaParada({ etapa: 2, pergunta: perguntaDoPiloto(2) });
    assert.match(texto, /^<!-- piloto:parada etapa=2 -->\n## ⏸️ Etapa 2 parada: preciso de uma decisão\n\n\*\*A sessão da etapa 2 caiu/);
    assert.match(texto, /\| \*\*A\*\* \| \*\*tentar de novo \(`\/seguir A`\)\*\* \(recomendada\) \|/);
    assert.ok(texto.endsWith('Responda `/seguir A` (ou `/seguir` e o que quiser dizer).'));
  });

  test('parada com quebra de linha no texto vindo da sessão: a pergunta e as opções ficam numa linha', () => {
    const texto = textoDaParada({ etapa: 1, pergunta: { texto: 'A\nou B?', opcoes: [{ letra: 'A', texto: 'manter\n porque x | y', recomendada: true }] } });
    assert.ok(texto.includes('**A ou B?**'));
    assert.ok(texto.includes('| **A** | **manter porque x \\| y** (recomendada) |'));
  });

  test('parada com menção e comentário HTML vindos da sessão: a menção entre crases, o comentário some (#661)', () => {
    const pergunta = {
      texto: 'Falo com @fulano? <!-- piloto:painel -->',
      porque: 'O @org/time decide <!-- solto',
      opcoes: [{ letra: 'A', texto: 'pedir a @fulano --> já', recomendada: true }, { letra: 'B', texto: 'não', recomendada: false }],
      feito: 'Linha 1 com @fulano\nLinha 2 com `código @dentro` e ` solta <!-- x -->\nfim',
      branch: 'feat/661-`x`',
    };
    const texto = textoDaParada({ etapa: 1, pergunta }, 'dono');
    assert.ok(texto.includes('**Falo com `@fulano`?**'));
    assert.ok(texto.includes('\nO `@org/time` decide solto\n'));
    assert.ok(texto.includes('| **A** | **pedir a `@fulano` já** (recomendada) |'));
    assert.ok(texto.includes("Linha 1 com `@fulano`\nLinha 2 com `código @dentro` e ' solta\nfim"));
    assert.ok(texto.includes("Branch: `feat/661-'x'`"));
    assert.equal(texto.match(/<!--/g).length, 1, 'só o marcador do Piloto');
    assert.ok(!texto.includes('-->', texto.indexOf('\n')));
    const foraDeCodigo = texto.replace(/(`+)[\s\S]*?\1/g, '');
    assert.deepEqual(foraDeCodigo.match(/@[\w/-]+/g), ['@dono'], 'nenhuma menção fora de código além do dono');
  });

  test('parada do próprio Piloto e menção ao dono saem como antes (#661)', () => {
    const texto = textoDaParada({ etapa: 2, pergunta: perguntaDoPiloto(2) }, 'dono');
    const p = perguntaDoPiloto(2);
    assert.ok(texto.startsWith('<!-- piloto:parada etapa=2 -->\n@dono, a etapa 2 parou e espera a sua decisão.\n\n'));
    assert.ok(texto.includes(`**${p.texto}**`));
    assert.ok(texto.includes(`\n${p.porque}\n`));
    assert.ok(texto.includes('| **A** | **tentar de novo (`/seguir A`)** (recomendada) |'));
    assert.ok(texto.includes('| B | pausar e olhar à mão (`/piloto pausar`) |'));
  });

  test('parada sem recomendada pede a letra', () => {
    const texto = textoDaParada({ etapa: 1, pergunta: { texto: 'A ou B?', opcoes: [{ letra: 'A', texto: 'a' }, { letra: 'B', texto: 'b' }] } });
    assert.ok(texto.includes('Responda `/seguir` e a letra da opção (ou o que quiser dizer).'));
    assert.ok(!texto.includes('recomendada'));
  });

  test('recusa: o que falta e como recomeçar', () => {
    assert.equal(textoDaRecusa(['`## Pronto quando` com o critério verificável', 'exatamente um rótulo de tipo']), [
      'O contrato desta issue não está completo, e o Piloto não a iniciou. Falta:',
      '',
      '- `## Pronto quando` com o critério verificável',
      '- exatamente um rótulo de tipo',
      '',
      'Corrija o corpo e comente `/piloto iniciar` de novo.',
    ].join('\n'));
  });

  test('entrega com o dono: a menção abre o aviso, com o PR final ou sem ele (#654)', () => {
    assert.equal(textoDaEntrega({ pr: 530, entrega: 'entrega/514-x' }, 'dono'), '@dono, a entrega está pronta para a sua revisão: PR #530.');
    assert.equal(textoDaEntrega({ pr: null, entrega: 'entrega/514-x' }, 'dono'),
      '@dono, a entrega está pronta para a sua revisão, mas o PR final não foi aberto (falta o token do App): abra `entrega/514-x` → `main` à mão.');
  });

  test('revisão: o marcador por PR, a menção e o link do PR da etapa (#654)', () => {
    assert.equal(marcadorDaRevisao(3, 521), '<!-- piloto:revisar etapa=3 pr=521 -->');
    assert.equal(textoDaRevisao({ etapa: 3, pr: 521, dono: 'dono' }), [
      '<!-- piloto:revisar etapa=3 pr=521 -->',
      '@dono, o PR #521 da etapa 3 passou nos portões e espera a sua revisão: com `Revisar: sim`, o merge na entrega é seu.',
    ].join('\n'));
    assert.equal(donoDoRepositorio('Arthur-Luciani/financas'), 'Arthur-Luciani');
    assert.equal(donoDoRepositorio(undefined), null);
  });

  test('o painel nunca leva a menção: ele é editado no lugar, e menção editada não notifica (#654)', () => {
    for (const estado of ['parada', 'em_revisao', 'entrega_aberta']) {
      assert.doesNotMatch(textoDoPainel({ ...NO_PAINEL, estado }, ISSUE, MERGEADOS, AGORA_TEXTO), /(^|[^\p{L}\p{N}`])@/u, estado);
    }
  });

  test('entrega: o PR final; sem ele, o que fazer à mão', () => {
    assert.equal(textoDaEntrega({ pr: 530, entrega: 'entrega/514-x' }), 'Entrega pronta para a sua revisão: PR #530.');
    assert.equal(textoDaEntrega({ pr: null, entrega: 'entrega/514-x' }),
      'Entrega pronta para a sua revisão, mas o PR final não foi aberto (falta o token do App): abra `entrega/514-x` → `main` à mão.');
    const debrief = [{ tipo: 'mapa', url: 'https://claude.ai/artifact/M' }, { tipo: 'debrief', url: 'https://claude.ai/artifact/D1' }];
    assert.equal(textoDaEntrega({ estado: 'entrega_aberta', pr: 530, artefatos: debrief }), 'Entrega pronta para a sua revisão: PR #530.\n\nDebrief: https://claude.ai/artifact/D1');
    assert.equal(textoDaEntrega({ estado: 'entrega_aberta', pr: 530, historico: [{ de: 'debrief', para: 'entrega_aberta', evento: 'relogio' }] }),
      'Entrega pronta para a sua revisão: PR #530.\n\nO debrief não chegou no prazo: o PR final abriu sem ele.');
  });
});

describe('executar: quem fala na issue', () => {
  const SEM_APP = { ...AMBIENTE, PILOTO_APP_TOKEN: undefined };
  const comentarios = (gh) => gh.escritas.filter((e) => /^\/issues\/(\d+\/comments|comments\/\d+)/.test(e.caminho));
  const ultimaEtapa = () => ({ estados: { 299: emRevisao() }, issue: { number: 299, title: 'Trabalho grande', state: 'open', body: '## Etapas\n\n- [x] a\n- [ ] b\n' } });
  /** O merge da última etapa e, depois, o debrief da sessão: a entrega pronta. */
  const ateAEntrega = async (gh, ambiente = AMBIENTE, log = () => {}) => {
    await rodar(gh, 'workflow_run', eventoCi, ambiente, log);
    await rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, evento: 'artefato', dados: { tipo: 'debrief', url: URL_DEBRIEF } } }, ambiente, log);
  };

  test('com o token do App, o painel, a parada e a entrega saem pelo App; o estado, o merge e o [x], pelo GITHUB_TOKEN', async () => {
    const gh = githubDeMentira(ultimaEtapa());
    await ateAEntrega(gh);
    assert.ok(comentarios(gh).length >= 2);
    assert.ok(comentarios(gh).every((e) => e.token === 'Bearer p'));
    assert.equal(gh.escritas.find((e) => e.caminho === '/pulls').token, 'Bearer p');
    for (const caminho of ['/pulls/7/merge', '/issues/299']) assert.equal(gh.escritas.find((e) => e.caminho === caminho).token, 'Bearer t', caminho);
    assert.ok(gravacoes(gh).every((g) => g.token === 'Bearer t'));
    assert.equal(gh.escritas.find((e) => e.caminho === '/issues/299/comments').corpo.body, `@o, a entrega está pronta para a sua revisão: PR #50.\n\nDebrief: ${URL_DEBRIEF}`);

    const parou = githubDeMentira({ estados: { 299: emRevisao({ estado: 'executando', pr: null }) } });
    await rodar(parou, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, etapa: 2, evento: 'parei', dados: { pergunta: PERGUNTA } } });
    const parada = parou.escritas.find((e) => e.caminho === '/issues/299/comments');
    assert.equal(parada.token, 'Bearer p');
    assert.match(parada.corpo.body, /^<!-- piloto:parada etapa=2 -->\n@o, a etapa 2 parou e espera a sua decisão\.\n\n## ⏸️ Etapa 2 parada/);
    assert.match(parada.corpo.body, /Branch: `feat\/514-x`/);
  });

  test('a parada do relógio na última tentativa também marca o dono, e o painel não (#654)', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'executando', pr: null, tentativas: MAX_TENTATIVAS - 1, desde: '2026-10-27T01:00:00Z' }) } });
    await rodar(gh, 'schedule', {});
    assert.equal(gh.dados.estados[299].estado, 'parada');
    const parada = gh.escritas.find((e) => e.metodo === 'POST' && e.caminho === '/issues/299/comments');
    assert.match(parada.corpo.body, /^<!-- piloto:parada etapa=2 -->\n@o, a etapa 2 parou e espera a sua decisão\.\n\n## ⏸️ Etapa 2 parada: preciso de uma decisão\n\n\*\*A sessão da etapa 2 caiu/);
    const painel = gh.escritas.find((e) => e.metodo === 'PATCH' && e.caminho === '/issues/comments/77');
    assert.doesNotMatch(painel.corpo.body, /@o\b/);
  });

  test('sem o token do App: fala com o GITHUB_TOKEN, avisa uma vez e não abre o PR final', async () => {
    const gh = githubDeMentira(ultimaEtapa());
    const linhas = [];
    await ateAEntrega(gh, SEM_APP, (l) => linhas.push(l));
    assert.ok(comentarios(gh).every((e) => e.token === 'Bearer t'));
    assert.equal(gh.escritas.some((e) => e.metodo === 'POST' && e.caminho === '/pulls'), false);
    assert.equal(linhas.filter((l) => l.startsWith('::warning::PILOTO_APP_TOKEN ausente: o Piloto fala')).length, 2, 'uma vez por execução');
    assert.ok(linhas.some((l) => l.startsWith('::warning::PILOTO_APP_TOKEN ausente: PR final')));
    assert.equal(gh.dados.estados[299].estado, 'entrega_aberta');
    assert.match(gh.escritas.find((e) => e.caminho === '/issues/299/comments').corpo.body, /não foi aberto \(falta o token do App\)/);
  });

  test('o painel nasce uma vez, guarda o id e depois é editado no lugar, com a tabela das etapas e os PRs mergeados', async () => {
    const gh = githubDeMentira({ fechados: [{ number: 6, merged_at: '2026-10-27T08:00:00Z', body: 'Refs #299\n\n<!-- piloto:etapa 1 -->' }] });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    const criado = gh.escritas.find((e) => e.metodo === 'POST' && e.caminho === '/issues/299/comments');
    assert.match(criado.corpo.body, /^\*\*🚀 Sessão pedida\*\* · etapa 2 de 3 · agora há pouco/);
    assert.match(criado.corpo.body, /\| 1 \| a \| ✅ \| #6 \|\n\| 2 \| b \| ▶️ \| — \|\n\| 3 \| c \| — \| — \|/);
    assert.equal(gh.dados.estados[299].painel, 1000);

    gh.escritas.length = 0;
    await rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, etapa: 2, evento: 'comecei' } });
    assert.deepEqual(comentarios(gh).map((e) => `${e.metodo} ${e.caminho}`), ['PATCH /issues/comments/1000']);
    assert.match(comentarios(gh)[0].corpo.body, /^\*\*🛠️ Sessão em andamento\*\*/);
    assert.match(comentarios(gh)[0].corpo.body, /- Sessão: https:\/\/claude\.ai\/code\/s/);
  });

  test('o painel de outro autor (403) ou apagado (404) dá lugar a um novo; outro erro derruba a transição', async () => {
    for (const status of [403, 404, 422]) {
      const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'disparada', pr: null }) }, falharPainel: status });
      await rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, etapa: 2, evento: 'comecei' } });
      assert.deepEqual(comentarios(gh).map((e) => `${e.metodo} ${e.caminho}`), ['PATCH /issues/comments/77', 'POST /issues/299/comments'], String(status));
      assert.equal(gh.dados.estados[299].painel, 1000);
      assert.equal(gh.dados.estados[299].estado, 'executando');
    }
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'disparada', pr: null }) }, falharPainel: 500 });
    await assert.rejects(rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, etapa: 2, evento: 'comecei' } }), /500/);
    assert.equal(gh.dados.estados[299].estado, 'disparada');
  });

  test('a recusa sai pelo App, com o que falta', async () => {
    const gh = githubDeMentira();
    Object.assign(gh.dados.issue, { body: '## Etapas\n\n- [ ] uma\n' });
    await rodar(gh, 'workflow_dispatch', { inputs: { issue: '299' } });
    const [recusa] = gh.escritas;
    assert.equal(recusa.token, 'Bearer p');
    assert.match(recusa.corpo.body, /Falta:\n\n- `## Pronto quando`/);
    assert.ok(recusa.corpo.body.endsWith('Corrija o corpo e comente `/piloto iniciar` de novo.'));
  });
});

// ---------- os comandos e o ensaio de mesa ----------

/** O evento `issue_comment` de um comentário na issue 299. */
const comando = (body, extra = {}) => ({ action: 'created', issue: { number: 299 }, comment: { id: 901, body, author_association: 'OWNER', user: { login: 'dono' } }, ...extra });
const reacoes = (gh) => gh.escritas.filter((e) => e.caminho.endsWith('/reactions')).map((e) => `${e.caminho.split('/')[3]}:${e.corpo.content}:${e.token}`);

describe('executar: os comandos na issue', () => {
  test('/piloto iniciar faz a issue entrar no Piloto e ganha 👀 pelo App', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'issue_comment', comando('/piloto iniciar'));
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(gh.dados.estados[299].historico[0].evento, 'iniciar');
    assert.deepEqual(reacoes(gh), ['901:eyes:Bearer p']);
    assert.equal(disparos(gh).length, 1);
  });

  test('/piloto pausar guarda o estado anterior; /piloto status só atualiza o painel', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'executando', pr: null }) } });
    await rodar(gh, 'issue_comment', comando('/piloto status'));
    assert.equal(gh.dados.estados[299].estado, 'executando');
    assert.ok(gh.escritas.some((e) => e.metodo === 'PATCH' && e.caminho === '/issues/comments/77'));
    await rodar(gh, 'issue_comment', comando('/piloto pausar'));
    assert.equal(gh.dados.estados[299].estado, 'pausada');
    assert.equal(gh.dados.estados[299].anterior, 'executando');
    assert.deepEqual(reacoes(gh), ['901:eyes:Bearer p', '901:eyes:Bearer p']);
    assert.equal(disparos(gh).length, 0);
  });

  test('/seguir destrava a parada com a decisão, e a sessão é pedida de novo', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'parada', pr: null, pergunta: PERGUNTA, tentativas: 2 }) } });
    await rodar(gh, 'issue_comment', comando('/seguir A\n\nsem o campo X'));
    const salvo = gh.dados.estados[299];
    assert.equal(salvo.estado, 'disparada');
    assert.equal(salvo.resposta, 'A\n\nsem o campo X');
    assert.deepEqual(salvo.pergunta, PERGUNTA);
    assert.equal(salvo.tentativas, 0);
    assert.equal(disparos(gh).length, 1);
  });

  test('o comando que a máquina recusa ganha 😕 e não grava nada', async () => {
    const casos = [
      ['/seguir A', { estados: { 299: emRevisao({ estado: 'executando', pr: null }) } }],
      ['/piloto iniciar', { estados: { 299: emRevisao({ estado: 'executando', pr: null }) } }],
      ['/piloto pausar', { estados: { 299: emRevisao({ estado: 'pausada', anterior: 'executando', pr: null }) } }],
      ['/piloto status', {}],
      ['/seguir A', {}],
    ];
    for (const [texto, dados] of casos) {
      const gh = githubDeMentira(dados);
      const linhas = [];
      await rodar(gh, 'issue_comment', comando(texto), AMBIENTE, (l) => linhas.push(l));
      assert.deepEqual(reacoes(gh), ['901:confused:Bearer p'], texto);
      assert.equal(gravacoes(gh).length, 0, texto);
      assert.equal(disparos(gh).length, 0, texto);
      assert.ok(linhas.some((l) => l.startsWith('::warning::')), texto);
    }
  });

  test('/piloto iniciar na issue reaberta em concluida: disparada, guardando o painel', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'concluida', pr: 30 }) } });
    await rodar(gh, 'issue_comment', comando('/piloto iniciar'));
    assert.deepEqual(reacoes(gh), ['901:eyes:Bearer p']);
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(gh.dados.estados[299].pr, null);
    assert.equal(gravacoes(gh)[0].corpo.message, 'piloto: #299 concluida → disparada (iniciar)');
    assert.equal(disparos(gh).length, 1);
  });

  test('/piloto iniciar numa issue fechada em concluida ganha 😕 e não grava', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'concluida', pr: 30 }) } });
    gh.dados.issue.state = 'closed';
    await rodar(gh, 'issue_comment', comando('/piloto iniciar'));
    assert.deepEqual(reacoes(gh), ['901:confused:Bearer p']);
    assert.equal(gravacoes(gh).length, 0);
    assert.equal(disparos(gh).length, 0);
  });

  test('/piloto iniciar numa issue fechada ganha 😕', async () => {
    const gh = githubDeMentira();
    gh.dados.issue.state = 'closed';
    await rodar(gh, 'issue_comment', comando('/piloto iniciar'));
    assert.deepEqual(reacoes(gh), ['901:confused:Bearer p']);
    assert.equal(gravacoes(gh).length, 0);
  });

  test('comentário que não é do dono, que é num PR ou que não é comando não faz nada', async () => {
    const eventos = [
      comando('/piloto iniciar', { comment: { id: 901, body: '/piloto iniciar', author_association: 'COLLABORATOR' } }),
      comando('/piloto iniciar', { comment: { id: 901, body: '/piloto iniciar', author_association: 'NONE' } }),
      comando('/piloto iniciar', { issue: { number: 299, pull_request: {} } }),
      comando('Vou comentar /piloto iniciar amanhã'),
      comando('/piloto qualquer'),
    ];
    for (const evento of eventos) {
      const gh = githubDeMentira();
      await rodar(gh, 'issue_comment', evento);
      assert.deepEqual(gh.escritas, [], JSON.stringify(evento.comment));
    }
  });
});

/**
 * O ensaio de mesa (Pronto quando da etapa 4 do plano piloto-legivel): o `executar`, com o GitHub e o gatilho de
 * mentira, leva a issue de `/piloto iniciar` até `concluida`, evento por evento, como o workflow os receberia.
 */
describe('ensaio de mesa: do /piloto iniciar até concluida', () => {
  const despacho = (etapa, evento, dados) => ({ action: 'piloto', client_payload: { issue: 299, etapa, evento, ...(dados ? { dados } : {}) } });
  const naIssue = (gh) => gh.escritas.filter((e) => /^\/issues\/(299|comments)\b/.test(e.caminho) && !e.caminho.endsWith('/reactions') && e.caminho !== '/issues/299');
  const caminhoDoHistorico = (gh) => gh.dados.estados[299].historico.map((h) => `${h.de ?? '∅'}→${h.para} (${h.evento})`);

  test('a issue pequena: uma etapa, PR para a main e o merge do usuário', async () => {
    const gh = githubDeMentira({ semPlano: true, issue: { number: 299, title: 'Coisa pequena', state: 'open', body: VALIDO, labels: [{ name: 'manutenção' }] } });
    await rodar(gh, 'issue_comment', comando('/piloto iniciar'));
    assert.equal(gh.dados.estados[299].entrega, null);
    await rodar(gh, 'repository_dispatch', despacho(1, 'comecei'));
    gh.dados.pr = pr({ base: { ref: 'main' }, body: 'Closes #299' });
    await rodar(gh, 'repository_dispatch', despacho(1, 'pr', { numero: 7 }));
    // O CI verde do PR para a main não faz merge: na main, o merge é do usuário.
    await rodar(gh, 'workflow_run', eventoCi);
    assert.equal(gh.escritas.filter((e) => e.caminho.endsWith('/merge')).length, 0);
    assert.equal(gh.dados.estados[299].estado, 'em_revisao');
    await rodar(gh, 'issues', { action: 'closed', issue: { number: 299 } });

    assert.deepEqual(caminhoDoHistorico(gh), [
      '∅→disparada (iniciar)', 'disparada→executando (comecei)', 'executando→em_revisao (pr)', 'em_revisao→concluida (fechada)',
    ]);
    // Na issue: só o painel, criado uma vez e editado depois, sempre pelo App.
    const escritas = naIssue(gh);
    assert.deepEqual(escritas.map((e) => `${e.metodo} ${e.caminho}`), [
      'POST /issues/299/comments', 'PATCH /issues/comments/1000', 'PATCH /issues/comments/1000', 'PATCH /issues/comments/1000',
    ]);
    assert.ok(escritas.every((e) => e.token === 'Bearer p' && e.corpo.body.includes('<!-- piloto:painel -->')));
    assert.deepEqual(reacoes(gh), ['901:eyes:Bearer p']);
    assert.equal(disparos(gh).length, 1);
  });

  test('a issue de duas etapas, com uma parada destravada pelo /seguir, até a entrega e o fechamento', async () => {
    const gh = githubDeMentira({
      registrarMerges: true,
      issue: { number: 299, title: 'Trabalho em duas etapas', state: 'open', body: VALIDO.replace('- [ ] uma\n', '- [ ] um\n- [ ] dois\n'), labels: [{ name: 'manutenção' }] },
    });
    // Etapa 1: entra, começa e para.
    await rodar(gh, 'issue_comment', comando('/piloto iniciar'));
    assert.equal(gh.dados.estados[299].entrega, 'entrega/299-fluxo');
    await rodar(gh, 'repository_dispatch', despacho(1, 'comecei'));
    await rodar(gh, 'repository_dispatch', despacho(1, 'parei', { pergunta: PERGUNTA }));
    assert.equal(gh.dados.estados[299].estado, 'parada');
    // O /seguir destrava, sem milestone nenhum: a sessão volta com a decisão.
    await rodar(gh, 'issue_comment', comando('/seguir A\n\nsem o campo X', { comment: { id: 902, body: '/seguir A\n\nsem o campo X', author_association: 'OWNER' } }));
    assert.equal(gh.dados.estados[299].estado, 'disparada');
    assert.equal(gh.dados.estados[299].resposta, 'A\n\nsem o campo X');
    assert.equal(gh.escritas.some((e) => 'milestone' in (e.corpo ?? {})), false);
    await rodar(gh, 'repository_dispatch', despacho(1, 'comecei'));
    gh.dados.pr = pr({ body: 'Refs #299\n\n<!-- piloto:etapa 1 -->' });
    await rodar(gh, 'repository_dispatch', despacho(1, 'pr', { numero: 7 }));
    // O CI verde com o parecer aprovado: o portão faz o merge, marca o [x] e pede a etapa 2.
    await rodar(gh, 'workflow_run', eventoCi);
    assert.match(gh.dados.issue.body, /- \[x\] um\n- \[ \] dois/);
    assert.equal(gh.dados.estados[299].etapa, 2);
    assert.equal(gh.dados.estados[299].resposta, null);
    assert.equal(gh.dados.estados[299].pergunta, null, 'a pergunta e a resposta saem no merge da etapa');
    // Etapa 2: começa, abre o PR, o portão faz o merge, e sai o PR final.
    await rodar(gh, 'repository_dispatch', despacho(2, 'comecei'));
    gh.dados.pr = pr({ number: 8, body: 'Refs #299\n\n<!-- piloto:etapa 2 -->' });
    await rodar(gh, 'repository_dispatch', despacho(2, 'pr', { numero: 8 }));
    await rodar(gh, 'workflow_run', { workflow_run: { head_sha: SHA, pull_requests: [{ number: 8 }] } });
    assert.match(gh.dados.issue.body, /- \[x\] um\n- \[x\] dois/);
    // A última etapa pede a sessão do debrief; o link dela abre o PR final.
    assert.equal(gh.dados.estados[299].estado, 'debrief');
    assert.equal(gh.escritas.some((e) => e.metodo === 'POST' && e.caminho === '/pulls'), false);
    await rodar(gh, 'repository_dispatch', { action: 'piloto', client_payload: { issue: 299, evento: 'artefato', dados: { tipo: 'debrief', url: URL_DEBRIEF } } });
    assert.equal(gh.dados.estados[299].estado, 'entrega_aberta');
    assert.equal(gh.dados.estados[299].pr, 50);
    // O usuário faz o merge do PR final, e a issue fecha.
    await rodar(gh, 'issues', { action: 'closed', issue: { number: 299 } });

    // O estado/<N>.json tem o histórico das transições, na ordem.
    assert.deepEqual(caminhoDoHistorico(gh), [
      '∅→disparada (iniciar)', 'disparada→executando (comecei)', 'executando→parada (parei)', 'parada→disparada (seguir)',
      'disparada→executando (comecei)', 'executando→em_revisao (pr)', 'em_revisao→em_revisao (aprovado)', 'em_revisao→disparada (mergeada)',
      'disparada→executando (comecei)', 'executando→em_revisao (pr)', 'em_revisao→em_revisao (aprovado)', 'em_revisao→debrief (mergeada)',
      'debrief→entrega_aberta (artefato)', 'entrega_aberta→concluida (fechada)',
    ]);
    assert.equal(gh.dados.estados[299].estado, 'concluida');

    // Na issue: o painel (criado uma vez, editado depois), a pergunta da parada e o aviso de entrega pronta. Nada mais.
    const novos = naIssue(gh).filter((e) => e.metodo === 'POST');
    assert.equal(novos.length, 3);
    const [painel, parada, entrega] = novos.map((e) => e.corpo.body);
    assert.ok(painel.includes('<!-- piloto:painel -->'));
    assert.match(parada, /A ou B\?/);
    assert.match(entrega, /PR #50/);
    const edicoes = naIssue(gh).filter((e) => e.metodo === 'PATCH');
    assert.ok(edicoes.length >= 10);
    assert.ok(edicoes.every((e) => e.caminho === '/issues/comments/1000'), 'o painel é sempre o mesmo comentário');
    // Tudo o que fala na issue e o PR final saem com o token do App.
    assert.ok(naIssue(gh).every((e) => e.token === 'Bearer p'));
    const final = gh.escritas.find((e) => e.metodo === 'POST' && e.caminho === '/pulls');
    assert.equal(final.token, 'Bearer p');
    assert.match(final.corpo.body, new RegExp(`^Closes #299\n\n## Debrief\n\n${URL_DEBRIEF}\n`));
    assert.deepEqual(reacoes(gh), ['901:eyes:Bearer p', '902:eyes:Bearer p']);
    // Quatro sessões pedidas: o iniciar, o /seguir, a etapa 2 e o debrief.
    assert.equal(disparos(gh).length, 4);
    // Cada transição é um commit na branch piloto, com o GITHUB_TOKEN.
    assert.ok(gravacoes(gh).every((g) => g.corpo.branch === 'piloto' && g.token === 'Bearer t'));
  });
});

describe('os formulários de issue e o contrato (#525)', () => {
  const pasta = join(dirname(fileURLToPath(import.meta.url)), '../.github/ISSUE_TEMPLATE');
  const formularios = readdirSync(pasta).filter((n) => n.endsWith('.yml') && n !== 'config.yml')
    .map((nome) => ({ nome, ...lerFormulario(readFileSync(join(pasta, nome), 'utf8')) }));

  /**
   * O corpo que o GitHub gera de um formulário: `### <label>` e o texto de cada campo (o markdown não entra), o campo
   * vazio como `_No response_`. Aqui, o obrigatório sem valor padrão vem preenchido, e o resto fica como vem.
   */
  const corpoGerado = ({ campos }) => campos.filter((c) => c.tipo !== 'markdown')
    .map((c) => `### ${c.rotulo}\n\n${c.valor || (c.obrigatorio ? 'preenchido por quem abre a issue' : '_No response_')}`)
    .join('\n\n');

  test('há um formulário para cada tipo implementável', () => {
    const tipos = formularios.flatMap((f) => f.rotulos);
    for (const tipo of TIPOS_IMPLEMENTAVEIS) assert.ok(tipos.includes(tipo), `sem formulário para ${tipo}`);
  });

  for (const f of formularios) {
    const implementavel = TIPOS_IMPLEMENTAVEIS.includes(f.rotulos[0]);
    test(`${f.nome}: ${implementavel ? 'só com os obrigatórios, o /piloto iniciar aceita, na etapa 1' : 'o Piloto recusa'}`, () => {
      const corpo = corpoGerado(f);
      const contrato = contratoDaIssue({ corpo, rotulos: f.rotulos });
      if (implementavel) {
        assert.deepEqual(contrato, { valido: true, faltas: [] });
        assert.equal(etapaDaVez(corpo), 1);
      } else {
        assert.equal(contrato.valido, false);
      }
    });
  }
});

describe('o if do job no piloto.yml (#528)', () => {
  const yml = readFileSync(join(dirname(fileURLToPath(import.meta.url)), '../.github/workflows/piloto.yml'), 'utf8');
  // O `if: >-` do job: as linhas mais indentadas que ele, juntas num texto só.
  const [, bloco] = yml.match(/\n {4}if: >-\n((?: {6,}.*\n)+)/) ?? [];
  const condicao = (bloco ?? '').replace(/\s+/g, ' ').trim();
  // A cláusula do workflow_run: o parêntese que começa com `github.event_name != 'workflow_run'`, até fechar.
  const clausula = (() => {
    const inicio = condicao.indexOf("(github.event_name != 'workflow_run'");
    if (inicio < 0) return '';
    let nivel = 0;
    for (let i = inicio; i < condicao.length; i++) {
      if (condicao[i] === '(') nivel++;
      if (condicao[i] === ')' && --nivel === 0) return condicao.slice(inicio, i + 1);
    }
    return '';
  })();

  test('o workflow_run só passa para o CI de um PR com base entrega/*', () => {
    assert.ok(clausula, 'sem a cláusula do workflow_run no if do job');
    assert.equal(clausula, "(github.event_name != 'workflow_run' || (github.event.workflow_run.event == 'pull_request' "
      + "&& startsWith(github.event.workflow_run.pull_requests[0].base.ref, 'entrega/')))");
  });

  test('a cláusula do workflow_run entra no if com &&', () => {
    assert.ok(condicao.startsWith(`\${{ ${clausula} &&`), condicao);
  });
});

// ---------- os artefatos e a prova (docs/plan/piloto-ensina.md, etapa 3) ----------

const URL_MAPA = 'https://claude.ai/artifact/1YsYwF55qjECRnErpiGWoo';
const URL_DEBRIEF = 'https://claude.ai/code/artifact/0b5e-debrief';
const ARTEFATO = { tipo: 'artefato', artefato: { tipo: 'mapa', url: URL_MAPA } };
/** Uma prova com uma questão certa, uma errada em "sei" (o sistema está estranho) e uma errada em "acho" (não sabia). */
const PROVA = {
  id: '537-mapa-classificacao-1', origem: 'discovery', area: 'classificação', artefato: URL_MAPA,
  questoes: [
    { id: 'entrada-sem-regra', resumo: 'Entrada sem regra fica sem categoria?', resposta: 'Fica em "A classificar"', certeza: 'acho', acertou: true },
    {
      id: 'regra-muda', resumo: 'Editar a regra muda o nome das já classificadas?', resposta: 'Muda todas', certeza: 'sei', acertou: false,
      certa: 'Só as que a regra classificou e ninguém corrigiu', porque: 'A tela diz "aplicar a todas".', destino: 'estranho',
    },
    {
      id: 'arquivada', resumo: 'A categoria arquivada recebe lançamento novo?', resposta: 'Não recebe', certeza: 'chute', acertou: false,
      certa: 'Recebe, se a regra apontar para ela', porque: '', destino: 'nao_sabia',
    },
  ],
};
const provaDe = (extra = {}) => ({ tipo: 'prova', prova: { ...PROVA, ...extra } });

describe('transicao: os artefatos e a prova', () => {
  test('sem estado + artefato: discovery, com o artefato e o painel', () => {
    const r = transicao(null, ARTEFATO, { agora: AGORA, issue: 512 });
    assert.equal(r.valida, true);
    assert.equal(r.estado.estado, 'discovery');
    assert.equal(r.estado.issue, 512);
    assert.equal(r.estado.etapa, null);
    assert.equal(r.estado.entrega, null);
    assert.equal(r.estado.provaDoDebrief, null);
    assert.deepEqual(r.estado.artefatos, [{ tipo: 'mapa', url: URL_MAPA, em: AGORA.toISOString() }]);
    assert.deepEqual(r.estado.historico.map((h) => [h.de, h.para, h.evento]), [[null, 'discovery', 'artefato']]);
    assert.deepEqual(efeitos(r), ['painel']);
  });

  test('qualquer outro estado + artefato: o mesmo estado, o artefato na lista e o painel; a mesma URL não se repete', () => {
    // O debrief em `debrief` e em `entrega_aberta` tem linha própria (etapa 4); nos outros, ele é um artefato como os outros.
    for (const [de, tipo] of [...['discovery', 'aguardando_plano', 'disparada', 'executando', 'parada', 'em_revisao', 'pausada', 'concluida'].map((d) => [d, 'debrief']),
      ['debrief', 'prova'], ['entrega_aberta', 'prova']]) {
      const antes = est(de, { artefatos: [{ tipo: 'mapa', url: URL_MAPA, em: horasAtras(5) }] });
      const r = transicao(antes, { tipo: 'artefato', artefato: { tipo, url: URL_DEBRIEF } }, ctxDe());
      assert.equal(r.estado.estado, de, de);
      assert.equal(r.estado.desde, antes.desde, `${de}: o desde não muda`);
      assert.deepEqual(r.estado.artefatos.map((a) => a.tipo), ['mapa', tipo], de);
      assert.deepEqual(efeitos(r), ['painel'], de);
      const repetido = transicao(r.estado, { tipo: 'artefato', artefato: { tipo, url: URL_DEBRIEF } }, ctxDe());
      assert.deepEqual(repetido.estado.artefatos, r.estado.artefatos, `${de}: a mesma URL`);
    }
  });

  test('sem estado + prova: continua sem estado; as ideias e o comentário, sem painel', () => {
    const r = transicao(null, provaDe({ origem: 'bug' }), { agora: AGORA, issue: 600 });
    assert.equal(r.valida, true);
    assert.equal(r.estado, null);
    assert.deepEqual(r.efeitos, [{ tipo: 'ideias' }, { tipo: 'comentar', texto: 'prova' }]);
  });

  test('qualquer estado + prova: o mesmo estado, as ideias, o comentário e o painel', () => {
    for (const de of ['discovery', 'aguardando_plano', 'disparada', 'executando', 'parada', 'em_revisao', 'entrega_aberta', 'pausada', 'concluida']) {
      const antes = est(de);
      const r = transicao(antes, provaDe(), ctxDe());
      assert.equal(r.valida, true, de);
      assert.equal(r.estado.estado, de, de);
      assert.equal(r.estado.desde, antes.desde, de);
      assert.equal(r.estado.provaDoDebrief ?? null, null, de);
      assert.deepEqual(r.efeitos.map((e) => e.tipo), ['ideias', 'comentar', 'painel'], de);
    }
  });

  test('prova com origem debrief: a prova do debrief fica respondida', () => {
    for (const de of ['entrega_aberta', 'concluida', 'executando']) {
      const r = transicao(est(de, { provaDoDebrief: 'pedida' }), provaDe({ origem: 'debrief' }), ctxDe());
      assert.equal(r.estado.provaDoDebrief, 'respondida', de);
      assert.equal(r.estado.estado, de, de);
    }
  });

  for (const de of ['entrega_aberta', 'concluida']) {
    test(`${de} + /piloto prova, com o debrief e a prova não respondida: pedida, 👀, a sessão e o painel`, () => {
      for (const antes of [null, 'pendente', 'pedida']) {
        const r = transicao(est(de, { artefatos: [{ tipo: 'debrief', url: URL_DEBRIEF, em: horasAtras(2) }], provaDoDebrief: antes }), { tipo: 'prova' }, ctxDe());
        assert.equal(r.valida, true, String(antes));
        assert.equal(r.estado.estado, de);
        assert.equal(r.estado.provaDoDebrief, 'pedida');
        assert.deepEqual(efeitos(r), ['disparar', 'painel', 'reagir:entendi'], String(antes));
      }
    });
  }

  test('discovery + iniciar: as quatro linhas de hoje, guardando os artefatos', () => {
    const discovery = est('discovery', { etapa: null, entrega: null, painel: 42, artefatos: [{ tipo: 'mapa', url: URL_MAPA, em: horasAtras(5) }] });
    const casos = [
      [{ contrato: { valido: false, faltas: ['x'] } }, 'discovery', ['comentar:recusa']],
      [{ planoNaMain: false, entrega: null }, 'aguardando_plano', ['painel', 'reagir:entendi']],
      [{ prDaEtapa: 77 }, 'em_revisao', ['painel', 'reagir:entendi']],
      [{}, 'disparada', ['disparar', 'painel', 'reagir:entendi']],
    ];
    for (const [extra, para, esperado] of casos) {
      const r = transicao(discovery, { tipo: 'iniciar' }, ctxDe(extra));
      assert.equal(r.valida, true, para);
      assert.equal(r.estado.estado, para);
      assert.equal(r.estado.painel, 42, para);
      assert.deepEqual(r.estado.artefatos, discovery.artefatos, para);
      assert.deepEqual(efeitos(r), esperado, para);
    }
    assert.equal(transicao(discovery, { tipo: 'iniciar' }, ctxDe()).estado.etapa, 2);
  });

  test('o iniciar sem estado e o de concluida começam com os artefatos de antes (ou nenhum) e a prova do debrief guardada', () => {
    assert.deepEqual(transicao(null, { tipo: 'iniciar' }, ctxDe()).estado.artefatos, []);
    const reaberta = est('concluida', { artefatos: [{ tipo: 'debrief', url: URL_DEBRIEF, em: horasAtras(9) }], provaDoDebrief: 'respondida' });
    const r = transicao(reaberta, { tipo: 'iniciar' }, ctxDe());
    assert.deepEqual(r.estado.artefatos, reaberta.artefatos);
    assert.equal(r.estado.provaDoDebrief, 'respondida');
  });

  test('discovery + status: o painel; + fechada: concluida', () => {
    assert.deepEqual(efeitos(transicao(est('discovery'), { tipo: 'status' }, ctxDe())), ['painel', 'reagir:entendi']);
    assert.equal(transicao(est('discovery'), { tipo: 'fechada' }, ctxDe()).estado.estado, 'concluida');
  });

  test('inválidos: pausar em discovery, /piloto prova sem o debrief, com a prova respondida ou fora de entrega_aberta e concluida', () => {
    const invalido = (estado, evento) => {
      const r = transicao(estado, evento, ctxDe());
      assert.equal(r.valida, false, `${estado?.estado} + ${evento.tipo}`);
      assert.equal(r.estado, estado);
      assert.deepEqual(r.efeitos, [{ tipo: 'reagir', reacao: 'confuso' }]);
    };
    const debrief = [{ tipo: 'debrief', url: URL_DEBRIEF, em: horasAtras(2) }];
    invalido(est('discovery'), { tipo: 'pausar' });
    invalido(est('entrega_aberta'), { tipo: 'prova' });
    invalido(est('entrega_aberta', { artefatos: [{ tipo: 'mapa', url: URL_MAPA, em: horasAtras(2) }] }), { tipo: 'prova' });
    invalido(est('concluida', { artefatos: debrief, provaDoDebrief: 'respondida' }), { tipo: 'prova' });
    for (const de of ['discovery', 'disparada', 'executando', 'parada', 'em_revisao', 'pausada']) invalido(est(de, { artefatos: debrief, provaDoDebrief: 'pendente' }), { tipo: 'prova' });
    invalido(null, { tipo: 'prova' });
  });

  test('relogio em discovery não faz nada', () => {
    assert.equal(transicao(est('discovery'), { tipo: 'relogio' }, ctxDe()).nada, true);
  });
});

describe('eventoDaSessao: o artefato e a prova', () => {
  const payload = (evento, dados) => ({ issue: 512, evento, dados });

  test('artefato: o tipo e a URL de um artifact, sem etapa e sem estado', () => {
    assert.deepEqual(eventoDaSessao(payload('artefato', { tipo: 'mapa', url: URL_MAPA }), null), { evento: ARTEFATO });
    assert.deepEqual(eventoDaSessao(payload('artefato', { tipo: 'debrief', url: URL_DEBRIEF }), null), { evento: { tipo: 'artefato', artefato: { tipo: 'debrief', url: URL_DEBRIEF } } });
    assert.deepEqual(eventoDaSessao({ ...payload('artefato', { tipo: 'prova', url: URL_MAPA }), etapa: 9 }, est('executando')).evento.artefato.tipo, 'prova');
  });

  test('artefato com outro tipo ou outra URL: aviso', () => {
    for (const dados of [undefined, {}, { tipo: 'ensaio', url: URL_MAPA }, { tipo: 'mapa' }, { tipo: 'mapa', url: 'https://example.com/artifact/x' },
      { tipo: 'mapa', url: 'http://claude.ai/artifact/x' }, { tipo: 'mapa', url: 'https://claude.ai/artifact/x)<!--' }, { tipo: 'mapa', url: 'https://claude.ai/chat/x' }]) {
      assert.match(eventoDaSessao(payload('artefato', dados), null).aviso, /artefato/, JSON.stringify(dados));
    }
  });

  test('prova: os campos conhecidos, sem etapa e sem estado; o que vier a mais fica de fora', () => {
    const r = eventoDaSessao(payload('prova', { ...PROVA, extra: 'x', questoes: PROVA.questoes.map((q) => ({ ...q, html: '<b>' })) }), null);
    assert.deepEqual(r, { evento: { tipo: 'prova', prova: PROVA } });
    const certa = eventoDaSessao(payload('prova', { ...PROVA, questoes: [{ ...PROVA.questoes[0], certa: 'x', destino: 'estranho' }] }), null);
    assert.deepEqual(Object.keys(certa.evento.prova.questoes[0]), ['id', 'resumo', 'resposta', 'certeza', 'acertou']);
  });

  test('prova: os limites, no limite passa', () => {
    const grande = { ...PROVA.questoes[1], resumo: 'r'.repeat(LIMITES_DA_PROVA.resumo), resposta: 'a'.repeat(300), certa: 'c'.repeat(300), porque: 'p'.repeat(1500) };
    const dez = Array.from({ length: 10 }, (_, i) => ({ ...grande, id: `q-${i}` }));
    assert.ok(eventoDaSessao(payload('prova', { ...PROVA, questoes: dez }), null).evento);
    assert.ok(eventoDaSessao(payload('prova', { ...PROVA, id: '512-mapa-classificação-1', area: 'front/rule' }), null).evento, 'o id com acento');
  });

  test('prova que falta campo ou passa dos limites: aviso', () => {
    const [certa, errada] = PROVA.questoes;
    const casos = [
      {}, { ...PROVA, id: undefined }, { ...PROVA, id: 'com espaço' }, { ...PROVA, id: 'a-->b' }, { ...PROVA, origem: 'outra' },
      { ...PROVA, id: 'a b' }, { ...PROVA, id: '-a' }, { ...PROVA, area: '' }, { ...PROVA, area: 'x'.repeat(101) }, { ...PROVA, artefato: undefined }, { ...PROVA, artefato: 'https://x/y' },
      { ...PROVA, questoes: [] }, { ...PROVA, questoes: 'x' }, { ...PROVA, questoes: Array.from({ length: 11 }, (_, i) => ({ ...certa, id: `q${i}` })) },
      { ...PROVA, questoes: [certa, certa] },
      { ...PROVA, questoes: [{ ...certa, id: undefined }] },
      { ...PROVA, questoes: [{ ...certa, resumo: ' ' }] },
      { ...PROVA, questoes: [{ ...certa, resumo: 'r'.repeat(301) }] },
      { ...PROVA, questoes: [{ ...certa, resposta: undefined }] },
      { ...PROVA, questoes: [{ ...certa, resposta: 'a'.repeat(301) }] },
      { ...PROVA, questoes: [{ ...certa, certeza: 'talvez' }] },
      { ...PROVA, questoes: [{ ...certa, acertou: 'sim' }] },
      { ...PROVA, questoes: [{ ...errada, certa: undefined }] },
      { ...PROVA, questoes: [{ ...errada, certa: 'c'.repeat(301) }] },
      { ...PROVA, questoes: [{ ...errada, porque: undefined }] },
      { ...PROVA, questoes: [{ ...errada, porque: 'p'.repeat(1501) }] },
      { ...PROVA, questoes: [{ ...errada, destino: undefined }] },
      { ...PROVA, questoes: [{ ...errada, destino: 'lacuna' }] },
      { ...PROVA, questoes: [null] },
    ];
    for (const dados of casos) assert.match(eventoDaSessao(payload('prova', dados), null).aviso ?? '', /prova/, JSON.stringify(dados).slice(0, 120));
  });

  test('os eventos da etapa continuam pedindo a etapa', () => {
    assert.match(eventoDaSessao({ issue: 512, evento: 'comecei' }, est('disparada')).aviso, /etapa/);
  });
});

describe('lerComando: /piloto prova', () => {
  test('é o comando prova, sem os dados da prova', () => {
    assert.deepEqual(lerComando('/piloto prova'), { tipo: 'prova' });
    assert.deepEqual(lerComando('/PILOTO Prova\nrespondi tudo'), { tipo: 'prova' });
    assert.equal(lerComando('/piloto prova agora'), null);
  });
});

describe('eventoDoVigia: discovery', () => {
  test('o vigia ignora o discovery, salvo a issue fechada', () => {
    const base = { aberta: true, planoNaMain: true, pr: null, avaliado: null, agora: AGORA.getTime() };
    assert.equal(eventoDoVigia({ ...base, estado: est('discovery') }), null);
    assert.deepEqual(eventoDoVigia({ ...base, estado: est('discovery'), aberta: false }), { tipo: 'fechada' });
  });
});

describe('os textos dos artefatos e da prova', () => {
  const AGORA_TEXTO = new Date('2026-11-12T18:00:00Z');
  const ISSUE = { body: '## Etapas\n\n- [x] O simulator\n- [ ] O discovery\n' };
  const ARTEFATOS = [
    { tipo: 'mapa', url: URL_MAPA, em: '2026-11-12T01:30:00Z' },
    { tipo: 'prova', url: 'https://claude.ai/artifact/Prova2', em: '2026-11-12T14:00:00Z' },
  ];

  test('painel com artefatos: a seção, uma linha por artefato (o tipo, o link e o dia, no fuso do usuário), antes do marcador', () => {
    const estado = { versao: 1, issue: 537, estado: 'executando', etapa: 2, desde: '2026-11-12T17:00:00Z', entrega: 'entrega/537-piloto-ensina', pr: null, sessao: null, artefatos: ARTEFATOS };
    assert.equal(textoDoPainel(estado, ISSUE, [{ etapa: 1, numero: 542 }], AGORA_TEXTO), [
      '**🛠️ Sessão em andamento** · etapa 2 de 2 · há 1 h',
      '',
      '- Entrega: `entrega/537-piloto-ensina`',
      '',
      '| # | Etapa | | PR |',
      '|---|---|---|---|',
      '| 1 | O simulator | ✅ | #542 |',
      '| 2 | O discovery | ▶️ | — |',
      '',
      '**Artefatos**',
      '',
      `- Mapa: ${URL_MAPA} · 11/11/2026`,
      '- Prova: https://claude.ai/artifact/Prova2 · 12/11/2026',
      '',
      '<!-- piloto:painel -->',
      'Comandos: `/piloto pausar` · `/piloto status`',
    ].join('\n'));
  });

  test('painel em discovery: 🧭, sem etapa, e os comandos /piloto iniciar e /piloto status', () => {
    const texto = textoDoPainel({ versao: 1, issue: 512, estado: 'discovery', etapa: null, desde: '2026-11-12T17:30:00Z', artefatos: ARTEFATOS.slice(0, 1) }, { body: '## Problema\n\nx\n' }, [], AGORA_TEXTO);
    assert.equal(texto, [
      '**🧭 Em discovery** · há 30 min',
      '',
      '**Artefatos**',
      '',
      `- Mapa: ${URL_MAPA} · 11/11/2026`,
      '',
      '<!-- piloto:painel -->',
      'Comandos: `/piloto iniciar` · `/piloto status`',
    ].join('\n'));
  });

  test('painel com a prova do debrief: a linha da prova e o /piloto prova enquanto ela não é respondida', () => {
    const estado = (provaDoDebrief, de = 'entrega_aberta') => ({ versao: 1, issue: 537, estado: de, etapa: 5, desde: '2026-11-12T17:00:00Z', pr: 560, artefatos: [{ tipo: 'debrief', url: URL_DEBRIEF, em: '2026-11-12T16:00:00Z' }], provaDoDebrief });
    const pendente = textoDoPainel(estado('pendente'), { body: '' }, [], AGORA_TEXTO);
    assert.ok(pendente.includes(`- Debrief: ${URL_DEBRIEF} · 12/11/2026\n- Prova do debrief: pendente\n`));
    assert.ok(pendente.endsWith('Comandos: `/piloto pausar` · `/piloto status` · `/piloto prova`'));
    assert.ok(textoDoPainel(estado('pedida', 'concluida'), { body: '' }, [], AGORA_TEXTO).endsWith('<!-- piloto:painel -->\nComandos: `/piloto prova`'));
    const respondida = textoDoPainel(estado('respondida', 'concluida'), { body: '' }, [], AGORA_TEXTO);
    assert.ok(respondida.includes('- Prova do debrief: respondida'));
    assert.ok(respondida.endsWith('<!-- piloto:painel -->'));
  });

  test('prova: o marcador, o título, o link, o placar e uma linha por questão; "sei e errou" com ⚠️ e negrito, e a ideia aberta', () => {
    assert.equal(textoDaProva(PROVA, new Map([['regra-muda', 612]])), [
      '<!-- piloto:prova id=537-mapa-classificacao-1 -->',
      '## 🧪 Prova: classificação (discovery)',
      '',
      `Artefato: ${URL_MAPA}`,
      '',
      '**1 de 3** certas.',
      '',
      '- ✅ Entrada sem regra fica sem categoria? — Fica em "A classificar" (acho)',
      '- ❌ ⚠️ **Editar a regra muda o nome das já classificadas? — Muda todas (sei): sei e errou**',
      '  - Certa: Só as que a regra classificou e ninguém corrigiu',
      '  - Por quê: A tela diz "aplicar a todas".',
      '  - Destino: o sistema está estranho → #612',
      '- ❌ A categoria arquivada recebe lançamento novo? — Não recebe (chute)',
      '  - Certa: Recebe, se a regra apontar para ela',
      '  - Destino: eu não sabia',
    ].join('\n'));
  });

  test('prova: a origem em palavras', () => {
    assert.match(textoDaProva({ ...PROVA, origem: 'bug' }), /^## 🧪 Prova: classificação \(depois de um bug\)$/m);
    assert.match(textoDaProva({ ...PROVA, origem: 'debrief' }), /\(debrief\)$/m);
    assert.match(textoDaProva({ ...PROVA, origem: 'avulsa' }), /\(avulsa\)$/m);
  });

  test('o texto que vem da sessão: numa linha, sem comentário HTML e com as menções entre crases', () => {
    assert.equal(falaDaSessao('a\n  b'), 'a b');
    assert.equal(falaDaSessao('x <!-- piloto:painel --> y'), 'x y');
    assert.equal(falaDaSessao('x <!-- solto'), 'x solto');
    assert.equal(falaDaSessao('fim --> aqui'), 'fim aqui');
    assert.equal(falaDaSessao('fala com @dono e @org/time'), 'fala com `@dono` e `@org/time`');
    assert.equal(falaDaSessao('@inicio, a@b.com e ação@x'), '`@inicio`, a@b.com e ação@x');
    assert.equal(falaDaSessao('_@sublinhado_ e `@solto e `ver @x`'), "_`@sublinhado`_ e '`@solto` e 'ver `@x`'");
    const texto = textoDaProva({ ...PROVA, area: '@x <!-- piloto:prova id=outra -->', questoes: [{ ...PROVA.questoes[1], resumo: '<!--\n-->@y\nz' }] });
    assert.equal((texto.match(/<!--/g) ?? []).length, 1);
    assert.ok(texto.includes('## 🧪 Prova: `@x` (discovery)'));
    assert.ok(texto.includes('**`@y` z — Muda todas (sei): sei e errou**'));
  });

  test('ideia: o título "O sistema está estranho", o corpo do formulário de ideia e o marcador', () => {
    const { titulo, corpo } = textoDaIdeia(PROVA, PROVA.questoes[1], 512);
    assert.equal(titulo, 'O sistema está estranho: Editar a regra muda o nome das já classificadas?');
    assert.equal(corpo, [
      '<!-- piloto:ideia prova=537-mapa-classificacao-1 questao=regra-muda -->',
      '### Motivação',
      '',
      'Na prova da área classificação (discovery, na #512), a resposta foi "Muda todas" (sei), e o código de hoje diz "Só as que a regra classificou e ninguém corrigiu". Quem respondeu achou que o sistema está estranho, não que não sabia.',
      '',
      'O porquê, nas palavras de quem respondeu: A tela diz "aplicar a todas".',
      '',
      `Artefato: ${URL_MAPA}`,
      '',
      '### O que explorar',
      '',
      'Se o comportamento de hoje é o que se quer, ou se o código deve mudar para ficar como a resposta esperava.',
      '',
      '### Em aberto',
      '',
      '- O comportamento de hoje fica, e o que muda é a explicação (o nome, a tela, a documentação), ou muda o código?',
      '',
      '_Aberta pelo Piloto a partir da prova (ADR-0051)._',
    ].join('\n'));
    assert.ok(corpo.startsWith(marcadorDaIdeia(PROVA.id, 'regra-muda')));
  });

  test('ideia: o título fica em 120 caracteres, e o porquê vazio sai', () => {
    const { titulo, corpo } = textoDaIdeia(PROVA, { ...PROVA.questoes[1], resumo: 'r'.repeat(300), porque: '' }, 512);
    assert.equal(titulo.length, 120);
    assert.ok(titulo.endsWith('…'));
    const comEmoji = textoDaIdeia(PROVA, { ...PROVA.questoes[1], resumo: `${'r'.repeat(92)}😀😀😀😀😀😀` }, 512).titulo;
    assert.equal(Array.from(comEmoji).length, 120);
    assert.ok(comEmoji.endsWith('😀…'), comEmoji);
    assert.ok(!corpo.includes('O porquê'));
  });

  test('o corpo da ideia tem as seções do formulário de ideia', () => {
    const formulario = readFileSync(join(dirname(fileURLToPath(import.meta.url)), '..', '.github', 'ISSUE_TEMPLATE', 'ideia.yml'), 'utf8');
    const rotulos = [...formulario.matchAll(/^\s+label:\s*(.+)$/gm)].map((m) => m[1].trim());
    assert.deepEqual(rotulos, ['Motivação', 'O que explorar', 'Em aberto']);
    const { corpo } = textoDaIdeia(PROVA, PROVA.questoes[1], 512);
    assert.deepEqual([...corpo.matchAll(/^### (.+)$/gm)].map((m) => m[1]), rotulos);
  });
});

describe('executar: os artefatos e a prova', () => {
  const despacho = (client_payload) => ({ action: 'piloto', client_payload });
  const comentariosNa = (gh, n) => gh.escritas.filter((e) => e.metodo === 'POST' && e.caminho === `/issues/${n}/comments`);
  const ideiasAbertas = (gh) => gh.escritas.filter((e) => e.metodo === 'POST' && e.caminho === '/issues');

  test('artefato numa issue sem estado: grava o discovery e cria o painel, sem disparar', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, evento: 'artefato', dados: { tipo: 'mapa', url: URL_MAPA } }));
    const salvo = gh.dados.estados[299];
    assert.equal(salvo.estado, 'discovery');
    assert.deepEqual(salvo.artefatos, [{ tipo: 'mapa', url: URL_MAPA, em: AGORA_EXEC.toISOString() }]);
    assert.equal(salvo.painel, 1000);
    assert.equal(gravacoes(gh)[0].corpo.message, 'piloto: #299 sem estado → discovery (artefato)');
    const [painel] = comentariosNa(gh, 299);
    assert.equal(painel.token, 'Bearer p');
    assert.match(painel.corpo.body, /^\*\*🧭 Em discovery\*\*/);
    assert.ok(painel.corpo.body.includes(`- Mapa: ${URL_MAPA} · 27/10/2026`));
    assert.deepEqual(disparos(gh), []);
  });

  test('artefato numa issue com estado: o mesmo estado, o artefato guardado e o painel editado', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'executando', pr: null }) } });
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, etapa: 7, evento: 'artefato', dados: { tipo: 'prova', url: URL_MAPA } }));
    assert.equal(gh.dados.estados[299].estado, 'executando');
    assert.deepEqual(gh.dados.estados[299].artefatos.map((a) => a.url), [URL_MAPA]);
    assert.ok(gh.escritas.some((e) => e.metodo === 'PATCH' && e.caminho === '/issues/comments/77' && e.corpo.body.includes('**Artefatos**')));
  });

  test('prova numa issue sem estado: só comenta e abre a ideia, sem gravar estado nem painel', async () => {
    const gh = githubDeMentira();
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, evento: 'prova', dados: { ...PROVA, origem: 'bug' } }));
    assert.deepEqual(gravacoes(gh), []);
    assert.equal(gh.dados.estados[299], undefined);
    const [ideia] = ideiasAbertas(gh);
    assert.equal(ideia.token, 'Bearer p');
    assert.deepEqual(ideia.corpo.labels, ['ideia']);
    assert.equal(ideia.corpo.title, 'O sistema está estranho: Editar a regra muda o nome das já classificadas?');
    assert.ok(ideia.corpo.body.startsWith(marcadorDaIdeia(PROVA.id, 'regra-muda')));
    const comentarios = comentariosNa(gh, 299);
    assert.equal(comentarios.length, 1);
    assert.equal(comentarios[0].token, 'Bearer p');
    assert.match(comentarios[0].corpo.body, /^<!-- piloto:prova id=537-mapa-classificacao-1 -->\n## 🧪 Prova: classificação \(depois de um bug\)/);
    assert.ok(comentarios[0].corpo.body.includes('  - Destino: o sistema está estranho → #600'));
    assert.deepEqual(disparos(gh), []);
  });

  test('a ideia que já existe com o mesmo marcador não se repete: o comentário cita a de antes', async () => {
    const gh = githubDeMentira({ ideias: [{ number: 588, body: `${marcadorDaIdeia(PROVA.id, 'regra-muda')}\n### Motivação` }, { number: 589, body: marcadorDaIdeia('outra', 'regra-muda') }] });
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, evento: 'prova', dados: PROVA }));
    assert.deepEqual(ideiasAbertas(gh), []);
    assert.ok(comentariosNa(gh, 299)[0].corpo.body.includes('→ #588'));
  });

  test('prova sem "estranho" não lê nem abre ideia', async () => {
    const gh = githubDeMentira();
    const questoes = PROVA.questoes.map((q) => (q.destino === 'estranho' ? { ...q, destino: 'nao_sabia' } : q));
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, evento: 'prova', dados: { ...PROVA, questoes } }));
    assert.deepEqual(ideiasAbertas(gh), []);
    assert.equal(comentariosNa(gh, 299).length, 1);
  });

  test('prova do debrief numa issue com estado: comenta, a prova fica respondida e o painel muda', async () => {
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'entrega_aberta', pr: 50, provaDoDebrief: 'pedida', artefatos: [{ tipo: 'debrief', url: URL_DEBRIEF, em: '2026-10-27T10:00:00Z' }] }) } });
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, evento: 'prova', dados: { ...PROVA, origem: 'debrief', artefato: URL_DEBRIEF } }));
    const salvo = gh.dados.estados[299];
    assert.equal(salvo.estado, 'entrega_aberta');
    assert.equal(salvo.provaDoDebrief, 'respondida');
    assert.equal(comentariosNa(gh, 299).length, 1);
    assert.ok(gh.escritas.some((e) => e.metodo === 'PATCH' && e.caminho === '/issues/comments/77' && e.corpo.body.includes('- Prova do debrief: respondida')));
  });

  test('a prova fora dos limites só avisa', async () => {
    const gh = githubDeMentira();
    const linhas = [];
    await rodar(gh, 'repository_dispatch', despacho({ issue: 299, evento: 'prova', dados: { ...PROVA, questoes: [] } }), AMBIENTE, (l) => linhas.push(l));
    assert.deepEqual(gh.escritas, []);
    assert.ok(linhas.some((l) => l.startsWith('::warning::a prova da #299')));
  });

  test('/piloto prova em entrega_aberta com o debrief: pedida, 👀 e a sessão pedida; sem o debrief, 😕', async () => {
    const debrief = [{ tipo: 'debrief', url: URL_DEBRIEF, em: '2026-10-27T10:00:00Z' }];
    const gh = githubDeMentira({ estados: { 299: emRevisao({ estado: 'entrega_aberta', pr: 50, provaDoDebrief: 'pendente', artefatos: debrief }) } });
    await rodar(gh, 'issue_comment', comando('/piloto prova'));
    assert.equal(gh.dados.estados[299].provaDoDebrief, 'pedida');
    assert.equal(gh.dados.estados[299].estado, 'entrega_aberta');
    assert.deepEqual(reacoes(gh), ['901:eyes:Bearer p']);
    assert.deepEqual(disparos(gh).map((d) => d.corpo), [{ text: 'Issue #299' }]);

    const sem = githubDeMentira({ estados: { 299: emRevisao({ estado: 'entrega_aberta', pr: 50 }) } });
    await rodar(sem, 'issue_comment', comando('/piloto prova'));
    assert.deepEqual(reacoes(sem), ['901:confused:Bearer p']);
    assert.deepEqual(gravacoes(sem), []);
    assert.deepEqual(disparos(sem), []);
  });

  test('o iniciar de uma issue em discovery entra no Piloto guardando os artefatos', async () => {
    const gh = githubDeMentira({ estados: { 299: { versao: 1, issue: 299, estado: 'discovery', etapa: null, desde: '2026-10-27T09:00:00Z', tentativas: 0, entrega: null, pr: null, painel: 77, sessao: null, pergunta: null, resposta: null, anterior: null, artefatos: [{ tipo: 'mapa', url: URL_MAPA, em: '2026-10-27T09:00:00Z' }], provaDoDebrief: null, historico: [] } } });
    await rodar(gh, 'issue_comment', comando('/piloto iniciar'));
    const salvo = gh.dados.estados[299];
    assert.equal(salvo.estado, 'disparada');
    assert.equal(salvo.etapa, 2);
    assert.equal(salvo.painel, 77);
    assert.deepEqual(salvo.artefatos.map((a) => a.url), [URL_MAPA]);
    assert.equal(disparos(gh).length, 1);
  });

  test('o vigia passa pelo discovery sem fazer nada', async () => {
    const gh = githubDeMentira({ estados: { 299: { versao: 1, issue: 299, estado: 'discovery', etapa: null, desde: '2026-10-01T09:00:00Z', tentativas: 0, painel: 77, artefatos: [], historico: [] } } });
    await rodar(gh, 'schedule', {});
    assert.deepEqual(gh.escritas, []);
  });
});
