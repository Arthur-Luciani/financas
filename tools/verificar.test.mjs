// Testes do verificador: node --test tools/
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, test } from 'node:test';
import {
  ancora, issuesDoCorpo, lerCabecalho, lerGhPrCreate, verificarAdrs, verificarConflitos, verificarHeuristicas, verificarLinks, verificarMigracoes,
  verificarPr, verificarRaizDocs, verificarRepositorio, verificarVersoesDosWorkflows,
} from './verificar.mjs';

const pastas = [];
afterEach(() => { while (pastas.length) rmSync(pastas.pop(), { recursive: true, force: true }); });

/** Um repositório de mentira: { 'caminho': 'conteúdo' }. */
function repo(arquivos) {
  const raiz = mkdtempSync(join(tmpdir(), 'verificar-'));
  pastas.push(raiz);
  for (const [caminho, conteudo] of Object.entries(arquivos)) {
    mkdirSync(dirname(join(raiz, caminho)), { recursive: true });
    writeFileSync(join(raiz, caminho), conteudo);
  }
  return raiz;
}

const regras = (achados) => achados.map((a) => a.regra);

describe('cabeçalho YAML', () => {
  test('lê inteiros, textos e listas', () => {
    const { dados } = lerCabecalho('---\nfase: I3\nissue: 26\ndepende: [I1, I2]\nstatus: nao-iniciada  # comentário\n---\n\n# T');
    assert.deepEqual(dados, { fase: 'I3', issue: 26, depende: ['I1', 'I2'], status: 'nao-iniciada' });
  });

  test('sem cabeçalho devolve null', () => {
    assert.equal(lerCabecalho('# Título\n'), null);
  });
});

describe('âncoras no jeito do GitHub', () => {
  test('acento fica, pontuação sai, espaço vira hífen', () => {
    assert.equal(ancora('Relação com os outros planos'), 'relação-com-os-outros-planos');
    assert.equal(ancora('1. Sempre uma issue'), '1-sempre-uma-issue');
    assert.equal(ancora('O `Cofre` (v1): fim'), 'o-cofre-v1-fim');
  });
});

describe('heurísticas', () => {
  const classe = '/** Faz isso.\n *\n * <p>\n * Heurística: adivinha (docs/heuristicas.md).\n */\npublic final class Adivinha {}\n';
  const caminho = 'back/src/main/java/dev/Adivinha.java';

  test('a classe que se diz heurística precisa estar no mapa', () => {
    assert.deepEqual(regras(verificarHeuristicas(repo({ [caminho]: classe, 'docs/heuristicas.md': '| `Outra` |' }))), ['heuristicas']);
    assert.deepEqual(verificarHeuristicas(repo({ [caminho]: classe, 'docs/heuristicas.md': '| `Adivinha.pega` |' })), []);
  });

  test('sem o mapa, o aviso aponta a classe; classe sem a marca não conta', () => {
    assert.deepEqual(regras(verificarHeuristicas(repo({ [caminho]: classe }))), ['heuristicas']);
    assert.deepEqual(verificarHeuristicas(repo({ [caminho]: 'public final class Adivinha {}\n' })), []);
  });
});

describe('raiz de docs/', () => {
  test('aceita só o previsto', () => {
    const raiz = repo({ 'docs/README.md': '', 'docs/dominio.md': '', 'docs/plan/a.md': '' });
    assert.deepEqual(verificarRaizDocs(raiz), []);
  });

  test('acusa arquivo solto', () => {
    const raiz = repo({ 'docs/README.md': '', 'docs/rascunho.md': '' });
    assert.deepEqual(regras(verificarRaizDocs(raiz)), ['docs/raiz']);
  });
});

