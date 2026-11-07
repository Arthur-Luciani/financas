// @ts-check
// As fronteiras do front (ADR-0047), verificadas como o ArchUnit verifica as do back. Roda no `npm run lint`
// (portanto no `mvn install` e no CI) com `--ignore-known`: o que já existia está congelado em
// .dependency-cruiser-known-violations.json, que só encolhe. Não acrescente entrada nele para passar: corrija o código.

/**
 * Pasta de tela é toda pasta de src/app/ que não é shared/, api/ nem ledger/ (uma tela nova já nasce verificada):
 * importa só dela mesma, de `shared/`, de `api/` e de `ledger/`.
 */
const TELA = '^src/app/(?!(?:shared|api|ledger)/)([^/]+)/';
const ADR = '(docs/adr/0047-fronteiras-do-front.md)';

/** @type {import('dependency-cruiser').IConfiguration} */
module.exports = {
  forbidden: [
    {
      name: 'shared-nao-importa-tela',
      severity: 'error',
      comment:
        'shared/ é o que mais de uma tela usa e não conhece tela nenhuma: importa só shared/, api/ e ledger/. ' +
        `Se a peça precisa de algo da tela, receba por input ou leve esse algo também para shared/ ${ADR}`,
      from: { path: '^src/app/shared/' },
      to: { path: '^src/app/', pathNot: '^src/app/(shared|api|ledger)/' },
    },
    {
      name: 'ledger-nao-importa-tela',
      severity: 'error',
      comment: `ledger/ é o livro no front (contas, transações, nomes): importa só api/, shared/ e ele mesmo ${ADR}`,
      from: { path: '^src/app/ledger/' },
      to: { path: '^src/app/', pathNot: '^src/app/(shared|api|ledger)/' },
    },
    {
      name: 'api-so-importa-api',
      severity: 'error',
      comment: `api/ é o contrato com o back e não conhece o resto do front ${ADR}`,
      from: { path: '^src/app/api/' },
      to: { path: '^src/app/', pathNot: '^src/app/api/' },
    },
    {
      name: 'tela-nao-importa-outra-tela',
      severity: 'error',
      comment:
        'Uma tela não importa outra: o que duas telas usam vai para shared/ (ou ledger/, se é do livro) no mesmo PR, ' +
        `em vez de uma importar a outra ou copiar ${ADR}`,
      from: { path: TELA },
      to: { path: '^src/app/', pathNot: ['^src/app/$1/', '^src/app/(shared|api|ledger)/'] },
    },
    {
      name: 'sem-ciclo',
      severity: 'error',
      comment: `Importações em ciclo: a peça que os dois lados usam vai para shared/ ${ADR}`,
      from: {},
      to: { circular: true },
    },
  ],
  options: {
    doNotFollow: { path: 'node_modules' },
    tsPreCompilationDeps: true,
    tsConfig: { fileName: 'tsconfig.json' },
  },
};
