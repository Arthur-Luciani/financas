// Testes do hook que roda o ESLint no arquivo do front recém-editado (#475): node --test tools/
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, test } from 'node:test';

import { arquivoDoFront, mensagem } from './lint-ao-editar.mjs';

const RAIZ = join(dirname(fileURLToPath(import.meta.url)), '..');
const script = join(RAIZ, 'tools/lint-ao-editar.mjs');
const rodar = (entrada) => spawnSync(process.execPath, [script], { input: JSON.stringify(entrada), encoding: 'utf8', env: { ...process.env, CLAUDE_PROJECT_DIR: RAIZ } });

describe('qual arquivo lintar', () => {
  // os fronts que existem: o do repositório e o de um worktree
  const fronts = new Set(['/repo/front', '/repo/.claude/worktrees/w/front']);
  const existe = (c) => fronts.has(dirname(c)) && c.endsWith('eslint.config.js');
  const alvo = (file_path) => arquivoDoFront({ tool_input: { file_path } }, '/repo', existe);

  test('.ts e .html de front/src, absoluto ou relativo à raiz, também num worktree', () => {
    assert.deepEqual(alvo('/repo/front/src/app/a/tela.ts'), { front: '/repo/front', arquivo: 'src/app/a/tela.ts' });
    assert.deepEqual(alvo('front/src/app/a/tela.html'), { front: '/repo/front', arquivo: 'src/app/a/tela.html' });
    assert.deepEqual(alvo('/repo/.claude/worktrees/w/front/src/app/x.ts'), { front: '/repo/.claude/worktrees/w/front', arquivo: 'src/app/x.ts' });
  });

  test('.css de tela (front/src/app), para o Stylelint (#476)', () => {
    assert.deepEqual(alvo('/repo/front/src/app/a/tela.css'), { front: '/repo/front', arquivo: 'src/app/a/tela.css' });
  });

  test('fora de front/src, outra extensão, front sem ESLint ou sem caminho, nada', () => {
    for (const file_path of ['/repo/back/src/A.java', '/repo/front/src/styles/base.css', '/repo/tools/x.ts', '/repo/front/e2e/x.ts', '/outro/front/src/a.ts']) {
      assert.equal(alvo(file_path), null, file_path);
    }
    assert.equal(arquivoDoFront({}, '/repo', existe), null);
    assert.equal(arquivoDoFront({ tool_input: {} }, '/repo', existe), null);
  });
});

test('a mensagem do .css diz que é o Stylelint', () => {
  assert.match(mensagem('src/app/a.css', 'src/app/a.css\n  2:9  ×  @media de largura …'), /^Stylelint em front\/src\/app\/a\.css/);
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

  // Um front de mentira fora do repositório (o lint do repositório pode estar rodando ao mesmo tempo), com a
  // configuração e os pacotes do de verdade.
  const FRONT = join(RAIZ, 'front');
  const semEslint = !existsSync(join(FRONT, 'node_modules/eslint/bin/eslint.js'));
  test('violação nova da fronteira volta à sessão com a mensagem do ADR; limpo e supressão que sobrou passam', { skip: semEslint && 'sem o npm ci em front/' }, () => {
    const raiz = mkdtempSync(join(tmpdir(), 'lint-ao-editar-'));
    try {
      const front = join(raiz, 'front');
      mkdirSync(join(front, 'src/app/tela'), { recursive: true });
      copyFileSync(join(FRONT, 'eslint.config.js'), join(front, 'eslint.config.js'));
      symlinkSync(join(FRONT, 'node_modules'), join(front, 'node_modules'), 'junction');
      writeFileSync(join(front, 'eslint-suppressions.json'), JSON.stringify({ 'src/app/tela/congelado.ts': { 'no-restricted-syntax': { count: 2 } } }));
      const editar = (nome, codigo) => {
        writeFileSync(join(front, 'src/app/tela', nome), codigo);
        return rodar({ tool_name: 'Edit', tool_input: { file_path: join(front, 'src/app/tela', nome) } });
      };

      const r = editar('nova.ts', "export const fecha = (e: KeyboardEvent) => e.key === 'Escape';\n");
      assert.equal(r.status, 2);
      assert.match(r.stderr, /Tecla tratada fora de shared\//);
      assert.match(r.stderr, /0047-fronteiras-do-front/);

      assert.equal(editar('limpo.ts', 'export const dobro = (n: number) => n * 2;\n').status, 0);
      // de duas violações congeladas, a edição tirou uma: não é erro aqui (o npm run lint pede o --prune-suppressions)
      assert.equal(editar('congelado.ts', "export const fecha = (e: KeyboardEvent) => e.key === 'Escape';\n").status, 0);

      // o CSS de tela, pelo Stylelint (#476): @media de largura volta com a mensagem; @container passa
      copyFileSync(join(FRONT, 'stylelint.config.mjs'), join(front, 'stylelint.config.mjs'));
      const css = editar('tela.css', '@media (max-width: 760px) { .a { color: red; } }\n');
      assert.equal(css.status, 2);
      assert.match(css.stderr, /^Stylelint em front\/src\/app\/tela\/tela\.css/);
      assert.match(css.stderr, /@media de largura num CSS de tela/);
      assert.equal(editar('tela.css', '@container page (max-width: 560px) { .a { color: red; } }\n').status, 0);
    } finally {
      rmSync(raiz, { recursive: true, force: true });
    }
  });
});
