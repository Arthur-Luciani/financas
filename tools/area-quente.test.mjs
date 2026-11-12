// Testes do area-quente.mjs: node --test tools/*.test.mjs
// O Git é de verdade, num repositório de mentira criado no teste; o `gh` é dublê (nada chama o GitHub).
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterEach, describe, test } from 'node:test';
import {
  areasDoArquivo, argumentos, avaliar, contarPorArea, inicioDaJanela, issuesDoCorpo, lerBugs, lerCommits, markdown, principal,
} from './area-quente.mjs';

const pastas = [];
afterEach(() => { while (pastas.length) rmSync(pastas.pop(), { recursive: true, force: true }); });

/** Um repositório com os commits pedidos: `{ arquivos, corpo, diasAtras }`. */
function repositorio(commits) {
  const raiz = mkdtempSync(join(tmpdir(), 'area-quente-'));
  pastas.push(raiz);
  const git = (args, env = {}) => execFileSync('git', args, {
    cwd: raiz, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'],
    env: { ...process.env, GIT_AUTHOR_NAME: 't', GIT_AUTHOR_EMAIL: 't@t', GIT_COMMITTER_NAME: 't', GIT_COMMITTER_EMAIL: 't@t', ...env },
  });
  git(['init', '-q', '-b', 'main']);
  commits.forEach(({ arquivos, corpo = '', diasAtras = 1 }, i) => {
    for (const a of arquivos) {
      mkdirSync(dirname(join(raiz, a)), { recursive: true });
      writeFileSync(join(raiz, a), `commit ${i}\n`);
    }
    git(['add', '-A']);
    const data = new Date(Date.now() - diasAtras * 86_400_000).toISOString();
    git(['commit', '-q', '-m', `commit ${i}`, '-m', corpo || 'sem issue'], { GIT_AUTHOR_DATE: data, GIT_COMMITTER_DATE: data });
  });
  return raiz;
}

/** Um `exec` que passa o `git` adiante e responde o `gh` com as issues de `bugs` (Error = o gh falha). */
function dubleGh(bugs) {
  const chamadas = [];
  const exec = (comando, args, opcoes = {}) => {
    if (comando === 'git') return execFileSync('git', args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], ...opcoes });
    chamadas.push(`${comando} ${args.join(' ')}`);
    if (bugs instanceof Error) throw bugs;
    return bugs.map((n) => `${n}\n`).join('');
  };
  return { exec, chamadas };
}

const JANELA = inicioDaJanela(30);

const CLASSIFIER = 'back/src/main/java/dev/financas/classification/domain/classifier/Classifier.java';
const RULE = 'back/src/main/java/dev/financas/classification/domain/rule/Rule.java';
const RULE_TEST = 'back/src/test/java/dev/financas/classification/domain/rule/RuleTest.java';
const LEDGER = 'back/src/main/java/dev/financas/ledger/application/Livro.java';
const TELA_REGRA = 'front/src/app/rule/rule.ts';

describe('as issues do corpo', () => {
  test('pega Closes, Fixes, Resolves e Refs, em qualquer caixa, sem repetir', () => {
    assert.deepEqual(issuesDoCorpo('Closes #538\nCloses #511\nrefs #537\nFixes #1, #2 e #3\nResolves: #4\nCloses #538'), [538, 511, 537, 1, 2, 3, 4]);
  });
  test('número solto, PR do título e palavra parecida não contam', () => {
    assert.deepEqual(issuesDoCorpo('feat: x (#541)\nVeja #12. O prefixo não refsx #9.'), []);
  });
});

describe('as áreas de um arquivo', () => {
  test('o back conta o contexto e o pacote abaixo da camada; os testes contam igual', () => {
    assert.deepEqual(areasDoArquivo(RULE), ['classification', 'classification/rule']);
    assert.deepEqual(areasDoArquivo(RULE_TEST), ['classification', 'classification/rule']);
    assert.deepEqual(areasDoArquivo('back/src/main/java/dev/financas/classification/domain/Stamp.java'), ['classification']);
    assert.deepEqual(areasDoArquivo('back/src/main/java/dev/financas/ArchitectureTest.java'), []);
    assert.deepEqual(areasDoArquivo(LEDGER), ['ledger']);
  });
  test('o front conta a pasta de primeiro nível de src/app', () => {
    assert.deepEqual(areasDoArquivo(TELA_REGRA), ['front/rule']);
    assert.deepEqual(areasDoArquivo('front/src/app/shared/ui/botao/botao.ts'), ['front/shared']);
    assert.deepEqual(areasDoArquivo('front/src/app/app.ts'), []);
    assert.deepEqual(areasDoArquivo('front/src/app/api/schema.d.ts'), [], 'o api/ é gerado do contrato');
  });
  test('docs, tools, CI e as migrações não são área', () => {
    for (const a of ['docs/dominio.md', 'tools/piloto.mjs', '.github/workflows/ci.yml', 'back/src/main/resources/db/cofre/V1__x.sql', 'back/pom.xml']) {
      assert.deepEqual(areasDoArquivo(a), [], a);
    }
  });
});

