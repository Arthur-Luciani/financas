// Testes do hook que roda o ESLint no arquivo do front recém-editado (#475): node --test tools/
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, test } from 'node:test';

import { arquivoDoFront, mensagem } from './lint-ao-editar.mjs';

const RAIZ = join(dirname(fileURLToPath(import.meta.url)), '..');
const script = join(RAIZ, 'tools/lint-ao-editar.mjs');
const rodar = (entrada) => spawnSync(process.execPath, [script], { input: JSON.stringify(entrada), encoding: 'utf8', env: { ...process.env, CLAUDE_PROJECT_DIR: RAIZ } });

describe('qual arquivo lintar', () => {
  test('.ts e .html de front/src, absoluto ou relativo à raiz', () => {
    assert.equal(arquivoDoFront({ tool_input: { file_path: '/repo/front/src/app/a/tela.ts' } }, '/repo'), 'src/app/a/tela.ts');
    assert.equal(arquivoDoFront({ tool_input: { file_path: 'front/src/app/a/tela.html' } }, '/repo'), 'src/app/a/tela.html');
  });

  test('fora de front/src, outra extensão ou sem caminho, nada', () => {
    for (const file_path of ['/repo/back/src/A.java', '/repo/front/src/styles/base.css', '/repo/tools/x.ts', '/repo/front/eslint.config.js', '/outro/front/src/a.ts']) {
      assert.equal(arquivoDoFront({ tool_input: { file_path } }, '/repo'), null, file_path);
    }
    assert.equal(arquivoDoFront({}, '/repo'), null);
    assert.equal(arquivoDoFront({ tool_input: {} }, '/repo'), null);
  });
});

test('a mensagem leva a saída do ESLint e o que fazer', () => {
  const m = mensagem('src/app/a.ts', 'src/app/a.ts\n  3:5  error  Tecla tratada fora de shared/ …');
  assert.match(m, /ESLint em front\/src\/app\/a\.ts/);
  assert.match(m, /Tecla tratada fora de shared/);
  assert.match(m, /não suprima/);
});

describe('o hook', () => {
  test('fora do front sai com 0, calado', () => {
    const r = rodar({ tool_name: 'Edit', tool_input: { file_path: join(RAIZ, 'docs/README.md') } });
    assert.equal(r.status, 0);
    assert.equal(r.stderr, '');
  });

  test('entrada que não é JSON não trava a edição', () => {
    const r = spawnSync(process.execPath, [script], { input: 'lixo', encoding: 'utf8' });
    assert.equal(r.status, 0);
  });

  const semEslint = !existsSync(join(RAIZ, 'front/node_modules/.bin/eslint'));
  test('violação nova da fronteira volta à sessão com a mensagem do ADR; arquivo limpo passa', { skip: semEslint && 'sem o npm ci em front/' }, () => {
    const pasta = mkdtempSync(join(RAIZ, 'front/src/app/lint-ao-editar-'));
    try {
      const ruim = join(pasta, 'tela.ts');
      writeFileSync(ruim, "export const fecha = (e: KeyboardEvent) => e.key === 'Escape';\n");
      const r = rodar({ tool_name: 'Write', tool_input: { file_path: ruim } });
      assert.equal(r.status, 2);
      assert.match(r.stderr, /Tecla tratada fora de shared\//);
      assert.match(r.stderr, /0047-fronteiras-do-front/);

      const bom = join(pasta, 'limpo.ts');
      writeFileSync(bom, 'export const dobro = (n: number) => n * 2;\n');
      assert.equal(rodar({ tool_name: 'Edit', tool_input: { file_path: bom } }).status, 0);
    } finally {
      rmSync(pasta, { recursive: true, force: true });
    }
  });
});
