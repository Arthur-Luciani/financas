// Testes do verificador: node --test tools/
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterEach, describe, test } from 'node:test';
import {
  ancora, issuesDoCorpo, lerCabecalho, lerContratos, lerGhPrCreate, verificarAdrs, verificarConflitos, verificarContratos, verificarHeuristicas,
  verificarLinks, verificarMermaid, verificarMigracoes, verificarPr, verificarRaizDocs, verificarRepositorio, verificarCatalogoDoFront, verificarTokensDoFront, verificarVersoesDosWorkflows,
  lerFormulario, verificarFormularios,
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

describe('tokens do front (#397)', () => {
  test('tamanho de letra e canto em px, rem ou em, no CSS ou no styles do componente, são apontados', () => {
    const achados = verificarTokensDoFront(repo({
      'front/src/app/a/tela.css': '.x {\n  font-size: 13px;\n  border-radius: var(--radius) 4px;\n}\n',
      'front/src/app/a/peca.ts': 'styles: `:host { font-size: 1.1rem; border-top-left-radius: 2px; }`',
      'front/src/styles/base.css': 'h1 { font-size: 2em; }',
    }));
    assert.deepEqual(achados.map((a) => `${a.arquivo}:${a.linha}`).sort(), [
      'front/src/app/a/peca.ts:1', 'front/src/app/a/tela.css:2', 'front/src/app/a/tela.css:3', 'front/src/styles/base.css:1',
    ]);
    assert.equal(achados.length, 4);
    assert.ok(achados.every((a) => a.regra === 'front/tokens'));
  });

  test('tokens, 0, porcentagem, tamanho fluido, tokens.css e testes passam', () => {
    assert.deepEqual(verificarTokensDoFront(repo({
      'front/src/app/a/tela.css': '.x { font-size: var(--text-sm); border-radius: 50%; }\n.y { border-radius: 0; font-size: inherit; }\n.z { font-size: min(68px, 13cqi); }\n',
      'front/src/app/a/tela.spec.ts': "el.style.fontSize = 'font-size: 13px';",
      'front/src/styles/tokens.css': ':root { --text-sm: 13px; --radius: 3px; }',
    })), []);
  });
});

describe('catálogo do front (#475)', () => {
  const UI = 'front/src/app/shared/ui';
  const componente = (seletor) => `@Component({\n  selector: '${seletor}',\n  template: '',\n})\nexport class X {}\n`;

  test('componente de shared/ui/ fora do catálogo é apontado', () => {
    const achados = verificarCatalogoDoFront(repo({
      [`${UI}/chips.ts`]: componente('app-chips'),
      [`${UI}/picker.ts`]: componente('app-picker'),
      [`${UI}/lista.ts`]: "@Component({\n  selector: `app-lista, [appLista]`,\n})\nexport class Lista {}\n",
      [`${UI}/components-page.ts`]: componente('app-components-page'),
      [`${UI}/components-page.html`]: '<section><app-chips [options]="x" /></section>\n',
    }));
    assert.deepEqual(achados.map((a) => `${a.regra} ${a.arquivo}:${a.linha}`), [
      'front/catalogo front/src/app/shared/ui/lista.ts:2', 'front/catalogo front/src/app/shared/ui/picker.ts:2',
    ]);
    assert.match(achados[1].mensagem, /app-picker.*components-page\.html/);
  });

  test('o que está no catálogo, os testes, a própria página e o que não é componente passam', () => {
    assert.deepEqual(verificarCatalogoDoFront(repo({
      [`${UI}/tag.ts`]: componente('app-tag'),
      [`${UI}/tag.spec.ts`]: componente('app-de-teste'),
      [`${UI}/tip.ts`]: 'export function tipWidth(v: number) { return v; }\n',
      [`${UI}/components-page.ts`]: componente('app-components-page'),
      [`${UI}/components-page.html`]: '<app-tag tone="ok">a</app-tag>\n',
    })), []);
  });

  test('sem o front, nada a conferir', () => {
    assert.deepEqual(verificarCatalogoDoFront(repo({ 'docs/README.md': '' })), []);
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

describe('mermaid', () => {
  test('acusa ";" numa mensagem de sequenceDiagram, com a linha', () => {
    const raiz = repo({ 'docs/dominio.md': 'x\n```mermaid\nsequenceDiagram\n    A->>B: um; dois\n    B-->>A: ok\n```\n' });
    const achados = verificarMermaid(raiz);
    assert.deepEqual(regras(achados), ['mermaid']);
    assert.deepEqual(achados.map((a) => a.linha), [4]);
  });
  test('não acusa ";" em flowchart, fora do mermaid nem em mensagem sem ";"', () => {
    const raiz = repo({ 'docs/dominio.md': '```mermaid\nflowchart LR\n    A["a; b"] --> B\n```\n\ntexto; solto\n\n```mermaid\nsequenceDiagram\n    A->>B: um, dois\n```\n' });
    assert.deepEqual(verificarMermaid(raiz), []);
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

  test('branch da nuvem (ccr-…) segue reprovando: a sessão cria a do tipo (#318)', () => {
    assert.deepEqual(regras(verificarPr({ ...ok, branch: 'ccr-5abfd7ba-opc1sw' })), ['pr/branch']);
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

describe('PR da entrega (Piloto)', () => {
  const etapa = { titulo: 'feat(regras): etapa 4', corpo: 'Refs #293\n\nHandoff.', branch: 'feat/293-sempre-para', base: 'entrega/293-regras' };
  const final = { titulo: 'feat(regras): regras por especificidade', corpo: 'Closes #293\n\nResumo.', branch: 'entrega/293-regras', base: 'main' };

  test('a branch entrega/<N>-<nome> tem prefixo válido', () => {
    assert.deepEqual(verificarPr({ ...final, base: undefined }), []);
  });

  test('PR de etapa (base entrega/*) cita a issue com Refs; Closes é achado', () => {
    assert.deepEqual(verificarPr(etapa), []);
    for (const palavra of ['Closes', 'Fixes', 'Resolves']) {
      const achados = verificarPr({ ...etapa, corpo: `${palavra} #293` });
      assert.deepEqual(regras(achados), ['pr/issue']);
      assert.match(achados[0].mensagem, /Refs/);
    }
  });

  test('PR final (head entrega/<N>-…) leva Closes #N, com o mesmo N da branch', () => {
    assert.deepEqual(verificarPr(final), []);
    assert.deepEqual(regras(verificarPr({ ...final, corpo: 'Refs #293' })), ['pr/issue']);
    assert.deepEqual(regras(verificarPr({ ...final, corpo: 'Closes #294' })), ['pr/issue']);
  });

  test('sem base informada (hook do gh pr create sem --base) as duas regras não se aplicam', () => {
    assert.deepEqual(verificarPr({ ...etapa, base: undefined, corpo: 'Closes #293' }), []);
    assert.deepEqual(verificarPr({ ...final, base: undefined, corpo: 'Refs #293' }), []);
    assert.deepEqual(verificarPr({ ...final, base: '', corpo: 'Refs #293' }), []);
  });

  test('corpo que não dá para ler fica para o CI', () => {
    assert.deepEqual(verificarPr({ ...final, corpo: '' }, { conferirCorpo: false }), []);
    assert.deepEqual(verificarPr({ ...etapa, corpo: 'Closes #293' }, { conferirCorpo: false }), []);
  });

  test('base comum com Closes continua valendo (o PR da issue pequena vai para a main)', () => {
    assert.deepEqual(verificarPr({ titulo: 'fix: x', corpo: 'Closes #5', branch: 'fix/5-x', base: 'main' }), []);
  });

  test('o hook nega Closes no PR de etapa e passa o Refs', () => {
    const script = fileURLToPath(new URL('./verificar.mjs', import.meta.url));
    const bash = (command) => JSON.stringify({ tool_name: 'Bash', tool_input: { command } });
    const rodar = (entrada, ...args) => execFileSync(process.execPath, [script, ...args], { input: entrada, encoding: 'utf8' });
    const negado = JSON.parse(rodar(bash(`gh pr create --title "feat: x" --head feat/293-x --base entrega/293-regras --body "Closes #293"`), '--hook'));
    assert.equal(negado.hookSpecificOutput.permissionDecision, 'deny');
    assert.match(negado.hookSpecificOutput.permissionDecisionReason, /pr\/issue/);
    assert.equal(rodar(bash(`gh pr create --title "feat: x" --head feat/293-x --base entrega/293-regras --body "Refs #293"`), '--hook'), '');
    const mcp = JSON.stringify({ tool_name: 'mcp__github__create_pull_request', tool_input: { title: 'feat: x', body: 'Closes #293', head: 'feat/293-x', base: 'entrega/293-regras' } });
    assert.match(rodar(mcp, '--hook'), /pr\/issue/);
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
      { titulo: 'fix: conta', corpo: 'Closes #3', branch: null, base: null });
  });

  test('o jeito das sessões: depois de cd e git push, título com aspas escapadas e corpo num heredoc', () => {
    const comando = `cd /c/git/financas && git push -q -u origin feat/x 2>&1 | grep -v "^remote:"; ` +
      `gh pr create --title "feat: \\"A fazer\\" mostra só 3" --body ${heredoc}`;
    assert.deepEqual(lerGhPrCreate(comando), { titulo: 'feat: "A fazer" mostra só 3', corpo, branch: null, base: null });
  });

  test('--title=, -t, -H e -b', () => {
    assert.deepEqual(lerGhPrCreate(`gh pr create --title='chore: x' -H chore/x -b "Refs #9"`),
      { titulo: 'chore: x', corpo: 'Refs #9', branch: 'chore/x', base: null });
    assert.deepEqual(lerGhPrCreate(`gh pr create -t "docs: y" -b x`).titulo, 'docs: y');
  });

  test('corpo de --body-file - (heredoc da própria linha) e --fill ficam sem conferir', () => {
    assert.deepEqual(lerGhPrCreate(`gh pr create --title "fix: z" --body-file - <<'EOF'\nsem issue\nEOF`),
      { titulo: 'fix: z', corpo: null, branch: null, base: null });
    assert.deepEqual(lerGhPrCreate('gh pr create --fill'), { titulo: null, corpo: null, branch: null, base: null });
  });

  test('--base, --base= e -B dizem para onde vai o PR', () => {
    assert.equal(lerGhPrCreate('gh pr create --title "feat: x" --base entrega/293-regras').base, 'entrega/293-regras');
    assert.equal(lerGhPrCreate('gh pr create --base=main --title "fix: y"').base, 'main');
    assert.equal(lerGhPrCreate('gh pr create -B main -t "fix: y"').base, 'main');
    assert.equal(lerGhPrCreate('gh pr create --base "$BASE" -t "fix: y"').base, null);
  });

  test('--body-file com arquivo é lido; variável no título deixa o título sem conferir', () => {
    const lido = lerGhPrCreate('gh pr create --title "$TITULO" --body-file pr.md', { lerArquivo: (c) => (c === 'pr.md' ? 'Closes #5' : null) });
    assert.deepEqual(lido, { titulo: null, corpo: 'Closes #5', branch: null, base: null });
  });
});

describe('planos de contrato', () => {
  const secao = (k, { revisar = '**Revisar:** sim — motivo', parar = '—', pronto = 'Testes verdes.', extra = '' } = {}) => [
    `## ${k}. Etapa ${k}`, '', revisar, '', '### Objetivo', 'Algo.', '',
    ...(parar === null ? [] : ['### Parar se', parar, '']),
    ...(pronto === null ? [] : ['### Pronto quando', pronto, '']),
    extra, '### Handoff', '',
  ].join('\n');
  const plano = (...secoes) => `# Plano\n\nIssue: [#299](https://github.com/x/y/issues/299). Resto.\n\n## Como usar\n\nTexto.\n\n${secoes.join('\n')}`;
  const verificar = (arquivos) => verificarContratos(repo(arquivos));

  describe('lerContratos', () => {
    test('lê issue, etapas, revisar, parar se, pronto quando e as seções de cada etapa', () => {
      const lido = lerContratos(plano(secao(1), secao(2, { revisar: '**Revisar:** não', extra: '### Extra\nTexto.\n\n' })));
      assert.equal(lido.ehContrato, true);
      assert.equal(lido.issue, 299);
      assert.equal(lido.linhaIssue, 3);
      assert.deepEqual(lido.etapas.map((e) => [e.numero, e.revisar, e.parar.presente, e.pronto.presente]),
        [[1, 'sim', true, true], [2, 'não', true, true]]);
      assert.deepEqual(lido.etapas[0].secoes.map((s) => s.nome), ['Objetivo', 'Parar se', 'Pronto quando', 'Handoff']);
      assert.deepEqual(lido.etapas[1].secoes.map((s) => s.nome), ['Objetivo', 'Parar se', 'Pronto quando', 'Extra', 'Handoff']);
      assert.equal(lido.etapas[1].secoes[3].linha, 38);
      assert.equal(lido.etapas[0].parar.texto, '—');
      assert.equal(lido.etapas[0].pronto.texto, 'Testes verdes.');
      assert.equal(lido.etapas[0].linha, 9);
    });

    test('bloco de código não conta: nem como Revisar, nem como seção', () => {
      const modelo = '# Processo\n\n```markdown\n## 3. Etapa\n\n**Revisar:** não\n\n### Parar se\n```\n';
      const lido = lerContratos(modelo);
      assert.equal(lido.ehContrato, false);
      assert.deepEqual(lido.etapas, []);
    });

    test('seção termina no próximo ## de qualquer tipo; título sem número não é etapa', () => {
      const lido = lerContratos(plano(secao(1)) + '\n## Vocabulário fixo\n\n### Parar se\nnão é da etapa 1\n');
      assert.equal(lido.etapas.length, 1);
      assert.equal(lido.etapas[0].parar.texto, '—');
    });

    test('revisar com outro valor ou fora do lugar fica null', () => {
      const lido = lerContratos(plano(secao(1, { revisar: '**Revisar:** talvez' }), '## 2. Sem\n\nTexto antes.\n\n**Revisar:** sim\n'));
      assert.deepEqual(lido.etapas.map((e) => e.revisar), [null, null]);
    });

    test('o plano deste repositório é lido por inteiro: issue, etapas em sequência e o campo Revisar em todas', () => {
      const raiz = join(dirname(fileURLToPath(import.meta.url)), '..');
      const lido = lerContratos(readFileSync(join(raiz, 'docs/plan/fluxo-autonomo.md'), 'utf8').replace(/\r\n/g, '\n'));
      assert.equal(lido.issue, 299);
      assert.ok(lido.etapas.length > 0);
      assert.deepEqual(lido.etapas.map((e) => e.numero), lido.etapas.map((_, i) => i + 1));
      assert.ok(lido.etapas.every((e) => e.revisar !== null && e.parar.presente && e.pronto.presente));
    });
  });

  describe('verificarContratos', () => {
    test('plano de contrato em ordem passa', () => {
      assert.deepEqual(verificar({ 'docs/plan/exemplo.md': plano(secao(1), secao(2, { revisar: '**Revisar:** não' })) }), []);
    });

    test('plano sem **Revisar:** (os antigos) e o processo.md com o modelo em bloco de código não geram achado', () => {
      assert.deepEqual(verificar({
        'docs/plan/revisao.md': '# Revisão\n\n## 1. Primeira\n\nTexto.\n\n## 1. Repetida\n',
        'docs/plan/processo.md': '# Processo\n\n```markdown\n## 3. Etapa\n\n**Revisar:** não — por quê\n```\n\n**Revisar:** sim\n',
        'docs/plan/README.md': '**Revisar:** sim\n',
        'docs/plan/prompt-de-sessao.md': '**Revisar:** sim\n',
      }), []);
    });

    test('só a raiz de docs/plan/ é lida, não as pastas antigas', () => {
      assert.deepEqual(verificar({ 'docs/plan/antigo/fase.md': '# Fase\n\n**Revisar:** sim\n\n## 1. Sem nada\n' }), []);
    });

    test('plano sem Issue: [#N]( antes da primeira ## é acusado', () => {
      const semIssue = plano(secao(1)).replace('Issue: [#299](https://github.com/x/y/issues/299). Resto.', 'Texto sem a linha.');
      const achados = verificar({ 'docs/plan/exemplo.md': semIssue });
      assert.deepEqual(regras(achados), ['plano/contrato']);
      assert.match(achados[0].mensagem, /Issue:/);
      assert.equal(achados[0].arquivo, 'docs/plan/exemplo.md');
    });

    test('a linha Issue: precisa ser a primeira não vazia depois do título', () => {
      const depois = plano(secao(1)).replace('Issue: [#299]', 'Antes.\n\nIssue: [#299]');
      assert.deepEqual(regras(verificar({ 'docs/plan/exemplo.md': depois })), ['plano/contrato']);
    });

    test('seção sem Revisar na primeira linha é acusada, com a linha da seção', () => {
      const achados = verificar({ 'docs/plan/exemplo.md': plano(secao(1, { revisar: '**Revisar:** talvez' }), secao(2, { revisar: 'Sem o campo.' })) });
      assert.deepEqual(regras(achados), ['plano/contrato', 'plano/contrato']);
      assert.deepEqual(achados.map((a) => a.linha), [9, 25]);
      assert.match(achados[0].mensagem, /Revisar/);
    });

    test('seção sem "Parar se" ou sem "Pronto quando", ou com algum vazio, é acusada', () => {
      const achados = verificar({
        'docs/plan/exemplo.md': plano(secao(1, { parar: null }), secao(2, { pronto: null }), secao(3, { parar: '' }), secao(4, { pronto: '' })),
      });
      assert.deepEqual(regras(achados), Array(4).fill('plano/contrato'));
      assert.match(achados[0].mensagem, /Parar se/);
      assert.match(achados[1].mensagem, /Pronto quando/);
      assert.match(achados[2].mensagem, /Parar se/);
      assert.match(achados[3].mensagem, /Pronto quando/);
    });

    test('plano que usa **Revisar:** mas não tem nenhuma seção "## k." reconhecida é acusado', () => {
      const achados = verificar({ 'docs/plan/exemplo.md': '# Plano\n\nIssue: [#299](x).\n\n## Etapa 1\n\n**Revisar:** sim\n' });
      assert.deepEqual(regras(achados), ['plano/contrato']);
      assert.match(achados[0].mensagem, /## k\./);
    });

    test('o — sozinho conta como texto', () => {
      assert.deepEqual(verificar({ 'docs/plan/exemplo.md': plano(secao(1, { parar: '—' })) }), []);
    });

    test('números de seção repetidos ou fora de ordem são acusados', () => {
      const achados = verificar({ 'docs/plan/exemplo.md': plano(secao(1), secao(1), secao(3), secao(2)) });
      assert.deepEqual(regras(achados), ['plano/contrato', 'plano/contrato']);
      assert.deepEqual(achados.map((a) => a.linha), [25, 57]);
    });

    test('seção "### Desenho" num plano de contrato é acusada, na linha dela (#517)', () => {
      const achados = verificar({ 'docs/plan/exemplo.md': plano(secao(1), secao(2, { revisar: '**Revisar:** não', extra: '### Desenho\nPrancheta.\n\n' })) });
      assert.deepEqual(regras(achados), ['plano/contrato']);
      assert.equal(achados[0].linha, 38);
      assert.match(achados[0].mensagem, /Desenho.*Decidido.*comprovar-pr/);
      const comResto = plano(secao(1, { extra: '### Desenho (390 px)\nPrancheta.\n\n' }));
      assert.deepEqual(regras(verificar({ 'docs/plan/exemplo.md': comResto })), ['plano/contrato']);
    });

    test('"### Desenho" em bloco de código ou em plano sem **Revisar:** não é acusado', () => {
      const emCodigo = plano(secao(1, { extra: '```markdown\n### Desenho\n```\n\n' }));
      assert.deepEqual(verificar({
        'docs/plan/exemplo.md': emCodigo,
        'docs/plan/antigo.md': '# Antigo\n\n## 1. Tela\n\n### Desenho\nPrancheta.\n',
      }), []);
    });

    test('entra no verificarRepositorio', () => {
      const raiz = repo({ 'docs/plan/exemplo.md': plano(secao(1, { parar: null })) });
      assert.deepEqual(regras(verificarRepositorio(raiz)), ['plano/contrato']);
    });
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

describe('formulários de issue (#525)', () => {
  const ROTULOS = JSON.stringify([{ nome: 'bug' }, { nome: 'melhoria' }, { nome: 'manutenção' }, { nome: 'ideia' }]);
  const campo = (rotulo, { valor, obrigatorio = true } = {}) => [
    '  - type: textarea',
    `    id: ${rotulo.toLowerCase().replace(/\s+/g, '-')}`,
    '    attributes:',
    `      label: ${rotulo}`,
    ...(valor === undefined ? [] : [`      value: ${JSON.stringify(valor)}`]),
    ...(obrigatorio ? ['    validations:', '      required: true'] : []),
  ].join('\n');
  const formulario = (rotulos, ...campos) => `name: X\ndescription: X\nlabels: [${rotulos.map((r) => `"${r}"`).join(', ')}]\nbody:\n${campos.join('\n')}\n`;
  const BOM = [campo('Problema'), campo('Em aberto', { valor: 'Nada.' }), campo('Pronto quando'), campo('Etapas', { valor: '- [ ] Tudo num PR' })];
  const confere = (texto, rotulos = ROTULOS) => verificarFormularios(repo({
    '.github/ISSUE_TEMPLATE/f.yml': texto, '.github/ISSUE_TEMPLATE/config.yml': 'blank_issues_enabled: true\n', '.github/rotulos.json': rotulos,
  }));

  test('lerFormulario lê rótulos, campos, valor numa linha e em bloco', () => {
    const f = lerFormulario('labels: ["bug"]\nbody:\n  - type: markdown\n    attributes:\n      value: |\n        linha 1\n        linha 2\n'
      + '  - type: textarea\n    id: etapas\n    attributes:\n      label: Etapas\n      value: "- [ ] a\\n- [ ] b"\n    validations:\n      required: true\n');
    assert.deepEqual(f.rotulos, ['bug']);
    assert.equal(f.campos[0].valor, 'linha 1\nlinha 2');
    assert.deepEqual({ ...f.campos[1], linha: 0 }, { tipo: 'textarea', id: 'etapas', rotulo: 'Etapas', valor: '- [ ] a\n- [ ] b', obrigatorio: true, linha: 0 });
  });

  test('o formulário completo passa, e o config.yml não é formulário', () => {
    for (const tipo of ['bug', 'melhoria', 'manutenção']) assert.deepEqual(confere(formulario([tipo], ...BOM)), []);
  });

  test('sem Etapas, com Etapas opcional ou com dois itens, reprova', () => {
    assert.match(confere(formulario(['bug'], ...BOM.slice(0, 3)))[0].mensagem, /falta o campo "Etapas"/);
    assert.match(confere(formulario(['bug'], ...BOM.slice(0, 3), campo('Etapas', { valor: '- [ ] a', obrigatorio: false })))[0].mensagem, /obrigatório/);
    assert.match(confere(formulario(['bug'], ...BOM.slice(0, 3), campo('Etapas', { valor: '- [ ] a\n- [ ] b' })))[0].mensagem, /exatamente um item.*tem 2/);
    assert.match(confere(formulario(['bug'], ...BOM.slice(0, 3), campo('Etapas')))[0].mensagem, /tem 0/);
  });

  test('sem Em aberto, ou sem o "Nada." padrão, reprova', () => {
    assert.match(confere(formulario(['melhoria'], BOM[0], BOM[2], BOM[3]))[0].mensagem, /falta o campo "Em aberto"/);
    assert.match(confere(formulario(['melhoria'], BOM[0], campo('Em aberto'), BOM[2], BOM[3]))[0].mensagem, /"Nada\."/);
  });

  test('Pronto quando opcional reprova', () => {
    assert.match(confere(formulario(['manutenção'], BOM[0], BOM[1], campo('Pronto quando', { obrigatorio: false }), BOM[3]))[0].mensagem, /"Pronto quando" precisa ser obrigatório/);
  });

  test('dois rótulos, rótulo que não é tipo ou que não está no rotulos.json reprova', () => {
    assert.deepEqual(regras(confere(formulario(['bug', 'melhoria'], ...BOM))), ['issue/formulario']);
    assert.match(confere(formulario(['front'], ...BOM))[0].mensagem, /exatamente um rótulo/);
    const semBug = confere(formulario(['bug'], ...BOM), JSON.stringify([{ nome: 'melhoria' }, { nome: 'manutenção' }, { nome: 'ideia' }]));
    assert.ok(semBug.some((a) => /o rótulo "bug" não está em \.github\/rotulos\.json/.test(a.mensagem)));
  });

  test('lê os rótulos também numa lista de bloco', () => {
    assert.deepEqual(lerFormulario('labels:\n  - "bug"\nbody:\n').rotulos, ['bug']);
    assert.deepEqual(confere(formulario(['bug'], ...BOM).replace('labels: ["bug"]', 'labels:\n  - bug')), []);
  });

  test('rotulos.json inválido ou sem um dos tipos vira achado, sem derrubar o verificador', () => {
    assert.match(confere(formulario(['bug'], ...BOM), '[{')[0].mensagem, /não é um JSON válido/);
    assert.match(confere(formulario(['bug'], ...BOM), JSON.stringify([{ nome: 'bug' }, { nome: 'melhoria' }, { nome: 'manutenção' }]))[0].mensagem, /o tipo "ideia"/);
  });

  test('a ideia só precisa do rótulo: ela não entra no Piloto', () => {
    assert.deepEqual(confere(formulario(['ideia'], campo('Motivação'))), []);
  });

  test('os formulários do repositório passam', () => {
    const raiz = join(dirname(fileURLToPath(import.meta.url)), '..');
    assert.deepEqual(verificarFormularios(raiz), []);
  });
});
