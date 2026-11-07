// @ts-check
const eslint = require('@eslint/js');
const { defineConfig } = require('eslint/config');
const tseslint = require('typescript-eslint');
const angular = require('angular-eslint');

// As fronteiras do front (ADR-0047): o que já existia está congelado em eslint-suppressions.json, que só encolhe
// (o ESLint reprova a supressão que sobrar). Não suprima para passar: use o que está em shared/ ou leve a peça para lá.
const ADR = '(docs/adr/0047-fronteiras-do-front.md)';
const TECLADO = {
  // e.key === 'Escape', 'Enter' !== e.key, case 'ArrowDown':
  selector: [
    "BinaryExpression[operator=/^[!=]==?$/] > Literal.left[value=/^(arrow(up|down|left|right)|escape|enter)$/i]",
    "BinaryExpression[operator=/^[!=]==?$/] > Literal.right[value=/^(arrow(up|down|left|right)|escape|enter)$/i]",
    "SwitchCase > Literal.test[value=/^(arrow(up|down|left|right)|escape|enter)$/i]",
  ].join(', '),
  message:
    'Tecla tratada fora de shared/: cada cópia decide do seu jeito quando ignorar (campo de texto, modificadores, ' +
    `lista aberta). Use o componente de shared/ que já trata a tecla (Dialog, Popover, CategoryPicker…) ou leve a regra para shared/ ${ADR}`,
};
const AVISO = {
  selector: "CallExpression[callee.object.property.name='toast'][callee.property.name='show']",
  message:
    'Aviso montado fora de shared/: o texto do aviso sai de shared/learned.ts (ou de uma função nova em shared/) e o ' +
    `aviso com Desfazer, do UndoService (history/undo.ts) ${ADR}`,
};

module.exports = defineConfig([
  // gerado do OpenAPI do back (ADR-0032): não se edita nem se lintra
  { ignores: ['src/app/api/schema.d.ts'] },
  // o exemplo do teste das fronteiras (fronteiras/) viola as regras de propósito
  { ignores: ['fronteiras/exemplo/**'] },
  {
    files: ['**/*.ts'],
    extends: [
      eslint.configs.recommended,
      tseslint.configs.recommended,
      tseslint.configs.stylistic,
      angular.configs.tsRecommended,
    ],
    processor: angular.processInlineTemplates,
    rules: {
      '@angular-eslint/directive-selector': ['error', { type: 'attribute', prefix: 'app', style: 'camelCase' }],
      '@angular-eslint/component-selector': ['error', { type: 'element', prefix: 'app', style: 'kebab-case' }],
      '@typescript-eslint/no-unused-vars': 'error',
    },
  },
  {
    files: ['src/app/**/*.ts'],
    ignores: ['src/app/shared/**', 'src/app/history/undo.ts', '**/*.spec.ts'],
    rules: { 'no-restricted-syntax': ['error', TECLADO, AVISO] },
  },
  {
    files: ['src/app/history/undo.ts'],
    rules: { 'no-restricted-syntax': ['error', TECLADO] },
  },
  {
    files: ['**/*.html'],
    extends: [angular.configs.templateRecommended, angular.configs.templateAccessibility],
    rules: {
      // o campo de edição na linha abre por ação do usuário (clicar em renomear): mover o foco para ele é o esperado
      '@angular-eslint/template/no-autofocus': 'off',
    },
  },
]);
