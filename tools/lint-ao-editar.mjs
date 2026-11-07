#!/usr/bin/env node
// Hook PostToolUse do Claude Code (#475, ADR-0047): depois de um Edit ou Write num .ts ou .html de front/src, roda o
// ESLint só nesse arquivo e devolve o erro à sessão na hora (saída 2, o texto no stderr), em vez de ele aparecer só
// no push ou no CI. As supressões de front/eslint-suppressions.json valem; o dependency-cruiser fica no lint completo.
// Fora do front, sem o npm ci em front/, com entrada estranha ou se o próprio ESLint falha, sai com 0 calado: o hook
// nunca trava a edição por um motivo que não é o arquivo.

import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { basename, dirname, isAbsolute, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

/**
 * O front do arquivo editado e o caminho dele relativo a esse front, se é um .ts ou .html de `front/src`; senão,
 * null. O front é a pasta `front` (com `eslint.config.js`) acima do arquivo, o que vale também num git worktree.
 */
export function arquivoDoFront(entrada, raiz, existe = existsSync) {
  const caminho = entrada?.tool_input?.file_path;
  if (typeof caminho !== 'string' || !/\.(ts|html)$/.test(caminho)) return null;
  const absoluto = isAbsolute(caminho) ? caminho : resolve(raiz, caminho);
  for (let pasta = dirname(absoluto); pasta !== dirname(pasta); pasta = dirname(pasta)) {
    if (basename(pasta) === 'front' && existe(join(pasta, 'eslint.config.js'))) {
      const arquivo = relative(pasta, absoluto).split(sep).join('/');
      return arquivo.startsWith('src/') ? { front: pasta, arquivo } : null;
    }
  }
  return null;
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
  const raiz = process.env.CLAUDE_PROJECT_DIR || process.cwd();
  let entrada;
  try {
    entrada = JSON.parse(readFileSync(0, 'utf8'));
  } catch {
    return 0;
  }
  const alvo = arquivoDoFront(entrada, raiz);
  if (!alvo) return 0;
  const { front, arquivo } = alvo;
  const eslint = join(front, 'node_modules/eslint/bin/eslint.js');
  if (!existsSync(join(front, arquivo)) || !existsSync(eslint)) return 0;
  // A supressão que sobrou (a edição tirou uma violação congelada) não é erro aqui: o npm run lint a cobra,
  // com o --prune-suppressions, que vale para o arquivo inteiro.
  const r = spawnSync(process.execPath, [eslint, '--no-warn-ignored', '--pass-on-unpruned-suppressions', arquivo], { cwd: front, encoding: 'utf8' });
  // 1 é achado no arquivo; 2 (configuração quebrada, erro do ESLint) não é do arquivo, e o lint completo mostra.
  if (r.status !== 1) return 0;
  process.stderr.write(`${mensagem(arquivo, `${r.stdout ?? ''}${r.stderr ?? ''}`)}\n`);
  return 2;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) process.exitCode = principal();
