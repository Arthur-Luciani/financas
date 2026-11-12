// Testes do invariantes.mjs: node --test tools/*.test.mjs
// Os arquivos Java são de mentira; o Git é de verdade, num repositório criado no teste.
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterEach, describe, test } from 'node:test';
import {
  areaDe, areasComInvariante, argumentos, comparar, extrair, filtrar, lerArvore, lerCommit, limparJavadoc, markdown,
  markdownDaComparacao, palavras, principal,
} from './invariantes.mjs';

const LIVRO = 'back/src/test/java/dev/financas/ledger/domain/LivroPropertyTest.java';
const REGRA = 'back/src/test/java/dev/financas/classification/domain/rule/RegraPropertyTest.java';

const livro = `package dev.financas.ledger.domain;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Invariantes do Livro: toda transação soma zero.
 * <p>
 * Com {@code List<Op>} aleatórias e {@link Transaction a transação}.
 *
 * @see LedgerTest
 */
class LivroPropertyTest {

	@Property
	void balancesOfAllAccountsSumToZero(@ForAll int x) {
	}

	/** O saldo é a soma dos lançamentos da conta. */
	@Property(tries = 40)
	void balanceIsTheSumOfTheEntries(@ForAll int x) {
	}

	/**
	 * Desfazer volta ao estado
	 * de antes.
	 */
	@Label("desfazer")
	@Property(
			tries = 10,
			seed = "42")
	@StatisticsReport(format = Histogram.class)
	public void
			undoingAChangeSetGoesBack(@ForAll int x) {
	}

	@Example
	void naoEhInvariante() {
	}

	// @Property num comentário não conta
	private static String texto = "@Property numa string não conta";
}
`;

const regra = `package dev.financas.classification.domain.rule;

import net.jqwik.api.Property;

class RegraPropertyTest {

	@net.jqwik.api.Property
	void sortedIsAPermutation() {
	}
}
`;

const pastas = [];
afterEach(() => { while (pastas.length) rmSync(pastas.pop(), { recursive: true, force: true }); });

function pasta() {
  const raiz = mkdtempSync(join(tmpdir(), 'invariantes-'));
  pastas.push(raiz);
  return raiz;
}

function escrever(raiz, arquivos) {
  for (const [arquivo, conteudo] of Object.entries(arquivos)) {
    if (conteudo === null) { rmSync(join(raiz, arquivo)); continue; }
    mkdirSync(dirname(join(raiz, arquivo)), { recursive: true });
    writeFileSync(join(raiz, arquivo), conteudo);
  }
}

/** Um repositório com os commits pedidos (cada um, um mapa arquivo → conteúdo; null apaga) e o SHA de cada commit. */
function repositorio(commits) {
  const raiz = pasta();
  const git = (args) => execFileSync('git', args, {
    cwd: raiz, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'],
    env: { ...process.env, GIT_AUTHOR_NAME: 't', GIT_AUTHOR_EMAIL: 't@t', GIT_COMMITTER_NAME: 't', GIT_COMMITTER_EMAIL: 't@t' },
  });
  git(['init', '-q', '-b', 'main']);
  const shas = commits.map((arquivos, i) => {
    if (arquivos.branch) git(['checkout', '-q', '-b', arquivos.branch, arquivos.de ?? 'HEAD']);
    escrever(raiz, arquivos.arquivos ?? arquivos);
    git(['add', '-A']);
    git(['commit', '-q', '--allow-empty', '-m', `commit ${i}`]);
    return git(['rev-parse', 'HEAD']).trim();
  });
  return { raiz, shas, git };
}

const saida = (argv, opcoes) => {
  const linhas = [];
  principal(argv, { ...opcoes, escrever: (t) => linhas.push(t) });
  return linhas.join('\n');
};

describe('palavras', () => {
  test('o camelCase vira palavras minúsculas', () => {
    assert.equal(palavras('balancesOfAllAccountsSumToZero'), 'balances of all accounts sum to zero');
    assert.equal(palavras('undoingAChangeSetGoesBack'), 'undoing a change set goes back');
    assert.equal(palavras('parsesPDFFiles'), 'parses pdf files');
    assert.equal(palavras('roundTrips'), 'round trips');
    assert.equal(palavras('sum_to_zero'), 'sum to zero');
  });
});

describe('limparJavadoc', () => {
  test('tira os asteriscos, o HTML e as tags de bloco, e troca o {@code} e o {@link}', () => {
    assert.equal(
      limparJavadoc('/**\n * Um texto.\n * <p>\n * Com {@code a < b} e {@link Foo#bar o bar}, {@link #baz}.\n *\n * @see X\n */'),
      'Um texto. Com `a < b` e o bar, baz.',
    );
    assert.equal(limparJavadoc('/** Numa linha só. */'), 'Numa linha só.');
  });
});

