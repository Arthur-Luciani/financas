import { Account } from '../api/types';
import { PickerGroup } from '../ledger/accounts';
import { normalize } from '../rule/rule-form';

/** Uma conta achada, com a mãe (para mostrar "Saúde › Farmácia"). */
export interface SearchHit {
  account: Account;
  parent: Account | null;
}

export interface SearchResult {
  /** na ordem dos grupos e de Categorias */
  hits: SearchHit[];
  /** o texto é o nome (ou o caminho) de uma conta que já existe: não se oferece criar */
  exact: boolean;
  /** "Lazer Natação": a mãe que existe e o nome da subcategoria nova */
  under: { parent: Account; name: string } | null;
}

const SEPARATORS = /[\s›>]+/;

/**
 * A busca do seletor de categoria pelo caminho inteiro: cada pedaço do texto precisa estar em
 * "mãe filha", sem acento nem caixa ("farm" e "sau farm" acham Saúde › Farmácia; "lazer" traz a mãe
 * e as filhas). Também diz se o texto começa por uma mãe que aceita subcategoria seguida de um nome
 * novo ("Lazer › Natação"), para oferecer criá-la ali.
 */
export function searchCategories(groups: PickerGroup[], query: string): SearchResult {
  const q = normalize(query);
  if (!q) {
    return { hits: [], exact: false, under: null };
  }
  const tokens = q.split(' ');
  const matches = (path: string) => tokens.every((t) => path.includes(t));
  const hits: SearchHit[] = [];
  let exact = false;
  for (const g of groups) {
    for (const n of g.nodes) {
      const top = normalize(n.account.name);
      if (top === q) exact = true;
      if (matches(top)) hits.push({ account: n.account, parent: null });
      for (const s of n.children) {
        const leaf = normalize(s.name);
        if (leaf === q || `${top} ${leaf}` === q) exact = true;
        if (matches(`${top} ${leaf}`)) hits.push({ account: s, parent: n.account });
      }
    }
  }
  return { hits, exact, under: exact ? null : subcategoryOf(groups, query) };
}

/**
 * "Lazer Natação" → Lazer e "Natação", se Lazer é uma categoria que aceita subcategoria. A mãe é
 * comparada sem acento nem pontuação ("bem estar" acha Bem-estar); entre mães que servem, a de nome
 * mais longo ("Casa de Praia" antes de "Casa"). O nome novo fica como foi digitado.
 */
function subcategoryOf(groups: PickerGroup[], query: string): SearchResult['under'] {
  const words = query
    .trim()
    .split(SEPARATORS)
    .filter((w) => normalize(w));
  let best: SearchResult['under'] = null;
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