describe('marcadores de conflito', () => {
  test('acusa os marcadores esquecidos, com a linha', () => {
    const raiz = repo({ 'docs/dominio.md': 'a\n<<<<<<< HEAD\nb\n=======\nc\n>>>>>>> origin/main\n' });
    const achados = verificarConflitos(raiz);
    assert.deepEqual(regras(achados), ['conflito', 'conflito']);
    assert.deepEqual(achados.map((a) => a.linha), [2, 6]);
  });

  test('ignora bloco de código, sublinhado de título e texto comum', () => {
    const raiz = repo({ 'a.md': 'Título\n=======\n\n```\n<<<<<<< HEAD\n>>>>>>> x\n```\n\na <<<<<<< b\n' });
    assert.deepEqual(verificarConflitos(raiz), []);
  });
});

describe('links internos', () => {
  test('link e âncora que existem passam; código é ignorado', () => {
    const raiz = repo({
      'a.md': '[b](docs/b.md#segunda-parte) [site](https://x.y) `[falso](nao.md)`\n```\n[falso](nao.md)\n```\n[topo](#título)\n\n# Título\n',
      'docs/b.md': '# B\n\n## Segunda parte\n',
    });
    assert.deepEqual(verificarLinks(raiz), []);
  });

  test('acusa arquivo e âncora que não existem', () => {
    const raiz = repo({ 'a.md': '[x](falta.md)\n[y](b.md#nao-tem)\n', 'b.md': '# B\n' });
    const achados = verificarLinks(raiz);
    assert.deepEqual(achados.map((a) => [a.regra, a.linha]), [['links', 1], ['links', 2]]);
  });

  test('um "%" malformado no link não derruba o verificador', () => {
    const raiz = repo({ 'a.md': '[x](notas%.md)\n[y](a.md#50%)\n' });
    assert.deepEqual(regras(verificarLinks(raiz)), ['links', 'links']);
  });

  test('ignora node_modules e target', () => {
    const raiz = repo({ 'node_modules/x/README.md': '[x](falta.md)', 'back/target/a.md': '[x](falta.md)' });
    assert.deepEqual(verificarLinks(raiz), []);
  });
});

describe('ADRs', () => {
  const adr = (status, por) => `---\nstatus: ${status}\n${por ? `substituido-por: [${por}]\n` : ''}---\n\n# ADR\n`;
  const indiceAdr = (linhas) => `| ADR | Decisão | Status |\n|---|---|---|\n${linhas.join('\n')}\n`;

  test('numeração, status e índice certos passam', () => {
    const raiz = repo({
      'docs/adr/0001-a.md': adr('substituido', 2),
      'docs/adr/0002-b.md': adr('aceito'),
      'docs/adr/README.md': indiceAdr(['| [0001](0001-a.md) | A | Substituído por ADR-0002 |', '| [0002](0002-b.md) | B | Aceito |']),
    });
    assert.deepEqual(verificarAdrs(raiz), []);
  });

  test('acusa buraco na numeração, status inválido, substituição sem destino e índice faltando', () => {
    const raiz = repo({
      'docs/adr/0001-a.md': adr('substituido'),
      'docs/adr/0003-c.md': adr('talvez'),
      'docs/adr/README.md': indiceAdr(['| [0001](0001-a.md) | A | Aceito |']),
    });
    assert.deepEqual(regras(verificarAdrs(raiz)).sort(),
      ['adr/cabecalho', 'adr/indice', 'adr/indice', 'adr/numeracao', 'adr/substituido'].sort());
  });

  test('buraco e repetição na numeração geram um achado cada, sem acusar os ADRs seguintes', () => {
    const linhas = [];
    const arquivos = {};
    for (const n of [1, 2, 4, 5, 5, 6]) {
      const nome = `000${n}-${Object.keys(arquivos).length}.md`;
      arquivos[`docs/adr/${nome}`] = adr('aceito');
      linhas.push(`| [000${n}](${nome}) | X | Aceito |`);
    }
    arquivos['docs/adr/README.md'] = indiceAdr(linhas);
    const achados = verificarAdrs(repo(arquivos));
    assert.deepEqual(regras(achados), ['adr/numeracao', 'adr/numeracao']);
    assert.match(achados.map((a) => a.mensagem).join(' '), /0005.*0003|0003.*0005/s);
  });

  test('substituido-por só com status substituído, e para ADR que existe', () => {
    const raiz = repo({
      'docs/adr/0001-a.md': adr('aceito', 2),
      'docs/adr/0002-b.md': adr('substituido-em-parte', 9),
      'docs/adr/README.md': indiceAdr(['| [0001](0001-a.md) | A | Aceito |', '| [0002](0002-b.md) | B | Substituído em parte por ADR-0009 |']),
    });
    assert.deepEqual(regras(verificarAdrs(raiz)), ['adr/substituido', 'adr/substituido']);
  });
});