describe('extrair', () => {
  const lista = extrair(LIVRO, livro);

  test('só os métodos @Property, com a linha do método', () => {
    assert.deepEqual(lista.map((i) => [i.metodo, i.linha]), [
      ['balancesOfAllAccountsSumToZero', 16],
      ['balanceIsTheSumOfTheEntries', 21],
      ['undoingAChangeSetGoesBack', 34],
    ]);
    assert.ok(lista.every((i) => i.classe === 'LivroPropertyTest' && i.arquivo === LIVRO));
  });

  test('o nome em palavras', () => {
    assert.equal(lista[0].nome, 'balances of all accounts sum to zero');
  });

  test('o Javadoc do método, ou o da classe quando o método não tem', () => {
    assert.deepEqual(lista.map((i) => [i.javadocDe, i.javadoc]), [
      ['classe', 'Invariantes do Livro: toda transação soma zero. Com `List<Op>` aleatórias e a transação.'],
      ['metodo', 'O saldo é a soma dos lançamentos da conta.'],
      ['metodo', 'Desfazer volta ao estado de antes.'],
    ]);
  });

  test('o nome qualificado da anotação conta', () => {
    assert.deepEqual(extrair(REGRA, regra).map((i) => [i.metodo, i.linha, i.javadocDe, i.javadoc]), [['sortedIsAPermutation', 8, null, null]]);
  });

  test('o comentário de bloco que não é Javadoc não conta', () => {
    const fonte = 'class XPropertyTest {\n\t/* só um comentário */\n\t@Property\n\tvoid a() {}\n}\n';
    assert.equal(extrair('back/src/test/java/dev/financas/ledger/XPropertyTest.java', fonte)[0].javadoc, null);
  });

  test('@Property que não anota um método é erro (o "Parar se" da etapa)', () => {
    const fonte = 'class XPropertyTest {\n\t@Property\n\tclass Dentro {}\n}\n';
    assert.throws(() => extrair('back/src/test/java/dev/financas/ledger/XPropertyTest.java', fonte),
      { message: /XPropertyTest\.java:2: o @Property não anota um método/ });
  });

  test('o Javadoc do método acima de anotações em várias linhas e de um comentário', () => {
    const fonte = 'class XPropertyTest {\n\t/** O do método. */\n\t// uma nota\n\t@Label(\n\t\t"x")\n\t@Property(tries = 40,\n\t\t\tseed = "1")\n\tvoid a() {}\n}\n';
    const [inv] = extrair('back/src/test/java/dev/financas/ledger/XPropertyTest.java', fonte);
    assert.deepEqual([inv.metodo, inv.linha, inv.javadocDe, inv.javadoc], ['a', 8, 'metodo', 'O do método.']);
  });

  test('o parêntese dentro de uma string do argumento não engana', () => {
    const fonte = 'class XPropertyTest {\n\t@Property @Label("saldo :)")\n\tvoid a() {}\n}\n';
    assert.deepEqual(extrair('back/src/test/java/dev/financas/ledger/XPropertyTest.java', fonte).map((i) => i.metodo), ['a']);
  });

  test('o @Disabled, acima ou abaixo do @Property, marca a desligada', () => {
    const fonte = 'class XPropertyTest {\n\t@Disabled("depois")\n\t@Property\n\tvoid a() {}\n\n\t@Property\n\t@org.junit.jupiter.api.Disabled\n\tvoid b() {}\n\n\t@Property\n\tvoid c() {}\n}\n';
    assert.deepEqual(extrair('back/src/test/java/dev/financas/ledger/XPropertyTest.java', fonte).map((i) => [i.metodo, i.desligada]),
      [['a', true], ['b', true], ['c', false]]);
  });

  test('o @PropertyDefaults não é @Property', () => {
    const fonte = '@PropertyDefaults(tries = 10)\nclass XPropertyTest {\n}\n';
    assert.deepEqual(extrair('back/src/test/java/dev/financas/ledger/XPropertyTest.java', fonte), []);
  });
});

