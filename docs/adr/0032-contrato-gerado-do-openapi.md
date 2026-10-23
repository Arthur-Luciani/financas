---
status: aceito
---

# ADR-0032: O contrato da API nasce do back: OpenAPI gerado e tipos do front gerados dele

## Status
Aceito (2026-10-23). Muda o item 3 do [ADR-0020](0020-front-no-app-novo.md) (o contrato escrito à mão em
`front/src/app/api/types.ts`). Origem: #235.

## Contexto
O contrato entre o front e o back era o `types.ts`, escrito à mão. Nada conferia se ele batia com as views do
back: um campo renomeado ou removido só aparecia na tela (como `NaN`) e só nas telas que uma jornada ponta a
ponta (#174) tocava. Ao gerar o esquema pela primeira vez, ele mesmo achou três descompassos: `Trends.to` é nulo
quando não há mês, e `MergeSuggestion.payeeId` e `StaleAccount.since` aceitam nulo sem que o `types.ts` dissesse.

## Decisões

### 1. O back publica o contrato; o esquema fica no repositório
`contrato/openapi.json` (OpenAPI 3.1) é gerado do que o Spring serve (controllers e records de `web/`, mais os
records de `domain/` e `application/` que as respostas devolvem). O `springdoc-openapi` é dependência **só de
teste**: o jar de produção e o instalador não ganham dependência, endpoint nem UI do Swagger. O teste
`OpenApiContratoTest` sobe o app, lê `/v3/api-docs` e reprova o build se o arquivo versionado estiver diferente;
`mvn test -Dtest=OpenApiContratoTest -Dcontrato.atualizar=true` (em `back/`) o reescreve. O diff do contrato
aparece no PR.

### 2. O que o springdoc não sabe, o teste acerta; o record só diz o que é nulo
O `ContratoConfig` (código de teste) torna todo componente de record `required` (o Jackson sempre o escreve),
tira o servidor (porta aleatória), deixa o `JsonNode` do payload como qualquer JSON e usa o nome completo da
classe nos esquemas (`AccountView` existe em mais de um contexto). A **nulidade** é do record:
`@org.jspecify.annotations.Nullable` no componente (`List<@Nullable T>` para o elemento), que o Spring já traz. Ela
vale em `web/`, `application/` e `domain/`: é só metadado de nulidade, sem comportamento, e o domínio continua sem
Spring, Jackson, springdoc nem Swagger. Não há anotação de esquema (`@Schema`) em lugar nenhum. Dinheiro sai como
`number`, nunca `string`. Campo que pode faltar (em vez de ser nulo) é exceção explícita: hoje só o corpo
`CorrectionRequest`, em que ausente não muda e `null` limpa.

### 3. O front gera os tipos do contrato
`npm run api:gerar` (em `front/`) roda o `openapi-typescript` sobre `contrato/openapi.json` e escreve
`front/src/app/api/schema.d.ts`, versionado e fora do ESLint e do Prettier. O `types.ts` virou só o nome curto de
cada tipo (e dos enums) e o que o esquema não tem (o erro da API, o filtro de consulta, o corpo de criar conta, o
enum que o back manda como texto e o `Learned`, que o front monta). O `strictTemplates` e o `tsc` reprovam o front
que usa um campo que sumiu ou mudou de tipo ou de nulidade.

### 4. O CI confere os dois arquivos
O `mvn install` do job `build` já reprova o `openapi.json` desatualizado; o passo seguinte roda
`npm run api:gerar` e `git diff --exit-code` sobre `contrato/` e `schema.d.ts`.

## Consequências
- Mudar uma view do back muda o contrato no mesmo PR, e o front que a usa deixa de compilar até acompanhar.
- Renomear um record aninhado ou mover uma classe de pacote muda o nome do esquema (nome completo) e, com ele, o
  `types.ts`.
- Os comentários de campo do `types.ts` antigo (unidades, sinal, "null = ignorada") saíram: a semântica fica no
  Javadoc dos records, que o esquema não carrega. O que vale para todos os valores está no cabeçalho do `types.ts`.
- O `openapi-typescript` 7 declara TypeScript 5 como peer; o `package.json` tem um `overrides` para usar o 6 do
  projeto, até sair uma versão que o aceite.
- Não cobre o que o esquema não vê: o corpo de erro (`ApiErrorHandler`) e os parâmetros de consulta da busca.
