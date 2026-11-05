// Testes do ja-testado (#448): node --test tools/ (sem rede: o GitHub entra como dados ou como um fetch de mentira)
import assert from 'node:assert/strict';
import { describe, test } from 'node:test';
import { decidir, execucaoQueTestou, nomeDoArtefato, procurarNoGitHub, soVersao } from './ja-testado.mjs';

const ARVORE = 'a1b2c3d4e5f60718293a4b5c6d7e8f9012345678';
const VERDE = { id: 7, path: '.github/workflows/ci.yml', conclusion: 'success', html_url: 'https://github.com/o/r/actions/runs/7' };
const artefato = (extra = {}) => ({ name: nomeDoArtefato(ARVORE), expired: false, workflow_run: { id: 7 }, ...extra });

describe('soVersao', () => {
  test('o merge do PR de versão só com os arquivos da versão pula', () => {
    assert.equal(
      soVersao({
        titulo: 'chore(main): release 1.16.0 (#437)',
        arquivos: ['.release-please-manifest.json', 'CHANGELOG.md', 'back/pom.xml', 'front/package-lock.json', 'front/package.json'],
      }),
      true,
    );
  });

  test('o título do release-please com código junto não pula', () => {
    assert.equal(soVersao({ titulo: 'chore(main): release 1.16.0 (#437)', arquivos: ['CHANGELOG.md', 'back/src/A.java'] }), false);
  });

  test('um PR comum que só mexe no pom não pula', () => {
    assert.equal(soVersao({ titulo: 'chore(deps): bump the back-menores group (#438)', arquivos: ['back/pom.xml'] }), false);
  });

  test('sem a lista de arquivos (sem o pai no checkout) não pula', () => {
    assert.equal(soVersao({ titulo: 'chore(main): release 1.16.0', arquivos: [] }), false);
  });
});

describe('execucaoQueTestou', () => {
  const execucoes = new Map([[7, VERDE]]);

  test('o artefato da árvore, de um CI verde, conta', () => {
    assert.equal(execucaoQueTestou({ arvore: ARVORE, artefatos: [artefato()], execucoes }), VERDE);
  });

  test('sem artefato com o nome da árvore, não', () => {
    assert.equal(execucaoQueTestou({ arvore: ARVORE, artefatos: [artefato({ name: nomeDoArtefato('outra') })], execucoes }), null);
    assert.equal(execucaoQueTestou({ arvore: ARVORE, artefatos: [], execucoes }), null);
  });

  test('o artefato expirado não conta', () => {
    assert.equal(execucaoQueTestou({ arvore: ARVORE, artefatos: [artefato({ expired: true })], execucoes }), null);
  });

  test('o de uma execução que não terminou verde não conta', () => {
    for (const conclusion of ['failure', 'cancelled', null]) {
      const ex = new Map([[7, { ...VERDE, conclusion }]]);
      assert.equal(execucaoQueTestou({ arvore: ARVORE, artefatos: [artefato()], execucoes: ex }), null, String(conclusion));
    }
  });

  test('o de outro workflow com o mesmo nome de artefato não conta', () => {
    const ex = new Map([[7, { ...VERDE, path: '.github/workflows/outro.yml' }]]);
    assert.equal(execucaoQueTestou({ arvore: ARVORE, artefatos: [artefato()], execucoes: ex }), null);
  });

  test('um verde entre vários artefatos basta', () => {
    const ex = new Map([[6, { ...VERDE, id: 6, conclusion: 'failure' }], [7, VERDE]]);
    const artefatos = [artefato({ workflow_run: { id: 6 } }), artefato()];
    assert.equal(execucaoQueTestou({ arvore: ARVORE, artefatos, execucoes: ex }), VERDE);
  });
});

describe('decidir', () => {
  test('árvore testada pula, com o CI que a testou no motivo', () => {
    const d = decidir({ evento: 'pull_request', testadaPor: VERDE });
    assert.equal(d.pular, true);
    assert.match(d.motivo, /runs\/7/);
  });

  test('árvore nova roda', () => {
    assert.equal(decidir({ evento: 'pull_request' }).pular, false);
  });

  test('o commit só de versão pula no push, não no PR', () => {
    const versao = { titulo: 'chore(main): release 1.16.0 (#437)', arquivos: ['CHANGELOG.md'] };
    assert.equal(decidir({ evento: 'push', ...versao }).pular, true);
    assert.equal(decidir({ evento: 'pull_request', ...versao }).pular, false);
  });
});

describe('procurarNoGitHub', () => {
  /** Um fetch de mentira que responde pelas rotas e guarda o que foi pedido. */
  function falso(rotas) {
    const pedidos = [];
    const fetch = async (url) => {
      pedidos.push(url);
      const rota = Object.keys(rotas).find((r) => url.includes(r));
      if (!rota) return { ok: false, status: 404, json: async () => ({}) };
      return { ok: true, status: 200, json: async () => rotas[rota] };
    };
    return { fetch, pedidos };
  }

  test('pede os artefatos pelo nome da árvore e a execução de cada um', async () => {
    const { fetch, pedidos } = falso({
      [`/actions/artifacts?name=${nomeDoArtefato(ARVORE)}`]: { artifacts: [artefato()] },
      '/actions/runs/7': VERDE,
    });
    const run = await procurarNoGitHub({ arvore: ARVORE, fetch, repo: 'o/r', token: 't' });
    assert.equal(run.id, 7);
    assert.ok(pedidos[0].startsWith('https://api.github.com/repos/o/r/actions/artifacts?name=testado-'));
  });

  test('o artefato expirado nem busca a execução', async () => {
    const { fetch, pedidos } = falso({
      '/actions/artifacts': { artifacts: [artefato({ expired: true })] },
    });
    assert.equal(await procurarNoGitHub({ arvore: ARVORE, fetch, repo: 'o/r', token: 't' }), null);
    assert.equal(pedidos.length, 1);
  });

  test('erro da API sobe, para o executar rodar tudo', async () => {
    const { fetch } = falso({});
    await assert.rejects(procurarNoGitHub({ arvore: ARVORE, fetch, repo: 'o/r', token: 't' }), /404/);
  });
});