describe('áreas', () => {
  const todas = [...extrair(LIVRO, livro), ...extrair(REGRA, regra)];

  test('a área é a do area-quente, a mais específica', () => {
    assert.equal(areaDe(LIVRO), 'ledger');
    assert.equal(areaDe(REGRA), 'classification/rule');
  });

  test('o filtro aceita o contexto e o pacote', () => {
    assert.equal(filtrar(todas, 'ledger').length, 3);
    assert.equal(filtrar(todas, 'classification').length, 1);
    assert.equal(filtrar(todas, 'classification/rule').length, 1);
    assert.equal(filtrar(todas, 'sources').length, 0);
    assert.equal(filtrar(todas, null).length, 4);
    assert.deepEqual(areasComInvariante(todas), ['classification', 'classification/rule', 'ledger']);
  });

  test('o Markdown sai por área, com a classe, o arquivo e a linha', () => {
    const md = markdown(todas, { origem: 'a árvore de trabalho' });
    assert.match(md, /^Invariantes \(os `@Property` do jqwik\) de a árvore de trabalho: 4\./);
    assert.ok(md.indexOf('## classification/rule') < md.indexOf('## ledger'));
    assert.match(md, /- \*\*balances of all accounts sum to zero\*\* — \(Javadoc da classe\) Invariantes do Livro/);
    assert.match(md, /`LivroPropertyTest\.balancesOfAllAccountsSumToZero`, `back\/src\/test\/java\/dev\/financas\/ledger\/domain\/LivroPropertyTest\.java:16`/);
    assert.match(md, /- \*\*sorted is a permutation\*\* — \(sem Javadoc\)/);
  });

  test('a área sem invariante diz quais têm', () => {
    const md = markdown([], { origem: 'x', area: 'sources', todas });
    assert.match(md, /Nenhuma invariante na área `sources`\. As áreas com invariante: `classification`, `classification\/rule`, `ledger`\./);
  });
});

