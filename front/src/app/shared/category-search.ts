import { Account } from '../api/types';
import { PickerGroup } from '../ledger/accounts';
import { normalize } from './rule-text';

const SEPARATORS = /[\s›>]+/;

/**
 * "Lazer Natação" → Lazer e "Natação", se Lazer é uma categoria que aceita subcategoria. A mãe é
 * comparada sem acento nem pontuação ("bem estar" acha Bem-estar); entre mães que servem, a de nome
 * mais longo ("Casa de Praia" antes de "Casa"). O nome novo fica como foi digitado.
 */
export function subcategoryOf(groups: PickerGroup[], query: string): { parent: Account; name: string } | null {
  const words = query
    .trim()
    .split(SEPARATORS)
    .filter((w) => normalize(w));
  let best: { parent: Account; name: string } | null = null;
  let bestLength = 0;
  for (const g of groups) {
    if (g.klass === null) continue;
    for (const n of g.nodes) {
      const parent = n.account;
      if (parent.system !== null) continue;
      const head = normalize(parent.name).split(' ');
      const used = wordsCovering(words, head);
      if (used > 0 && used < words.length && head.length > bestLength) {
        best = { parent, name: words.slice(used).join(' ') };
        bestLength = head.length;
      }
    }
  }
  return best;
}

/** Quantas palavras do começo formam exatamente `head` (normalizadas); 0 se não formam. */
function wordsCovering(words: string[], head: string[]): number {
  const tokens: string[] = [];
  for (let i = 0; i < words.length; i++) {
    tokens.push(...normalize(words[i]).split(' '));
    if (tokens.length >= head.length) {
      return tokens.length === head.length && head.every((h, j) => tokens[j] === h) ? i + 1 : 0;
    }
  }
  return 0;
}
