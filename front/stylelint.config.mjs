// @ts-check
// As fronteiras do front no CSS (ADR-0047, item 7): o CSS de tela não pergunta a largura à janela. Roda no
// `npm run lint` (portanto no `mvn install` e no CI). Nasceu sem violação (#476), e por isso sem arquivo de
// suppressions: violação nova se corrige, não se congela. Só esta regra: a forma do CSS é do Prettier.

const ADR = '(docs/adr/0047-fronteiras-do-front.md)';

/** @type {import('stylelint').Config} */
export default {
  // a casca (app.css) responde mesmo à janela: a barra lateral vira faixa no celular; src/styles/ é global, não tela
  ignoreFiles: ['src/app/app.css', 'src/styles/**'],
  rules: {
    'media-feature-name-disallowed-list': [
      ['/^(min-|max-)?(device-)?width$/'],
      {
        message:
          '@media de largura num CSS de tela: a tela responde à janela e não ao espaço que tem (o painel aberto e o diálogo ' +
          'comem largura). Numa lista em colunas, diga as colunas em --list-cols, --list-cols-medium e --list-cols-narrow ' +
          `e marque as células com .hide-medium/.hide-narrow (styles/content.css); no resto, use @container page (…) ${ADR}`,
      },
    ],
  },
};