describe('comparar', () => {
  const antes = extrair(LIVRO, livro);

  test('sem diferença', () => {
    const r = comparar(antes, extrair(LIVRO, livro));
    assert.deepEqual(r, { sumiram: [], novas: [], desligadas: [], javadocMudou: [] });
    assert.match(markdownDaComparacao(r, { base: 'main', sha: 'HEAD', mergeBase: 'abcdef0123', total: 3 }),
      /Sem diferença: as 3 invariantes continuam, com o mesmo nome e o mesmo Javadoc\./);
  });

  test('a que muda de nome aparece como sumida (o nome velho) e nova', () => {
    const depois = extrair(LIVRO, livro.replace('balanceIsTheSumOfTheEntries', 'balanceIsTheSum'));
    const r = comparar(antes, depois);
    assert.deepEqual(r.sumiram.map((i) => i.metodo), ['balanceIsTheSumOfTheEntries']);
    assert.deepEqual(r.novas.map((i) => i.metodo), ['balanceIsTheSum']);
    const md = markdownDaComparacao(r, { base: 'main', sha: 'HEAD', mergeBase: 'abcdef0123', total: 3 });
    assert.match(md, /### Sumiram ou mudaram de nome \(1\)\n\n- \*\*balance is the sum of the entries\*\*/);
    assert.match(md, /### Novas \(1\)/);
  });

  test('o Javadoc mudado é dito, com o antes e o depois', () => {
    const depois = extrair(LIVRO, livro.replace('O saldo é a soma dos lançamentos da conta.', 'O saldo é uma soma.'));
    const r = comparar(antes, depois);
    assert.equal(r.javadocMudou.length, 1);
    const md = markdownDaComparacao(r, { base: 'main', sha: 'HEAD', mergeBase: 'abcdef0123', total: 3 });
    assert.match(md, /  - antes: O saldo é a soma dos lançamentos da conta\.\n  - depois: O saldo é uma soma\./);
  });

  test('a classe que muda de pacote não some', () => {
    const r = comparar(antes, extrair(LIVRO.replace('/domain/', '/domain/balance/'), livro));
    assert.deepEqual(r, { sumiram: [], novas: [], desligadas: [], javadocMudou: [] });
  });

  test('a que passa a levar @Disabled é dita', () => {
    const depois = extrair(LIVRO, livro.replace('\t@Property\n\tvoid balancesOf', '\t@Disabled\n\t@Property\n\tvoid balancesOf'));
    const r = comparar(antes, depois);
    assert.deepEqual(r.desligadas.map((i) => i.metodo), ['balancesOfAllAccountsSumToZero']);
    assert.match(markdownDaComparacao(r, { base: 'main', sha: 'HEAD', mergeBase: 'abcdef0123', total: 3 }),
      /### Desligadas \(1\)\n\n- \*\*balances of all accounts sum to zero\*\* \(desligada: `@Disabled`\)/);
  });

  test('duas classes com o mesmo nome: a que some conta', () => {
    const outra = LIVRO.replace('/ledger/domain/', '/sources/domain/');
    const dois = [...antes, ...extrair(outra, livro)];
    const r = comparar(dois, [...antes, ...extrair(outra, livro.replace('void balanceIsTheSumOfTheEntries', 'void outro'))]);
    assert.deepEqual(r.sumiram.map((i) => i.metodo), ['balanceIsTheSumOfTheEntries']);
    assert.deepEqual(r.novas.map((i) => i.metodo), ['outro']);
  });
});

describe('argumentos', () => {
  test('área, --ref, --comparar e --json', () => {
    assert.deepEqual(argumentos(['ledger/', '--json']), { area: 'ledger', ref: null, comparar: null, json: true });
    assert.deepEqual(argumentos(['--ref', 'abc']), { area: null, ref: 'abc', comparar: null, json: false });
    assert.deepEqual(argumentos(['--comparar', 'a', 'b']).comparar, { base: 'a', sha: 'b' });
  });

  test('o que não vale', () => {
    assert.throws(() => argumentos(['--ref']), /--ref pede/);
    assert.throws(() => argumentos(['--comparar', 'a']), /--comparar pede/);
    assert.throws(() => argumentos(['--ref', 'a', '--comparar', 'b', 'c']), /não andam juntos/);
    assert.throws(() => argumentos(['a', 'b']), /argumento desconhecido: b/);
    assert.throws(() => argumentos(['--xpto']), /argumento desconhecido/);
  });
});

describe('a árvore e o Git', () => {
  test('lê a árvore de trabalho, só debaixo da pasta dos testes', () => {
    const raiz = pasta();
    escrever(raiz, { [LIVRO]: livro, [REGRA]: regra, 'back/src/main/java/dev/financas/ledger/Outro.java': livro });
    assert.equal(lerArvore(raiz).length, 4);
    assert.deepEqual(lerArvore(pasta()), []);
  });

  test('o --ref lê o commit, sem mexer na árvore', () => {
    const { raiz, shas } = repositorio([{ [LIVRO]: livro }, { [REGRA]: regra }]);
    escrever(raiz, { [LIVRO]: null }); // a árvore mudou e não conta
    assert.equal(lerCommit(shas[0], { cwd: raiz }).length, 3);
    assert.equal(lerCommit('main', { cwd: raiz }).length, 4);
    assert.match(saida(['ledger', '--ref', shas[0]], { cwd: raiz }), /de `[0-9a-f]{40}`, área `ledger`: 3\./);
    assert.throws(() => lerCommit('nao-existe', { cwd: raiz }), { amigavel: true });
  });

  test('o commit sem teste de propriedade dá a lista vazia', () => {
    const { raiz } = repositorio([{ 'back/src/test/java/dev/financas/ledger/A.java': 'class A {}\n', 'README.md': 'x\n' }]);
    assert.deepEqual(lerCommit('HEAD', { cwd: raiz }), []);
    assert.match(saida(['--comparar', 'HEAD', 'HEAD'], { cwd: raiz }), /Sem diferença: as 0 invariantes/);
  });

  test('o --comparar recusa a área que não tem invariante dos dois lados', () => {
    const { raiz } = repositorio([{ [LIVRO]: livro }]);
    assert.throws(() => saida(['ledgr', '--comparar', 'HEAD', 'HEAD'], { cwd: raiz }),
      { amigavel: true, message: /nenhuma invariante na área ledgr, nem na base nem no commit; as áreas com invariante: ledger/ });
  });

  test('o --comparar parte do merge-base, como o git diff base...sha', () => {
    const renomeado = livro.replace('balancesOfAllAccountsSumToZero', 'allBalancesSumToZero');
    const { raiz, shas, git } = repositorio([
      { [LIVRO]: livro },
      { branch: 'etapa', arquivos: { [LIVRO]: renomeado } },
    ]);
    git(['checkout', '-q', 'main']);
    escrever(raiz, { [REGRA]: regra }); // a base anda depois: a regra nova não é da etapa
    git(['add', '-A']);
    git(['commit', '-q', '-m', 'base anda']);
    const json = JSON.parse(saida(['--comparar', 'main', shas[1], '--json'], { cwd: raiz }));
    assert.equal(json.mergeBase, shas[0]);
    assert.deepEqual(json.sumiram.map((i) => i.metodo), ['balancesOfAllAccountsSumToZero']);
    assert.deepEqual(json.novas.map((i) => i.metodo), ['allBalancesSumToZero']);
    assert.match(saida(['ledger', '--comparar', 'main', 'main'], { cwd: raiz }), /Sem diferença/);
  });
});