describe('PR', () => {
  const ok = { titulo: 'fix: conta padrão', corpo: 'Closes #33\n\nTexto.', branch: 'fix/33-conta-padrao' };

  test('PR em ordem passa', () => {
    assert.deepEqual(verificarPr(ok), []);
    assert.deepEqual(verificarPr({ ...ok, corpo: 'Refs #46', branch: 'claude/sessao' }), []);
  });

  test('acusa título, issue e branch', () => {
    assert.deepEqual(regras(verificarPr({ titulo: 'Arruma coisa', corpo: 'Sem issue', branch: 'minha-branch' })),
      ['pr/titulo', 'pr/issue', 'pr/branch']);
  });

  test('a issue dentro de comentário do template não conta', () => {
    assert.deepEqual(regras(verificarPr({ ...ok, corpo: 'Closes #\n\n<!-- Refs #N, Closes #12 -->' })), ['pr/issue']);
  });

  test('escopo com acento é Conventional Commits', () => {
    assert.deepEqual(verificarPr({ ...ok, titulo: 'feat(instalação): bandeja' }), []);
  });

  test('no CI o título fica com o job pr-title', () => {
    assert.deepEqual(verificarPr({ ...ok, titulo: 'qualquer coisa' }, { conferirTitulo: false }), []);
  });

  test('o PR do release-please fica isento', () => {
    assert.deepEqual(verificarPr({ titulo: 'chore(main): release 1.1.0', corpo: '', branch: 'release-please--branches--main' }), []);
  });

  test('o PR do Dependabot fica isento', () => {
    assert.deepEqual(verificarPr({ titulo: 'chore(deps): Bump x from 1 to 2', corpo: '', branch: 'dependabot/npm_and_yarn/front/x-2' }), []);
  });

  test('palavras de fechamento do GitHub e referência entre repositórios', () => {
    assert.deepEqual(issuesDoCorpo('Fixes #1, resolves #2\nCloses Arthur-Luciani/financas#3\nrefs #4'), [1, 2, 3, 4]);
  });
});

describe('gh pr create na linha do Bash', () => {
  const corpo = 'Closes #37\n\n## O que muda\nO "ver todos" (com parênteses) e `crases`; $HOME fica literal.\n';
  const heredoc = `"$(cat <<'EOF'\n${corpo}EOF\n)"`;

  test('fora do gh pr create, nada', () => {
    assert.equal(lerGhPrCreate('git push -u origin feat/x'), null);
    assert.equal(lerGhPrCreate('gh pr view 12'), null);
  });

  test('título e corpo entre aspas', () => {
    assert.deepEqual(lerGhPrCreate(`gh pr create --title "fix: conta" --body 'Closes #3'`),
      { titulo: 'fix: conta', corpo: 'Closes #3', branch: null });
  });

  test('o jeito das sessões: depois de cd e git push, título com aspas escapadas e corpo num heredoc', () => {
    const comando = `cd /c/git/financas && git push -q -u origin feat/x 2>&1 | grep -v "^remote:"; ` +
      `gh pr create --title "feat: \\"A fazer\\" mostra só 3" --body ${heredoc}`;
    assert.deepEqual(lerGhPrCreate(comando), { titulo: 'feat: "A fazer" mostra só 3', corpo, branch: null });
  });

  test('--title=, -t, -H e -b', () => {
    assert.deepEqual(lerGhPrCreate(`gh pr create --title='chore: x' -H chore/x -b "Refs #9"`),
      { titulo: 'chore: x', corpo: 'Refs #9', branch: 'chore/x' });
    assert.deepEqual(lerGhPrCreate(`gh pr create -t "docs: y" -b x`).titulo, 'docs: y');
  });

  test('corpo de --body-file - (heredoc da própria linha) e --fill ficam sem conferir', () => {
    assert.deepEqual(lerGhPrCreate(`gh pr create --title "fix: z" --body-file - <<'EOF'\nsem issue\nEOF`),
      { titulo: 'fix: z', corpo: null, branch: null });
    assert.deepEqual(lerGhPrCreate('gh pr create --fill'), { titulo: null, corpo: null, branch: null });
  });

  test('--body-file com arquivo é lido; variável no título deixa o título sem conferir', () => {
    const lido = lerGhPrCreate('gh pr create --title "$TITULO" --body-file pr.md', { lerArquivo: (c) => (c === 'pr.md' ? 'Closes #5' : null) });
    assert.deepEqual(lido, { titulo: null, corpo: 'Closes #5', branch: null });
  });
});

