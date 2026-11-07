#!/usr/bin/env node
// Hook PostToolUse do Claude Code (#475, ADR-0047): depois de um Edit ou Write num .ts ou .html de front/src, roda o
// ESLint só nesse arquivo e devolve o erro à sessão na hora (saída 2, o texto no stderr), em vez de ele aparecer só
// no push ou no CI. As supressões de front/eslint-suppressions.json valem; o dependency-cruiser fica no lint completo.
// Fora do front, sem o npm ci em front/ ou com entrada estranha, sai com 0 calado: o hook nunca trava a edição.

import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, isAbsolute, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

/** O caminho do arquivo editado relativo a `front/`, se é um .ts ou .html de `front/src`; senão, null. */
export function arquivoDoFront(entrada, raiz) {
  const caminho = entrada?.tool_input?.file_path;
  if (typeof caminho !== 'string' || !/\.(ts|html)$/.test(caminho)) return null;
  const absoluto = isAbsolute(caminho) ? caminho : resolve(raiz, caminho);
  const doFront = relative(join(raiz, 'front'), absoluto).split(sep).join('/');
  return doFront.startsWith('src/') ? doFront : null;
}

export function mensagem(arquivo, saida) {
  return [
    `ESLint em front/${arquivo} (hook PostToolUse, #475):`,
    saida.trim(),
    'Corrija agora: use o que já existe em shared/ (catálogo em /componentes, front/CLAUDE.md) ou leve a peça para lá; ' +
      'não suprima a regra (eslint-disable ou supressão nova) para passar (ADR-0047).',
  ].join('\n');
}

function principal() {
  const raiz = process.env.CLAUDE_PROJECT_DIR || join(dirname(fileURLToPath(import.meta.url)), '..');
  let entrada;
  try {
    entrada = JSON.parse(readFileSync(0, 'utf8'));
  } catch {
    return 0;
  }
  const arquivo = arquivoDoFront(entrada, raiz);
  const front = join(raiz, 'front');
  const eslint = join(front, 'node_modules/eslint/bin/eslint.js');
  if (!arquivo || !existsSync(join(front, arquivo)) || !existsSync(eslint)) return 0;
  const r = spawnSync(process.execPath, [eslint, '--no-warn-ignored', arquivo], { cwd: front, encoding: 'utf8' });
  if (r.status === 0) return 0;
  const saida = `${r.stdout ?? ''}${r.stderr ?? ''}`;
  if (!saida.trim()) return 0;
  process.stderr.write(`${mensagem(arquivo, saida)}\n`);
  return 2;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) process.exitCode = principal();
