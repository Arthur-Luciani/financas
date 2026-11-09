import { typingIn } from './list-panel';

/**
 * As teclas dos cartões e dos formulários (ADR-0047): a regra de quando a tecla vale mora aqui, num lugar só, e a tela
 * decide o que fazer com ela. As listas com painel usam o `panelKey` (`list-panel.ts`).
 */

/** O que a tecla faz num formulário: Esc cancela e Ctrl+Enter (⌘+Enter no Mac) salva. */
export type EditKey = 'cancel' | 'save';

/** A tecla do formulário (o diálogo e o editor de regra), ou null quando não é Esc nem Ctrl/⌘+Enter. */
export function editKey(e: KeyboardEvent): EditKey | null {
  if (e.key === 'Escape') {
    return 'cancel';
  }
  return e.key === 'Enter' && (e.ctrlKey || e.metaKey) ? 'save' : null;
}

/**
 * A tecla do cartão da Revisar em minúscula (`dismiss` para o Esc e `accept` para o Enter (nomes que nenhuma tecla tem)), ou null quando ela não é do
 * cartão: com Ctrl, ⌘ ou Alt a tecla é do navegador, e num campo de texto ela é do campo.
 */
export function cardKey(e: KeyboardEvent): string | null {
  if (e.ctrlKey || e.metaKey || e.altKey || typingIn(e.target)) {
    return null;
  }
  const key = e.key.toLowerCase();
  return key === 'escape' ? 'dismiss' : key === 'enter' ? 'accept' : key;
}
