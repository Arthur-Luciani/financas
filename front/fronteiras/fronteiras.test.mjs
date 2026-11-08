// As fronteiras do front (ADR-0047) reprovam a violação nova: o ESLint (teclado e aviso fora de shared/), o
// dependency-cruiser (shared/ importando tela, tela importando outra, ciclo) e o Stylelint (@media de largura num CSS
// de tela), cada um com a mensagem que aponta o ADR.
// Roda no `npm run lint` (node --test fronteiras/).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { describe, it } from 'node:test';
import { fileURLToPath } from 'node:url';

import { cruise } from 'dependency-cruiser';
import { ESLint } from 'eslint';
import stylelint from 'stylelint';

const front = join(dirname(fileURLToPath(import.meta.url)), '..');
const config = createRequire(import.meta.url)('../.dependency-cruiser.cjs');
const ADR = 'docs/adr/0047-fronteiras-do-front.md';

/** As mensagens do ESLint para o código num arquivo (que não precisa existir) de src/app. */
async function lint(caminho, codigo) {
  const eslint = new ESLint({ cwd: front });
  const [resultado] = await eslint.lintText(codigo, { filePath: join(front, 'src/app', caminho) });
  return resultado.messages.filter((m) => m.ruleId === 'no-restricted-syntax').map((m) => m.message);
}

const TECLA = `export function onKey(e: KeyboardEvent): boolean {
  return e.key === 'Escape';
}
`;
const SWITCH = `export function onKey(e: KeyboardEvent): number {
  switch (e.key) {
    case 'ArrowDown':
      return 1;
    default:
      return 0;
  }
}
`;
const AVISO = `export class Tela {
  private readonly toast = { show: (text: string) => text };
  salvar(): void {
    this.toast.show('Salvo.');
  }
}
`;

describe('ESLint: teclado e aviso só em shared/', () => {
  it('reprova comparar a tecla numa tela, dizendo o que usar', async () => {
    const [mensagem, ...resto] = await lint('review/nova.ts', TECLA);
    assert.equal(resto.length, 0);
    assert.match(mensagem, /^Tecla tratada fora de shared\//);
    assert.ok(mensagem.includes(ADR));
  });

  it('reprova a tecla num case de switch', async () => {
    assert.equal((await lint('transaction/nova.ts', SWITCH)).length, 1);
  });

  it('reprova montar o aviso numa tela, dizendo o que usar', async () => {
    const [mensagem] = await lint('rule/nova.ts', AVISO);
    assert.match(mensagem, /^Aviso montado fora de shared\//);
    assert.ok(mensagem.includes(ADR));
  });

  it('deixa shared/ tratar tecla e aviso', async () => {
    assert.deepEqual(await lint('shared/ui/nova.ts', TECLA + AVISO), []);
  });

  it('não tem exceção fora de shared/: o desfazer mora em shared/undo.ts (#476)', async () => {
    assert.equal((await lint('history/undo.ts', AVISO)).length, 1);
    assert.equal((await lint('history/undo.ts', TECLA)).length, 1);
  });

  it('não olha os testes', async () => {
    assert.deepEqual(await lint('review/nova.spec.ts', TECLA + AVISO), []);
  });
});

/** As mensagens do Stylelint para o CSS num arquivo (que não precisa existir) de front/. */
async function lintCss(caminho, codigo) {
  const { results } = await stylelint.lint({ code: codigo, codeFilename: join(front, caminho), cwd: front });
  return results.flatMap((r) => r.warnings.map((w) => w.text));
}

describe('Stylelint: a largura é a do contêiner, não a da janela (#476)', () => {
  const MEDIA = '.a { color: red; }\n@media (max-width: 760px) { .a { color: blue; } }\n';

  it('reprova @media de largura num CSS de tela, dizendo o que usar', async () => {
    const [mensagem, ...resto] = await lintCss('src/app/review/nova.css', MEDIA);
    assert.equal(resto.length, 0);
    assert.match(mensagem, /^@media de largura num CSS de tela/);
    assert.ok(mensagem.includes('--list-cols') && mensagem.includes('@container page'));
    assert.ok(mensagem.includes(ADR));
  });

  it('reprova a largura também na sintaxe de intervalo e em shared/', async () => {
    assert.equal((await lintCss('src/app/shared/ui/nova.css', '@media (width <= 700px) { .a { color: blue; } }\n')).length, 1);
  });

  it('deixa @container, a altura e o que não é largura', async () => {
    const css =
      '@container page (max-width: 560px) { .a { color: red; } }\n@media (max-height: 700px) { .a { color: red; } }\n@media (hover: none) { .a { color: red; } }\n';
    assert.deepEqual(await lintCss('src/app/review/nova.css', css), []);
  });

  it('deixa a casca (app.css), que responde mesmo à janela, e o global (src/styles/)', async () => {
    assert.deepEqual(await lintCss('src/app/app.css', MEDIA), []);
    assert.deepEqual(await lintCss('src/styles/content.css', MEDIA), []);
  });
});

describe('dependency-cruiser: as importações entre pastas', async () => {
  const exemplo = join(front, 'fronteiras/exemplo');
  const { output } = await cruise(['src'], {
    ...config.options,
    tsConfig: undefined,
    baseDir: exemplo,
    validate: true,
    ruleSet: { forbidden: config.forbidden },
  });
  const violacoes = output.summary.violations.map((v) => ({
    regra: v.rule.name,
    de: v.from,
    para: v.to,
    comentario: config.forbidden.find((r) => r.name === v.rule.name).comment,
  }));
  const achou = (regra, de, para) => violacoes.find((v) => v.regra === regra && v.de === de && v.para === para);

  it('reprova shared/ importando tela', () => {
    assert.ok(achou('shared-nao-importa-tela', 'src/app/shared/aviso.ts', 'src/app/review/tela.ts'));
  });

  it('reprova tela importando outra tela', () => {
    assert.ok(achou('tela-nao-importa-outra-tela', 'src/app/review/tela.ts', 'src/app/rule/a.ts'));
  });

  it('reprova ciclo', () => {
    assert.ok(violacoes.some((v) => v.regra === 'sem-ciclo' && v.de.startsWith('src/app/rule/')));
  });

  it('deixa a tela importar shared/', () => {
    assert.equal(violacoes.filter((v) => v.para === 'src/app/shared/formato.ts').length, 0);
  });

  it('cada regra aponta o ADR', () => {
    assert.ok(violacoes.length > 0);
    for (const v of violacoes) assert.ok(v.comentario.includes(ADR), v.regra);
  });
});

describe('o baseline só encolhe', async () => {
  // o dependency-cruiser não acusa entrada velha do baseline; sem esta conferência, a importação corrigida poderia
  // voltar sem reprovar (ADR-0047, item 4)
  const { output } = await cruise(['src'], {
    ...config.options,
    tsConfig: undefined,
    baseDir: front,
    validate: true,
    ruleSet: { forbidden: config.forbidden },
  });
  const chave = (v) => `${v.rule.name}: ${v.from} → ${v.to}`;
  const atuais = new Set(output.summary.violations.map(chave));
  const baseline = JSON.parse(readFileSync(join(front, '.dependency-cruiser-known-violations.json'), 'utf8'));

  it('toda entrada do baseline ainda acontece (a que sumiu sai do arquivo)', () => {
    const velhas = baseline.map(chave).filter((k) => !atuais.has(k));
    assert.deepEqual(
      velhas,
      [],
      'regenere o baseline: npx depcruise src --config .dependency-cruiser.cjs --output-type baseline --output-to .dependency-cruiser-known-violations.json',
    );
  });
});