describe('a contagem e a sugestão', () => {
  const commits = [
    { issues: [10], arquivos: [RULE, RULE_TEST] },
    { issues: [11], arquivos: [RULE] },
    { issues: [12, 13], arquivos: [CLASSIFIER] },
    { issues: [10], arquivos: [LEDGER] },
    { issues: [], arquivos: [TELA_REGRA] },
    { issues: [14], arquivos: ['docs/dominio.md'] },
  ];

  test('conta issues distintas por área; commit sem issue e arquivo fora de área não contam', () => {
    const porArea = contarPorArea(commits);
    assert.deepEqual(Object.fromEntries([...porArea].map(([a, s]) => [a, [...s].sort()])), {
      classification: [10, 11, 12, 13], 'classification/rule': [10, 11], 'classification/classifier': [12, 13], ledger: [10],
    });
  });

  test('a área com 3 bugs ou mais é quente; a primeira é a de mais bugs', () => {
    const r = avaliar(contarPorArea(commits), new Set([10, 11, 12]));
    assert.equal(r.sugestao, 'classification');
    assert.deepEqual(r.quentes, ['classification']);
    assert.deepEqual(r.linhas[0], { area: 'classification', issues: 4, bugs: 3, lista: [10, 11, 12, 13] });
    assert.match(markdown(r, { dias: 30, ref: 'origin/main' }), /Sugestão: `classification` é quente \(3 bugs na janela, e o limiar é 3\)/);
  });

  test('sem área com 3 bugs, sugere a de mais issues e diz por quê', () => {
    const r = avaliar(contarPorArea(commits), new Set([10]));
    assert.deepEqual(r.quentes, []);
    assert.equal(r.sugestao, 'classification');
    assert.match(r.motivo, /nenhuma área chegou a 3 bugs; é a de mais issues, com 4/);
  });

  test('sem o GitHub, sugere pela contagem e diz que não viu os tipos', () => {
    const r = avaliar(contarPorArea(commits), null);
    assert.equal(r.viuTipos, false);
    assert.equal(r.sugestao, 'classification');
    assert.match(r.motivo, /não vi os tipos/);
    const md = markdown(r, { dias: 30, ref: 'origin/main' });
    assert.match(md, /\| `ledger` \| 1 \| \? \| #10 \|/);
    assert.match(md, /A decisão de a área ser quente é do usuário\./);
  });

  test('sem commit com issue, não sugere nada', () => {
    const r = avaliar(contarPorArea([{ issues: [], arquivos: [RULE] }]), new Set());
    assert.equal(r.sugestao, null);
    assert.match(markdown(r, { dias: 30, ref: 'x' }), /Sugestão: nenhuma/);
  });
});

describe('o Git e o gh', () => {
  test('lê os commits da janela no repositório: o antigo fica de fora', () => {
    const raiz = repositorio([
      { arquivos: [RULE], corpo: 'Closes #1', diasAtras: 60 },
      { arquivos: [RULE, TELA_REGRA], corpo: 'Refs #2' },
      { arquivos: ['docs/x.md'], corpo: 'Closes #3' },
    ]);
    const { commits, cortada } = lerCommits({ ref: 'main', inicio: JANELA, cwd: raiz });
    assert.equal(cortada, false);
    assert.deepEqual(commits.map((c) => c.issues), [[3], [2]]);
    assert.deepEqual(commits[1].arquivos.sort(), [RULE, TELA_REGRA].sort());
  });

  test('o caminho com acento sai sem aspas nem escape', () => {
    const tela = 'front/src/app/transaction/transação.ts';
    const raiz = repositorio([{ arquivos: [tela], corpo: 'Closes #5' }]);
    assert.deepEqual(lerCommits({ ref: 'main', inicio: JANELA, cwd: raiz }).commits[0].arquivos, [tela]);
  });

  test('a ref que não existe ou parece opção dá um erro legível, sem virar opção do git', () => {
    const raiz = repositorio([{ arquivos: [RULE], corpo: 'Closes #1' }]);
    assert.throws(() => lerCommits({ ref: 'nao-existe', inicio: JANELA, cwd: raiz }), (e) => e.amigavel && /não consegui ler o git log de nao-existe/.test(e.message));
    assert.throws(() => lerCommits({ ref: '--output=x', inicio: JANELA, cwd: raiz }), (e) => e.amigavel);
  });

  test('o clone raso avisa só quando a borda dele cai dentro da janela', () => {
    const origem = repositorio([
      { arquivos: [RULE], corpo: 'Closes #1', diasAtras: 50 },
      { arquivos: [RULE], corpo: 'Closes #2', diasAtras: 40 },
      { arquivos: [RULE], corpo: 'Closes #3', diasAtras: 2 },
      { arquivos: [RULE], corpo: 'Closes #4', diasAtras: 1 },
    ]);
    const clone = (profundidade) => {
      const destino = join(origem, '..', `${origem.split('/').pop()}-raso-${profundidade}`);
      pastas.push(destino);
      execFileSync('git', ['clone', '-q', `--depth=${profundidade}`, `file://${origem}`, destino], { stdio: 'ignore' });
      return destino;
    };
    const curto = lerCommits({ ref: 'HEAD', inicio: JANELA, cwd: clone(2) });
    assert.equal(curto.cortada, true, 'a borda (há 2 dias) está dentro dos 30 dias');
    assert.deepEqual(curto.commits.map((c) => c.issues), [[4], [3]]);
    assert.equal(lerCommits({ ref: 'HEAD', inicio: JANELA, cwd: clone(3) }).cortada, false, 'a borda (há 40 dias) está fora');
  });

  test('os bugs vêm de uma consulta só do gh api (REST, sem GraphQL); o gh que falha devolve null', () => {
    const { exec, chamadas } = dubleGh([7, 9]);
    assert.deepEqual([...lerBugs({ exec })], [7, 9]);
    assert.deepEqual(chamadas, ['gh api repos/{owner}/{repo}/issues?state=all&labels=bug&per_page=100 --paginate --jq .[].number']);
    assert.equal(lerBugs({ exec: dubleGh(new Error('HTTP 403')).exec }), null);
  });

  test('de ponta a ponta: a tabela, a sugestão e o --json', () => {
    const raiz = repositorio([
      { arquivos: [RULE], corpo: 'Closes #1' },
      { arquivos: [RULE_TEST], corpo: 'Closes #2' },
      { arquivos: [CLASSIFIER], corpo: 'Fixes #3' },
      { arquivos: [TELA_REGRA], corpo: 'Refs #4' },
    ]);
    const { exec } = dubleGh([1, 2, 3]);
    const saidas = [];
    const avisos = [];
    principal(['--ref', 'main'], { exec, cwd: raiz, escrever: (t) => saidas.push(t), avisar: (t) => avisos.push(t) });
    assert.match(saidas[0], /\| `classification` \| 3 \| 3 \| #1, #2, #3 \|/);
    assert.match(saidas[0], /\| `front\/rule` \| 1 \| 0 \| #4 \|/);
    assert.match(saidas[0], /Sugestão: `classification` é quente/);
    assert.deepEqual(avisos, []);

    principal(['--ref', 'main', '--sem-github', '--json'], { exec, cwd: raiz, escrever: (t) => saidas.push(t), avisar: (t) => avisos.push(t) });
    const json = JSON.parse(saidas[1]);
    assert.equal(json.viuTipos, false);
    assert.equal(json.sugestao, 'classification');
    assert.equal(json.linhas.find((l) => l.area === 'classification/rule').issues, 2);
  });

  test('o gh que falha vira aviso, e a sugestão segue pela contagem', () => {
    const raiz = repositorio([{ arquivos: [RULE], corpo: 'Closes #1' }]);
    const avisos = [];
    const saidas = [];
    principal(['--ref', 'main'], { exec: dubleGh(new Error('403')).exec, cwd: raiz, escrever: (t) => saidas.push(t), avisar: (t) => avisos.push(t) });
    assert.match(avisos[0], /o gh api falhou/);
    assert.match(saidas[0], /não vi os tipos/);
  });
});

describe('os argumentos', () => {
  test('padrões, --dias, --ref, --sem-github e --json', () => {
    assert.deepEqual(argumentos([]), { dias: 30, ref: 'origin/main', github: true, json: false });
    assert.deepEqual(argumentos(['--dias', '7', '--ref', 'x', '--sem-github', '--json']), { dias: 7, ref: 'x', github: false, json: true });
  });
  test('recusa dias inválidos e argumento desconhecido', () => {
    assert.throws(() => argumentos(['--dias', '0']), /--dias/);
    assert.throws(() => argumentos(['--dias', 'x']), /--dias/);
    assert.throws(() => argumentos(['--outro']), /argumento desconhecido/);
  });
});
