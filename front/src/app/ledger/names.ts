/**
 * Nome próprio da transação (ADR-0046): o que a pessoa escreveu (ou o email trouxe) e o nome de uma regra. O nome do
 * favorecido e o que o banco informou não são nome próprio; a tela os mostra na linha do favorecido.
 */
const OWN_SOURCES = ['MANUAL', 'RULE'];

/** A transação tem nome próprio, pela origem do nome (nunca pela comparação do texto)? */
export function hasOwnName(item: { nameSource?: string | null }): boolean {
  return OWN_SOURCES.includes(item.nameSource ?? '');
}

/**
 * O nome que o campo de nome da revisão mostra: o próprio da transação; sem ele, vazio, porque o favorecido já tem a
 * linha dele. Sem favorecido (sem contraparte) o nome é a única identificação e fica.
 */
export function ownNameOf(item: { name: string; nameSource?: string | null; payeeName?: string | null } | null | undefined): string {
  if (!item) {
    return '';
  }
  return hasOwnName(item) || !item.payeeName ? item.name : '';
}