describe('migrações Flyway publicadas', () => {
  const git = (raiz, ...args) => execFileSync('git', args, { cwd: raiz, stdio: 'pipe' });

  function repoGit() {
    const raiz = repo({ 'back/src/main/resources/db/cofre/V1__a.sql': 'create table a (x int);\n' });
    git(raiz, 'init', '-q', '-b', 'main');
    git(raiz, '-c', 'user.email=t@t', '-c', 'user.name=t', 'commit', '-q', '--allow-empty', '-m', 'vazio');
    git(raiz, 'add', '.');
    git(raiz, '-c', 'user.email=t@t', '-c', 'user.name=t', 'commit', '-q', '-m', 'v1');
    git(raiz, 'checkout', '-q', '-b', 'tarefa');
    return raiz;
  }
  const commit = (raiz) => { git(raiz, 'add', '-A'); git(raiz, '-c', 'user.email=t@t', '-c', 'user.name=t', 'commit', '-q', '-m', 'mudança'); };

  test('migração nova passa', () => {
    const raiz = repoGit();
    writeFileSync(join(raiz, 'back/src/main/resources/db/cofre/V2__b.sql'), 'create table b (x int);\n');
    commit(raiz);
    assert.deepEqual(verificarMigracoes(raiz, 'main'), []);
  });

  test('migração publicada editada é acusada', () => {
    const raiz = repoGit();
    writeFileSync(join(raiz, 'back/src/main/resources/db/cofre/V1__a.sql'), 'create table a (x int, y int);\n');
    commit(raiz);
    const achados = verificarMigracoes(raiz, 'main');
    assert.deepEqual(regras(achados), ['migracoes']);
    assert.match(achados[0].mensagem, /editada/);
  });

  test('sem a base, vira aviso e não erro', () => {
    const raiz = repoGit();
    const [a] = verificarMigracoes(raiz, 'origin/nao-existe');
    assert.equal(a.aviso, true);
  });
});

describe('versões dos workflows', () => {
  const pom = '<project>\n  <properties>\n    <java.version>25</java.version>\n  </properties>\n  <nodeVersion>v22.23.4</nodeVersion>\n</project>\n';

  test('as versões do pom passam', () => {
    const raiz = repo({
      'back/pom.xml': pom,
      '.github/workflows/ci.yml': 'steps:\n  - with:\n      java-version: 25\n      node-version: 22.23.4\n',
      '.github/workflows/outro.yaml': 'steps:\n  - with:\n      node-version: "22.23.4"\n      java-version: ${{ matrix.java }}\n',
    });
    assert.deepEqual(verificarVersoesDosWorkflows(raiz), []);
  });

  test('versão diferente da do pom é acusada, com a linha', () => {
    const raiz = repo({
      'back/pom.xml': pom,
      '.github/workflows/ci.yml': 'steps:\n  - with:\n      java-version: 21\n      node-version: 22\n',
    });
    const achados = verificarVersoesDosWorkflows(raiz);
    assert.deepEqual(achados.map((a) => [a.regra, a.linha]), [['versoes', 3], ['versoes', 4]]);
    assert.match(achados[1].mensagem, /pede 22\.23\.4/);
  });

  test('sem pom ou sem workflows, nada a conferir', () => {
    assert.deepEqual(verificarVersoesDosWorkflows(repo({ '.github/workflows/ci.yml': 'node-version: 18\n' })), []);
    assert.deepEqual(verificarVersoesDosWorkflows(repo({ 'back/pom.xml': pom })), []);
  });
});

