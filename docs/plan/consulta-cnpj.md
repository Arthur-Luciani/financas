# Consulta de CNPJ do favorecido

Issue: [#95](https://github.com/Arthur-Luciani/financas/issues/95). Decisões:
[ADR-0041](../adr/0041-consulta-de-cnpj.md). Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7
(o Piloto).

O Cofre passa a usar o CNPJ que já guarda do favorecido: junta filiais da mesma empresa na sugestão de juntar,
consulta o CNPJ na BrasilAPI em segundo plano (com a resposta guardada), mostra e propõe o nome do CNPJ, e dá um
palpite de categoria na revisão pelo ramo (a classe do CNAE principal), aprendido das escolhas do usuário. As etapas
andam na branch `entrega/95-consulta-cnpj`, todas com `Revisar: não`; o usuário vê tudo no PR final, com os prints.

**Parada:** o usuário pediu para ser marcado. Toda parada desta entrega (um "Parar se" ou uma decisão que o contrato
não cobre) comenta na issue começando por `@Arthur-Luciani`.

**Fora do escopo:** CPF; lista de intermediários (gateways, carteiras: ADR-0041, item 6); tabela CNAE → categoria;
sugestão de regra ou pré-classificação pelo CNAE; API de reserva; os CNAEs secundários; descrição do CNAE na tela;
`deploy/` e `installer/`.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [Filiais na sugestão de juntar](#1-filiais-na-sugestão-de-juntar) | não |
| 2 | [A consulta em segundo plano](#2-a-consulta-em-segundo-plano) | não |
| 3 | [O nome do CNPJ](#3-o-nome-do-cnpj) | não |
| 4 | [O palpite pelo ramo](#4-o-palpite-pelo-ramo) | não |

## 1. Filiais na sugestão de juntar

**Revisar:** não — é uma sugestão a mais na lista que já existe; o teste de fluxo diz se ela aparece.

### Objetivo
Em O que o Cofre aprendeu, dois favorecidos com o mesmo CNPJ base (8 primeiros dígitos) aparecem um como sugestão de
juntar do outro, com o motivo "mesma empresa", ao lado do "nome cortado pelo banco" de hoje.

### Onde mexe
- `back/src/main/java/dev/financas/classification/domain/payee/PayeeIdentifier.java`: um método que devolve o CNPJ
  base do identificador (`DOCUMENT` com 14 dígitos e sem `*`; vazio nos outros).
- `back/src/main/java/dev/financas/classification/application/payee/ListPayeesUseCase.java`: o `looksSame` ganha o
  caso do mesmo CNPJ base (só entre favorecidos cadastrados: o rascunho `key:` não tem documento);
  `MergeSuggestion` ganha `Reason reason` (`TRUNCATED_NAME`, `SAME_COMPANY`).
- `back/src/main/java/dev/financas/classification/web/payee/PayeeController.java`: a view da sugestão leva o `reason`
  (se a view repassa o `MergeSuggestion` direto, nada a fazer além do contrato).
- `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados.
- `front/src/app/learned/learned-page.html` (e o `.ts` se o texto sair de função): o texto da sugestão pelo motivo.
- Testes: `PayeeIdentifierTest` (ou o teste do domínio de favorecido que existir), `PayeesFlowTest`,
  `learned-page.spec.ts`.
- Docs: `docs/heuristicas.md`, linha "Favorecidos que parecem o mesmo" (o mesmo CNPJ base, citando o ADR-0041);
  `docs/dominio.md` se descreve a sugestão de juntar.

Não mexe: `JoinSuggestions` (é de transações, não de favorecidos), a junção em si (`EditPayeesUseCase`), a resolução.

### Comportamentos
Domínio (TDD): o CNPJ base de `12345678000190` é `12345678`; documento com 11 dígitos (CPF), mascarado (`*`), conta
e nome não têm base.

Fluxo (`PayeesFlowTest`): dois favorecidos cadastrados com CNPJs `12345678000190` e `12345678000270` aparecem um na
lista de sugestões do outro em `GET /api/payees`, com `reason: SAME_COMPANY`; com bases diferentes, não; o par que já
se sugeria pelo nome cortado continua com `TRUNCATED_NAME`. Juntar pelo endpoint de hoje funciona igual.

Spec: com `SAME_COMPANY` o texto é "Parece o mesmo que **{nome}** (mesma empresa pelo CNPJ)."; com `TRUNCATED_NAME`,
o de hoje.

### Decidido
- Os dois motivos ao mesmo tempo: vale `SAME_COMPANY` (é dado, não adivinhação), uma sugestão só por par.
- Só CNPJ completo e sem máscara; CPF nunca.
- Nenhuma dispensa nova: a sugestão de juntar de hoje não tem "não sugerir", e esta segue igual.

### Parar se
- O `MergeSuggestion` for usado por outra tela de um jeito que o campo novo quebre além de recompilar.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado (`mvn test -Dtest=OpenApiContratoTest
  -Dcontrato.atualizar=true` e `npm run api:gerar` em `front/`).
- `node tools/verificar.mjs` verde.
- Prints do `comprovar-pr` de O que o Cofre aprendeu com a sugestão "mesma empresa", se a demonstração tiver um par
  assim; se não tiver, a demonstração ganha um par (dois `PayeeSpec` com a mesma base na `DemoLife`).

### Handoff

- **Feito:** `PayeeIdentifier.companyBase()` (8 primeiros dígitos, só CNPJ completo e sem máscara); `ListPayeesUseCase` sugere juntar
  por CNPJ base com `MergeSuggestion.Reason` (`TRUNCATED_NAME`, `SAME_COMPANY`; os dois motivos valem `SAME_COMPANY`);
  contrato e `schema.d.ts` regenerados; texto "mesma empresa pelo CNPJ" em O que o Cofre aprendeu; linha em
  `docs/heuristicas.md`; na demonstração, o segundo restaurante (`RESTAURANT_2`) virou filial 2 do primeiro
  (`DemoDocuments.cnpj(key, branch)`).
- **Pendente:** nada desta etapa.
- **Decisões:** a sugestão só liga favorecidos cadastrados (o rascunho `key:` não tem documento). `docs/dominio.md` não
  descreve a sugestão de juntar, então não mudou.
- **Pegadinhas:** o banco-modelo do `FlowTest` é compartilhado na classe: nome de conta repetido dá 409. Comentário
  Javadoc em método de classe local reprova o Error Prone (`NotJavadoc`).
- **Pendências descobertas:** nenhuma.

## 2. A consulta em segundo plano

**Revisar:** não — o usuário pediu para seguir direto; o teste de conexão de verdade (no Actions) é o portão da API.

### Objetivo
O Cofre consulta na BrasilAPI, em segundo plano, o CNPJ de cada favorecido que ainda não tem resposta guardada e
guarda nome fantasia, razão social e CNAE principal. Nada aparece na tela nesta etapa.

### Onde mexe
Back (`back/src/main/java/dev/financas/classification/`):

- `domain/company/` (novo, Java puro): o registro da empresa (CNPJ, nome fantasia nulável, razão social, CNAE
  principal de 7 dígitos nulável, quando foi consultado) com `displayName()` (fantasia, senão razão social, pelo
  `DisplayNames`) e `cnaeClass()` (os 5 primeiros dígitos); e o "não existe" guardado.
- `application/company/` (novo): o port do registro de empresas (achou / não existe / indisponível), o port do
  repositório do cache, e o caso de uso da rodada: os CNPJs dos favorecidos (identificador `DOCUMENT`, 14 dígitos, sem
  `*`) sem resposta guardada, até `MAX_PER_ROUND = 30`, um de cada vez; grava "achou" e "não existe"; no
  "indisponível", para a rodada sem gravar.
- `infra/company/` (novo): o cliente da BrasilAPI (`java.net.http.HttpClient`, como o `PluggyClient`; URL em
  `cofre.cnpj.base-url`, padrão `https://brasilapi.com.br`; `User-Agent` com o nome do Cofre; pausa entre consultas em
  `cofre.cnpj.pause`, padrão `PT2S`), o tradutor do JSON (`razao_social`, `nome_fantasia`, `cnae_fiscal`), o
  repositório JDBC e o agendador (`@Scheduled`, `cofre.cnpj.initial-delay` padrão `PT1M`, `cofre.cnpj.interval`
  padrão `PT1H`, desligado por `cofre.cnpj.enabled=false`).
- `back/src/main/resources/db/cofre/V12__…sql` (nova): a tabela do cache (o CNPJ como chave, achou ou não, os campos,
  o instante da consulta como texto).
- Demonstração: `boot/infra/demo/DemoEnvironment.java` força o cliente desligado (sem rede); um registro fictício do
  perfil `demo` responde pelos `PayeeSpec` com CNPJ da `boot/domain/demo/DemoLife.java`, que ganham nome fantasia e
  CNAE fictícios (pelo menos dois favorecidos de empresa na mesma classe, para a etapa 4 ter o que mostrar).
- Testes: `FlowTest` (constante nova `cofre.cnpj.enabled=false` na lista de propriedades) e os contextos fora dele que
  repetem as propriedades (o `UndoPropertyTest` e os que acharem por `NO_SYNC`); o domínio (`domain/company`); o
  tradutor com fixtures em `back/src/test/resources/brasilapi/` (dados fictícios no formato da BrasilAPI: achou, sem
  nome fantasia, sem CNAE); um registro falso para o fluxo; o caso de uso por fluxo; o `ArchitectureTest` se a regra
  de quem lê a máquina pedir; o `DemoEnvironmentTest`.
- O teste de conexão de verdade: um teste em `back/src/test/java/.../classification/infra/company/` marcado com
  `@Tag("externo")`, que o `mvn install` **não** roda (o `pom.xml` exclui o grupo), e o workflow
  `.github/workflows/brasilapi.yml`: `workflow_dispatch` e `pull_request` com `paths` no pacote `infra/company`, no
  teste e no próprio workflow; roda só esse teste, nos mesmos runners do `ci.yml` (`vars.RUNNER_LINUX`).
- Docs: `docs/dominio.md` (a tabela nova e a consulta), `docs/operacao.md` (a consulta: o que sai da máquina, as
  propriedades, o workflow de conexão), `CLAUDE.md` (a lista de "teste nenhum chama …" ganha a BrasilAPI, com a
  exceção do teste `externo`).

Não mexe: `sources` e o `SyncScheduler`; o histórico (a resposta é fato externo, sem lote); as telas; o
`CategoryGuesses`; o "Padronizar nomes".

### Comportamentos
Domínio (TDD): `displayName()` usa a fantasia, ou a razão social sem fantasia (fantasia em branco conta como sem);
`cnaeClass()` de `5611203` é `56112`; CNAE nulo dá classe vazia; CNPJ que não tem 14 dígitos é recusado.

Tradutor (fixtures): a resposta com tudo; sem `nome_fantasia` (nulo ou `""`); `cnae_fiscal` numérico vira 7 dígitos
com zero à esquerda (`111301` → `0111301`); 404 é "não existe"; 429, 5xx e erro de rede são "indisponível".

Fluxo (registro falso, rodada chamada direto pelo caso de uso): com três favorecidos de CNPJ, a rodada consulta os
três e grava; a segunda rodada não consulta ninguém; o "não existe" fica guardado e não volta; um "indisponível" no
segundo para a rodada, o terceiro não é consultado, e a rodada seguinte retoma; favorecido sem documento, com CPF ou
mascarado não é consultado; mais de 30 pendentes, só 30 por rodada. Desfazer o último lote não toca a tabela.

Demonstração (`DemoEnvironmentTest`): o perfil `demo` deixa o cliente da BrasilAPI desligado e o registro fictício
responde.

Conexão de verdade (`@Tag("externo")`): consulta `00000000000191` (Banco do Brasil, empresa pública) pelo cliente e
tradutor de produção e afirma que achou, com razão social e CNAE de 7 dígitos (a forma, não os valores).

### Decidido
- Tudo do ADR-0041 (onde mora, quando consulta, BrasilAPI só, sem lote, CPF fora): decidido com o usuário.
- O nome do pacote é `company` (o código é em inglês); a sessão escolhe os nomes das classes.
- Teto de 30 por rodada e 2 s entre consultas: a BrasilAPI não publica limite, e com 18 CNPJs a primeira rodada
  resolve tudo; o `PT0S` vale nos testes.
- A pausa e o teto ficam fora do domínio (a pausa no cliente, o teto no caso de uso).
- Resposta guardada não expira (o CNPJ não muda); reconsultar fica para quando o uso pedir.
- O agendador loga uma linha por rodada com o que consultou, e o motivo quando para por indisponível.

### Parar se
- O workflow `brasilapi.yml` falhar no PR desta etapa por causa da API (não do código): a sessão comenta na issue
  (marcando `@Arthur-Luciani`) com o log, porque a conexão de verdade é o que o usuário pediu para ver funcionando.
- A resposta da BrasilAPI no teste de conexão não tiver os campos `razao_social` ou `cnae_fiscal`.
- Alguma regra do `ArchitectureTest` reprovar e a saída não for mover código dentro de `classification`.
- A demonstração precisar falar com a rede para responder.

### Pronto quando
- `cd back && mvn install` verde (sem o teste `externo`).
- O workflow `brasilapi.yml` verde no PR da etapa (o teste de conexão de verdade passou).
- `node tools/verificar.mjs` verde.
- `grep -rn "brasilapi.com.br" back/src/test` só no teste `externo`.

### Handoff

- **Feito:** `domain/company` (`Company`, `CompanyEntry`), `application/company` (port `CompanyRegistry` com `Lookup`
  achou/não existe/indisponível, `CompanyEntryRepository`, `ConsultCompaniesUseCase` com `MAX_PER_ROUND = 30`),
  `infra/company` (`BrasilApiClient`, `BrasilApiTranslator`, `JdbcCompanyEntryRepository`, `CompanyScheduler`); migração
  `V12__consulta_de_cnpj.sql` (tabela `company`); `cofre.cnpj.*` no `cofre.yml`; demonstração com `DemoCompanyRegistry`
  (perfil `demo`, sem a BrasilAPI) e `DemoLife.Registry.companies()` (os dois restaurantes e a entrega na classe 56112);
  o teste `@Tag("externo")` e o workflow `brasilapi.yml`; o `pom.xml` exclui o grupo pela propriedade
  `teste.grupos.excluidos`; docs (`dominio.md`, `operacao.md`, `CLAUDE.md`).
- **Pendente:** o workflow `brasilapi.yml` só roda no PR (a nuvem não alcança a API): é o portão da conexão de verdade → resolvida (verde no PR da etapa, `Pronto quando`).
- **Decisões:** o cliente tem `@Profile("!demo")` e o registro fictício `@Profile("demo")`, em vez de um `@Primary`; a
  demonstração roda o agendador (5 s após a subida, pausa zero) contra o registro fictício. O log só sai em rodada que
  consultou algo. O desfazer não toca `company` porque ela não passa por lote (o teste de fluxo confere a tabela).
- **Decisão extra:** o 400 da BrasilAPI (CNPJ malformado ou de dígito errado) é permanente e conta como "não existe", senão um CNPJ ruim travaria a fila para sempre → resolvida aqui. O agendador do Spring ganhou pool de 2 fios (`spring.task.scheduling.pool.size`) → resolvida aqui.
- **Pegadinhas:** `HealthFlowTest` lista as tabelas e migrações (agora com `company` e V12). Javadoc de `record` aninhado
  precisa de linha-resumo (Error Prone `MissingSummary`). O `DisplayNames` escreve "Ltda", não "LTDA".
- **Pendências descobertas:** nenhuma.

## 3. O nome do CNPJ

**Revisar:** não — o usuário vê nos prints do PR final.

### Objetivo
O nome do CNPJ aparece ao lado do favorecido na revisão e em O que o Cofre aprendeu, e o "Padronizar nomes" o propõe
como apelido para quem não tem apelido.

### Onde mexe
- `classification/application/review/ReviewUseCase.java` e `web/correction/CorrectionController.java`: o `ReviewItem`
  ganha `@Nullable String registryName` (o `displayName()` do registro do CNPJ do favorecido; nulo sem registro).
- `classification/application/payee/ListPayeesUseCase.java` e `web/payee/PayeeController.java`: o `Entry` e o
  `PayeeEntry` ganham o mesmo `@Nullable String registryName`.
- `classification/application/payee/StandardizePayeeNamesUseCase.java`: a proposta usa o nome do CNPJ quando existe
  e difere do nome mostrado; senão, a regra de hoje. O `Proposal` ganha `boolean fromRegistry`.
- `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados.
- Front: `front/src/app/review/review-page.html` (e `.ts`/`.css`), uma linha discreta sob o nome do favorecido:
  "No CNPJ: {nome}"; `front/src/app/learned/learned-page.html`, em "Como aparece no banco", uma linha "No CNPJ" com o
  nome; a lista do "Padronizar" marca "(do CNPJ)" nas propostas com `fromRegistry`.
- Testes: `ReviewFlowTest`, `PayeesFlowTest`, o teste do "Padronizar" (fluxo), `review-page.spec.ts`,
  `learned-page.spec.ts`; a jornada `tools/e2e/padronizar.e2e.mjs` se a demonstração passar a ter proposta do CNPJ.
- Docs: `docs/dominio.md` (o nome do CNPJ e o Padronizar).

Não mexe: a consulta (etapa 2), o `CategoryGuesses`, a resolução, o `DisplayNames`.

### Comportamentos
Fluxo: favorecido com registro guardado devolve `registryName` na revisão e em `GET /api/payees`; sem registro, ou com
"não existe", nulo. O "Padronizar" propõe o nome do CNPJ para o favorecido sem apelido e com registro (com
`fromRegistry: true`), não propõe quando o nome do CNPJ já é o nome mostrado, nunca toca quem tem apelido, respeita
`Payee.MAX_NICKNAME_LENGTH` como hoje, e aplicar grava o apelido num lote que se desfaz.

Specs: a linha "No CNPJ" aparece só com `registryName` e não aparece quando ele é igual ao nome mostrado; "(do CNPJ)"
só com `fromRegistry`.

### Decidido
- Mostrar não grava nada; gravar é só pelo "Padronizar" (lote, prévia), como no ADR-0030.
- O nome passa pelo `DisplayNames` (a razão social vem em maiúsculas).
- Uma linha de texto secundário, no estilo do `hint` que as telas já usam; sem ícone nem cor nova.

### Parar se
- O nome do CNPJ não couber na revisão no celular sem mudar o layout do cartão além de uma linha.
- Algum teste do "Padronizar" de hoje só passar mudando o que afirma.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado; `npm run lint` e `npm run format:check` em `front/`.
- `node tools/e2e/rodar.mjs` verde.
- Prints do `comprovar-pr` (desktop e celular): a revisão com "No CNPJ", O que o Cofre aprendeu com a linha e o
  "Padronizar" com "(do CNPJ)".
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito:** `CompanyNames` (`application/company`, só leitura da resposta guardada: `load()` e `Names.of(Payee)`); `registryName`
  (nulável) no `ReviewItem` da revisão e no `PayeeEntry` de `GET /api/payees`; `StandardizePayeeNamesUseCase` propõe o nome do CNPJ
  (`Proposal.fromRegistry`) para quem não tem apelido, quando ele difere do nome mostrado e cabe em `MAX_NICKNAME_LENGTH`; senão a
  regra das maiúsculas de hoje. Contrato e `schema.d.ts` regenerados. Front: "No CNPJ: …" sob o nome na revisão (`registryOf`),
  linha "No CNPJ" em "Como aparece no banco" de O que o Cofre aprendeu e "(do CNPJ)" na prévia do Padronizar. `docs/dominio.md`.
  `CompanyNameFlowTest` e specs novos.
- **Pendente:** nada. O print da revisão pedia um favorecido cadastrado com CNPJ na fila: a demonstração agora cadastra a Cafeteria Grão Dourado (sem categoria nem regra, com CNPJ no cadastro de empresas fictício) → resolvida aqui (opção A da #95; a jornada da cafeteria passou a esperar a condição "é o cadastrado").
- **Também mudou (sem estar em "Onde mexe"):** `docs/plan/processo.md`, item 8, ganhou a regra "A demonstração é do desenvolvimento" (a etapa muda o cadastro da demo sem pedir licença), pedida pelo usuário na #95 → resolvida aqui; `DemoEnvironment` põe `cofre.cnpj.interval=PT10S` para a consulta fictícia rodar logo na demo → resolvida aqui. As skills `.claude/skills/{etapa,comprovar-pr,preparar}` não receberam a regra (edição negada na sessão) → decisão do usuário, comentário na #95.
- **Decisões:** a faixa do Padronizar só troca o texto quando alguma proposta vem do CNPJ (o texto de hoje fica, e o teste dele
  também). O nome do CNPJ igual ao mostrado não vira proposta com `fromRegistry`: cai na regra das maiúsculas, que se aplica ou não.
  A linha "No CNPJ" da revisão some se o nome é igual ao favorecido ou ao título mostrado.
- **Pegadinhas:** `PayeeEntry` ganhou campo obrigatório no tipo do front: os fixtures de `learned.spec.ts`, `learned-page.spec.ts` e
  `review-page.spec.ts` precisam de `registryName: null`. O Angular colapsa o espaço antes de um `@if` inline (por isso `&nbsp;`
  no "(do CNPJ)" e o texto da faixa montado em `standardizeText`). Criar favorecido de nome em maiúsculas já grava o apelido
  padronizado: os testes que querem "sem apelido" limpam o apelido antes.
- **Pendências descobertas:** `UndoPropertyTest` (`undoingAfterTheSourceRevisedTheFactsTakesBackOnlyTheDecisions`) falhou duas vezes
  seguidas no `mvn install` com um `UndoConflict` de Sincronização e passou depois de apagar o `.jqwik-database`, e na entrega sem esta etapa → #389.

## 4. O palpite pelo ramo

**Revisar:** não — o usuário vê nos prints do PR final.

### Objetivo
Na revisão, a pendente de um favorecido com CNPJ ganha o palpite "mesmo ramo": as categorias dos outros favorecidos
cujo CNAE principal tem a mesma classe (5 dígitos), entre o palpite do próprio favorecido e o de nome parecido.

### Onde mexe
- `back/src/main/java/dev/financas/classification/domain/guess/CategoryGuesses.java`: `Basis` ganha `ACTIVITY`; o
  `of(...)` recebe a classe CNAE de cada CNPJ (um mapa CNPJ → classe, montado na `application` a partir do cache da
  etapa 2); cada grupo guarda a classe do seu favorecido (pelo identificador `DOCUMENT`); `forTransaction` põe os
  palpites de ramo depois dos do favorecido e antes dos de nome parecido. O Javadoc da classe cita o motivo novo.
- `classification/application/review/ReviewUseCase.java`: monta o mapa a partir do repositório do cache.
- `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados (o enum do `basis`).
- `front/src/app/review/guess.ts`: o texto do motivo `ACTIVITY`.
- Testes: `CategoryGuessesTest`, `ReviewFlowTest`, `guess.spec.ts`; a jornada `tools/e2e/revisar.e2e.mjs` se a
  demonstração mostrar o palpite.
- Docs: `docs/heuristicas.md` (linha "Palpite de categoria da revisão": o mesmo ramo, a classe de 5 dígitos, a ordem,
  citando o ADR-0041); `docs/dominio.md` se descreve os palpites.

Não mexe: `RuleSuggestions`, `RuleHints`, a correção, o `Classifier`, a consulta.

### Comportamentos
Domínio (TDD, `CategoryGuessesTest`):

- Dois outros favorecidos da classe 56112 em Alimentação dão o palpite Alimentação com `ACTIVITY`, `count` 2,
  `total` 2 e os nomes como exemplos.
- Classes diferentes (47717 e 47318) não votam uma na outra; o 6º e o 7º dígito não importam (5611201 e 5611203
  votam juntos).
- Um em Alimentação (5 transações) e um em Trabalho (2): os dois palpites, Alimentação primeiro (desempate pelas
  transações); empate também nas transações, o menor id da conta.
- A ordem: os do próprio favorecido, depois os de ramo, depois os de nome parecido, sem repetir conta, no máximo 3.
- Não votam: o próprio favorecido, pessoa, o favorecido com regra para conta sua, o favorecido sem CNPJ ou sem
  registro; a pendente sem CNPJ ou sem registro não tem palpite de ramo.

Fluxo (`ReviewFlowTest`, com registros gravados pelo repositório do cache): a pendente do favorecido de CNPJ recebe o
palpite `ACTIVITY` na fila da revisão.

Spec (`guess.spec.ts`): "Outro favorecido do mesmo ramo ({nome}) está em {categoria}." e "Outros {n} favorecidos do
mesmo ramo ({nomes}) estão em {categoria}.", com a mesma montagem de nomes do nome parecido.

### Decidido
- Tudo do ADR-0041, item 4 (classe de 5 dígitos, só o CNAE principal, votação e desempate do nome parecido, a ordem):
  decidido com o usuário.
- O nome do enum é `ACTIVITY` (atividade econômica); o texto da tela diz "mesmo ramo".
- Sem descrição do CNAE na tela: a etapa 2 não guarda a descrição.

### Parar se
- Algum teste do `CategoryGuesses` de hoje só passar mudando o que afirma.
- O mapa CNPJ → classe não puder chegar ao `CategoryGuesses` sem o domínio depender de `application` ou `infra`.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado.
- `node tools/e2e/rodar.mjs` verde.
- Prints do `comprovar-pr` (desktop e celular) da revisão com o palpite "mesmo ramo" na demonstração.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito:** `Basis.ACTIVITY` no `CategoryGuesses`: `of(classifier, transações, classByCnpj)` (a sobrecarga de dois argumentos segue, com mapa vazio); cada grupo guarda a classe do CNAE do seu favorecido (pelo identificador `DOCUMENT` completo) e `forTransaction` põe o ramo entre o favorecido e o nome parecido, com a votação e o desempate repartidos num `tally` comum. `CompanyNames.activityClasses()` monta o mapa a partir do cache e o `ReviewUseCase` o passa. Front: `guess.ts` ("do mesmo ramo"). Docs: `dominio.md` e `heuristicas.md`. Testes: `CategoryGuessesTest` (6 novos), `CompanyNameFlowTest` (o fluxo mora ali, com os registros do cache, em vez do `ReviewFlowTest`), `guess.spec.ts`. A jornada `revisar.e2e.mjs` não mudou: a demonstração mostra o palpite (prints no PR).
- **Pendente:** nada. O contrato não mudou (o `basis` sai como texto, não como enum, no `openapi.json`) → resolvida aqui.
- **Decisões:** o mapa chega ao domínio como argumento (o domínio não conhece a `application`). A pendente sem favorecido cadastrado não tem ramo (a classe vem do identificador do cadastro, não do documento solto da transação).
- **Pegadinhas:** os testes de fluxo da classe compartilham o banco: documentos de CNPJ repetidos entre testes resolvem para o mesmo favorecido.
- **Pendências descobertas:** nenhuma.