describe('linha de comando e hook', () => {
  const script = fileURLToPath(new URL('./verificar.mjs', import.meta.url));
  const rodar = (caminho, entrada, ...args) => execFileSync(process.execPath, [caminho, ...args], { input: entrada, encoding: 'utf8' });

  test('o hook não faz nada fora de git push e gh pr create', () => {
    assert.equal(rodar(script, JSON.stringify({ tool_name: 'Bash', tool_input: { command: 'ls' } }), '--hook', '--avisar'), '');
  });

  test('o hook avisa (sem negar) com --avisar e nega sem ele', () => {
    const pr = JSON.stringify({ tool_name: 'mcp__github__create_pull_request', tool_input: { title: 'Arruma', body: '', head: 'x' } });
    const aviso = JSON.parse(rodar(script, pr, '--hook', '--avisar')).hookSpecificOutput;
    assert.equal(aviso.permissionDecision, undefined);
    assert.match(aviso.additionalContext, /pr\/titulo/);
    assert.equal(JSON.parse(rodar(script, pr, '--hook')).hookSpecificOutput.permissionDecision, 'deny');
  });

  test('o hook nega o gh pr create com título fora do padrão, com o motivo', () => {
    const bash = (command) => JSON.stringify({ tool_name: 'Bash', tool_input: { command } });
    const negado = JSON.parse(rodar(script, bash(`gh pr create --title "Arruma coisa" --body "Closes #1" --head fix/x`), '--hook'));
    assert.equal(negado.hookSpecificOutput.permissionDecision, 'deny');
    assert.match(negado.hookSpecificOutput.permissionDecisionReason, /pr\/titulo/);
    assert.doesNotMatch(negado.hookSpecificOutput.permissionDecisionReason, /pr\/issue|pr\/branch/);
  });

  test('o hook deixa passar o gh pr create em ordem, com o corpo num heredoc ou sem dar para ler', () => {
    const bash = (command) => JSON.stringify({ tool_name: 'Bash', tool_input: { command } });
    const corpo = `"$(cat <<'EOF'\nCloses #59\n\nTexto com "aspas".\nEOF\n)"`;
    assert.equal(rodar(script, bash(`gh pr create --title "chore: hook" --head chore/x --body ${corpo}`), '--hook'), '');
    assert.equal(rodar(script, bash(`gh pr create --title "chore: hook" --head chore/x --body-file - <<'EOF'\nx\nEOF`), '--hook'), '');
  });

  test('roda também chamado por um caminho com link simbólico', (t) => {
    const pasta = repo({});
    const link = join(pasta, 'verificar.mjs');
    try {
      symlinkSync(script, link);
    } catch (e) {
      // o Windows só cria link simbólico como administrador ou no modo de desenvolvedor
      if (e.code === 'EPERM') return t.skip('sem permissão para criar link simbólico');
      throw e;
    }
    const pr = JSON.stringify({ tool_name: 'mcp__github__create_pull_request', tool_input: { title: 'Arruma', body: '', head: 'x' } });
    assert.match(rodar(link, pr, '--hook', '--avisar'), /pr\/titulo/);
  });
});

describe('o repositório de verdade', () => {
  test('está em ordem', () => {
    const raiz = join(dirname(fileURLToPath(import.meta.url)), '..');
    assert.deepEqual(verificarRepositorio(raiz), []);
  });
});
