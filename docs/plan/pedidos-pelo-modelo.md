# Pedidos do email pelo modelo local, e a configuração pela tela Sistema

Issue: [#422](https://github.com/Arthur-Luciani/financas/issues/422). Decisões: [ADR-0044](../adr/0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md)
(substitui em parte o [ADR-0042](../adr/0042-pedidos-do-email.md)). Processo: [`processo.md`](processo.md), itens 4
(contrato e entrega) e 7 (o Piloto).

Os tradutores por loja saem. A busca no Gmail continua a mesma (o valor do gasto numa janela de datas); cada email achado
vira texto, precisa citar o valor do gasto e passa por um modelo local no Ollama, que diz se é pedido e o que foi
comprado. O nome continua entrando sozinho, num lote `ORDERS` que se desfaz. Depois, uma seção **Configuração** na tela
Sistema grava e testa o Pluggy, o Gmail e o modelo, com os segredos só de escrita. As etapas andam na branch
`entrega/422-pedidos-pelo-modelo`.

**Decidido no preparar** (comentário na issue): emails do mesmo pedido com o mesmo nome valem como um (o mais antigo); a
migração apaga os "nada" e "ambíguo" para o modelo buscar de novo; o celular grava e testa como o PC; o endpoint da
cobertura sai; o modelo fica no `email.properties` (chaves `ollama` e `modelo`); o modelo padrão é
`hf.co/prithivMLmods/NuExtract3-GGUF:Q4_K_M`; a sessão escreve o template pela documentação do modelo; na demonstração a
seção aparece sem gravar nem testar; nenhuma etapa com revisão; o checklist juntou "remover" e "leitor" numa etapa só
(sem leitor o app não sobe, e cada etapa termina verde).

**Fora do escopo:** baixar o modelo pela tela; o Ollama no instalador (`deploy/`, `installer/`); modelo por API; a
categoria pelo modelo; o PDF anexo; o "buscar de novo" e a fila ([#421](https://github.com/Arthur-Luciani/financas/issues/421),
que vem depois desta); apagar a pasta `amostras-email` que já existe no PC (o `operacao.md` diz que pode ser apagada).

**Nenhuma etapa fala com o Ollama, o Gmail nem o Pluggy de verdade**: o `FakeOllama` e o `FakeMailbox` nos fluxos, o
`HttpServer` do JDK para o cliente HTTP do Ollama (como o `FakePluggy` e o `BrasilApiClientTest`). A
qualidade da leitura nos emails reais é conferida pelo usuário no PC, no PR final.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [O leitor pelo modelo local](#1-o-leitor-pelo-modelo-local) | não |
| 2 | [A API de configuração](#2-a-api-de-configuração) | não |
| 3 | [A seção Configuração no Sistema](#3-a-seção-configuração-no-sistema) | não |
| 4 | [Docs e operação](#4-docs-e-operação) | não |

## 1. O leitor pelo modelo local

**Revisar:** não — decidido com o usuário: os fluxos com o `FakeOllama` dizem se a leitura e a limpeza estão certas, e a
qualidade real se vê no PC, no PR final.

### Objetivo
Os pedidos do email passam a ser lidos por um modelo local no Ollama: o email que cita o valor do gasto e que o modelo
diz ser pedido dá o nome à transação. Os tradutores, o fallback, os layouts e a cobertura somem. Sem Ollama, nada muda
para quem usa além de não haver nome de pedido.

### Onde mexe
Back (`back/src/main/java/dev/financas/classification/`):

- `domain/order/`:
  - `Order`: fica só com a data e os itens (`Order(LocalDate date, List<String> items)`); sai a loja, o número, o total,
    a parcela e o `costs`. Pedido sem item é recusado no construtor (o modelo que diz "é pedido" sem itens não dá nome).
    `name()` não muda.
  - `ReadOrder`: o pedido, o leitor (o nome do modelo, no lugar do tradutor), o `Message-ID` e a data de envio do email;
    sai o `layout`.
  - `AmountInText` (novo, Java puro): o valor aparece no texto? As grafias "42,90" e, de mil para cima, "1.169,99" e
    "1169,99", com `R$` ou sem, e sem dígito, ponto ou vírgula colado antes nem dígito depois ("142,90" não cita
    "42,90"). Leva `Heurística: … (docs/heuristicas.md)` no Javadoc.
  - `OrderMatching.match`: recebe o valor e os pedidos que já passaram pelas duas provas; sem nenhum, nada; todos com o
    mesmo `name()`, achou com o de envio mais antigo (empate na data: o menor `Message-ID`); nomes diferentes, ambíguo.
    `resolve` (a disputa entre transações pelo mesmo `Message-ID`) não muda. O Javadoc da heurística é reescrito.
  - `SearchOutcome` e `Claim` não mudam.
- `application/order/`:
  - `OrderModel` (port novo, no lugar do `OrderReader`): `extract(String text)` devolve `Extracted(boolean order,
    List<String> items)` ou `Failed(String reason)` (Ollama fora, modelo ausente, tempo esgotado). O nome do modelo vem
    de `name()`, para o `ReadOrder`.
  - `MailMessage`: o `html` vira `text` (o texto já convertido pela caixa de entrada).
  - `SearchOrdersUseCase`: para cada email (fora o `ignorar` e o sem `Message-ID`), primeiro `AmountInText`; só o que
    cita o valor vai ao `OrderModel`; `Extracted` com `order = true` e itens vira `ReadOrder`; `Failed` encerra a rodada
    como a falha da caixa (`stoppedBy`, `more = false`, nada da transação em curso é gravado; o que já foi resolvido
    antes na rodada é gravado); exceção ao ler um email vai para o log e o email não vale. Sai o `LayoutLog`.
  - `OrderSettings.Search`: ganha o endereço do Ollama e o nome do modelo (`ollama`, `modelo`; padrões abaixo).
  - Saem `OrderReader`, `LayoutLog` e `OrderCoverageUseCase`.
- `infra/order/`:
  - `MailText` (novo): HTML → texto pelo Jsoup: blocos e `<br>` viram quebra de linha; o conteúdo de um `<sup>` logo
    depois de um dígito ganha uma vírgula antes; espaços normalizados (inclusive o não separável); corte em
    `MAX_CHARS = 12_000`. O `ImapMailbox` passa a montar o `MailMessage` com `MailText.of(html)` (o texto puro entra
    como está).
  - `OllamaOrderModel` (novo, implementa `OrderModel`): `POST {ollama}/api/generate` pelo `java.net.http.HttpClient`,
    com `model`, `prompt` (o template e o texto), `stream: false` e `options.temperature: 0`; lê o `response` como
    JSON: `é pedido` e `itens`. Tempo: 5 s para conectar, 120 s para a resposta (a primeira carrega o modelo). Conexão
    recusada, tempo esgotado, HTTP fora de 200 (o 404 de modelo ausente diz "o modelo X não está baixado: rode `ollama
    pull X`") viram `Failed`; resposta que não é o JSON esperado vira `Extracted(false, [])` com um aviso no log. O
    texto do email nunca vai para o log. Leva `Heurística: … (docs/heuristicas.md)` no Javadoc (o "é pedido").
  - `EmailSettings`: lê `ollama` (padrão `cofre.email.ollama-default`) e `modelo` (padrão `cofre.email.model-default`);
    endereço do Ollama fora da própria máquina é ignorado com um aviso no log e vale o padrão.
  - `JdbcOrderSearchRepository`: lê e grava as colunas que ficam (abaixo).
  - Saem `GenericOrderReader`, `GooglePlayTranslator`, `IngressoTranslator`, `MercadoLivreTranslator`,
    `ShopifyTranslator`, `SymplaTranslator`, `VtexTranslator`, `OrderTranslator`, `TranslatingOrderReader`,
    `ReceiptText`, `LayoutSignature`, `LayoutSkeleton`, `JdbcLayoutLog`.
- `web/order/OrderController.java`: sai (era só a cobertura).
- `back/src/main/resources/db/cofre/V16__pedidos_pelo_modelo.sql` (nova): `DELETE FROM order_search WHERE result IN
  ('NOTHING', 'AMBIGUOUS')`; `DROP TABLE order_email`; `DROP INDEX` e `DROP COLUMN` de `store`, `order_number`,
  `total`, `installment` e `layout`; `RENAME COLUMN translator TO reader`. O comentário do topo diz o porquê (#422,
  ADR-0044).
- `back/src/main/resources/cofre.yml`: o bloco `cofre.email` ganha `ollama-default: http://localhost:11434` e
  `model-default: hf.co/prithivMLmods/NuExtract3-GGUF:Q4_K_M`, com o comentário; o comentário do bloco diz o modelo.
- `back/src/main/java/dev/financas/boot/infra/demo/DemoOrders.java`: implementa `OrderModel` no lugar do `OrderReader`
  (o texto do email fictício cita o valor e os itens; o modelo fictício devolve o pedido pelo texto), e a demonstração
  continua dando nome aos dois gastos.
- Testes:
  - domínio (TDD): `AmountInTextTest`, `OrderMatchingTest` reescrito, `OrderPropertyTest` (o invariante de no máximo uma
    transação por `Message-ID` continua), o `Order` sem item recusado;
  - `MailTextTest` (HTML inline no teste: `<sup>`, `<br>`, tabela, espaço não separável, corte);
  - `OllamaOrderModelTest` com o `HttpServer` do JDK (resposta boa, JSON estranho, 404, 500, tempo
    esgotado com tempo curto injetado pelo construtor de teste);
  - `FakeOllama` (novo, em `back/src/test/java/dev/financas/classification/infra/order/`): responde por trecho do
    texto (`when("Você comprou", true, "Fone de ouvido")`), ou falha (`down()`), e conta as chamadas;
  - `FakeMailbox`: deixa de ler `.eml`; as mensagens entram pelo teste (`add(remetente, assunto, data, Message-ID,
    texto)`);
  - fluxos: `OrderSearchFlowTest`, `OrderNamesFlowTest` e `OrderSearchWorkerFlowTest` adaptados ao `FakeOllama`;
    sai o `OrderLayoutFlowTest`; um fluxo da migração V16 (banco com linhas de V13 a V15 → os "achou" e o `named_at`
    ficam, os "nada" e "ambíguo" somem, `order_email` sumiu), no padrão do `PayeeTableRecreationTest` (Flyway até a V15, linhas, depois a V16);
  - `FlowTest`: `NO_OLLAMA = "cofre.email.ollama-default=http://127.0.0.1:9"` na lista, e no `PropertyContext`;
  - saem `GenericOrderReaderTest`, `LayoutSkeletonTest`, `MercadoLivreTranslatorTest`, `StoreTranslatorsTest` e todo
    `back/src/test/resources/pedidos/`. `GmailQueryTest` fica.
- Docs: `docs/heuristicas.md` (sai a linha do fallback; "Pedido do email casado por valor e data" é reescrita para o
  valor no texto e o mesmo nome; linha nova "Email é pedido, pelo modelo local" com `OllamaOrderModel` e o ADR-0044);
  `docs/dominio.md` (o parágrafo da busca de pedidos e a linha da V16 na tabela das migrações); o ADR-0044 vira
  `aceito` e o ADR-0042 vira `substituido-em-parte` com `substituido-por: [44]` e a frase no Status;
  `docs/adr/README.md` com os dois status.

Não mexe: a busca no Gmail (`GmailQuery`, a janela, o `ignorar`); `ApplyOrderNamesUseCase` (fora a adaptação ao
`Order` novo); o `OrderSearchWorker` (fora o log da parada, que já diz o motivo); `sources`; o front (o
`schema.d.ts` só perde os tipos da cobertura).

### Comportamentos
Domínio (TDD): `AmountInText` acha "42,90" em "Total: R$ 42,90", em "R$42,90" e no fim da linha; não acha em "142,90",
"42,901" nem "4.290,00"; de mil para cima, acha "1.169,99" e "1169,99". `match`: nenhum, nada; dois emails com o mesmo
nome, achou com o mais antigo; empate na data, o menor `Message-ID`; nomes diferentes, ambíguo. Invariante (jqwik): cada
`Message-ID` fica com no máximo uma transação no "achou".

`MailText`: "R$ 37<sup>48</sup>" vira "R$ 37,48"; "<sup>1</sup>" depois de letra fica como está; `<br>` e `<p>` viram
quebra; o texto passa de 12 000 caracteres e é cortado.

`OllamaOrderModel`: a resposta `{"é pedido": "sim", "itens": ["Fone de ouvido com fio"]}` (no formato que o template
define) vira `Extracted(true, [..])`; JSON que não é o esperado vira `Extracted(false, [])`; 404 vira `Failed` com o
`ollama pull`; 500, conexão recusada e tempo esgotado viram `Failed`.

Fluxos (`FakeMailbox` + `FakeOllama`):
- um gasto de R$ 42,90 com um email que cita "42,90" e que o modelo diz ser pedido: "achou", e a transação ganha o
  nome do item num lote `ORDERS` que o Histórico desfaz;
- o modelo diz que não é pedido (aviso de Pix, falha de pagamento, promoção): "nada", sem nome;
- o email não cita o valor: o modelo nem é chamado (`FakeOllama` com zero chamadas) e o resultado é "nada";
- três emails do mesmo pedido com o mesmo nome: "achou", com o `Message-ID` do mais antigo; dois emails com nomes
  diferentes: "ambíguo";
- Ollama fora (`down()`): nada é gravado para o gasto, o log diz o motivo, e a rodada seguinte, com o Ollama de volta,
  grava "achou";
- a transação com nome dado pela pessoa nunca é renomeada;
- o remetente em `ignorar` não chega ao modelo;
- a receita e a transferência não são buscadas (como hoje);
- `GET /api/orders/coverage` responde 404.

### Decidido
- A ordem das provas: o valor no texto antes do modelo, porque o modelo custa uns 9 s por email e o texto é de graça.
- "Mesmo nome" é `Order.name()` igual (o primeiro item e o "e mais N"), não a lista de itens inteira: é o que vira o
  título.
- O template é JSON no formato do NuExtract (os campos `é pedido`, uma escolha entre "sim" e "não", e `itens`, uma lista
  de texto), escrito pela sessão a partir do model card do NuExtract 3 (`numind/NuExtract3` no Hugging Face). O que o
  template diz que é pedido: confirmação de compra ou de pagamento de um pedido; não é pedido: aviso de envio sem itens,
  aviso de Pix, falha de pagamento, promoção, newsletter. Fica numa constante da classe, com o comentário do porquê.
- O texto convertido vai inteiro (até o corte) ao modelo; o assunto vai na primeira linha.
- O endereço do Ollama só vale na própria máquina: o texto do email nunca sai do PC (ADR-0044, item 1).
- A falha do modelo (Ollama fora, modelo ausente) para a rodada como a falha da caixa, e o próximo evento retoma: é o
  que o ADR-0043 já faz para o Gmail.
- A migração apaga os "nada" e "ambíguo" e não mexe nos "achou" nem no `named_at`: o nome já dado não é refeito.
- O `reader` dos resultados antigos fica com o nome do tradutor que leu; os novos levam o nome do modelo.

### Parar se
- O model card do NuExtract 3 não puder ser lido nesta sessão ou não disser o formato do template (sem ele, o template
  seria chute: pergunte na issue com o que achou).
- O SQLite do `sqlite-jdbc` do `pom.xml` não fizer `DROP COLUMN` numa coluna com índice depois de apagar o índice
  (a saída seria recriar a tabela: é decisão do usuário, por mexer em dado).
- O `ArchitectureTest` reprovar `classification` falando HTTP com o Ollama (o `BrasilApiClient` já faz o mesmo em
  `classification/infra`; se a regra não aceitar, pare em vez de mudar a regra).
- Algum teste de outro contexto depender dos tradutores, das fixtures `.eml` ou da cobertura.

### Pronto quando
- `cd back && mvn install` verde (ArchUnit, `NullableDaApiTest`, os fluxos acima), com o contrato regenerado
  (`mvn test -Dtest=OpenApiContratoTest -Dcontrato.atualizar=true` e, em `front/`, `npm run api:gerar`).
- `node tools/verificar.mjs` sem apontamentos (heurísticas no mapa, ADRs com o status certo).
- Nenhum arquivo com `Translator`, `Layout` ou `GenericOrderReader` em `classification/*/order`, nenhum
  `back/src/test/resources/pedidos/`, e nenhum `/api/orders/coverage` no `contrato/openapi.json`.
- A demonstração (`java -jar back/target/financas.jar --spring.profiles.active=demo`) ainda dá nome aos dois gastos dos
  pedidos fictícios.

### Handoff

**Feito:** o leitor pelo modelo local. `Order` ficou com data e itens; `AmountInText`, `OrderMatching.match(reads)`, `OrderModel` (port) e `OllamaOrderModel` (`/api/generate`, `format: json`, temperatura 0, 5 s/120 s); `MailText` (Jsoup, `<sup>` vira vírgula, corte em 12 000); `EmailSettings` lê `ollama` e `modelo` (endereço fora da máquina é ignorado com aviso); V16 (apaga NOTHING/AMBIGUOUS, derruba `order_email` e as colunas, `translator` vira `reader`); saíram tradutores, esqueletos, cobertura, `.eml`; `DemoOrders` virou o modelo da demonstração; contrato e `schema.d.ts` regenerados; ADR-0044 aceito, ADR-0042 substituído em parte; `heuristicas.md` e `dominio.md`. `mvn install` verde (1266 testes), front verde, `verificar.mjs` sem apontamentos.

**Decisões:**
- `OrderMatching.match` recebe só os pedidos (o valor já foi conferido antes, em `AmountInText`), não o valor: ele ficaria sem uso.
- `OrderSettings.Search` não ganhou `ollama`/`modelo`: o `OllamaOrderModel` lê o `EmailSettings.model()` a cada chamada; o caso de uso não precisa deles.
- O prompt é as instruções + `### Template:` + `### Text:` (o model card só mostra o uso por `chat_template_kwargs` do vLLM; o Ollama com GGUF recebe o texto pelo `prompt`). **Conferir à mão no PC**: se o GGUF pedir outro formato, é só `OllamaOrderModel.prompt`.
- O assunto vai na primeira linha do texto e também conta para o valor no texto.

**Pegadinhas:** o `ImapMailbox.html()` virou `text()` (devolve o texto já convertido); o `FakeMailbox` agora recebe as mensagens por `add(...)`; o remetente `banco.example` do `ignorar` dos fluxos barra qualquer email com esse domínio.

**Pendências (do `/code-review`):**
- corrigidos aqui: `num_ctx: 8192` na chamada; o modelo lê cada `Message-ID` uma vez por rodada; o `<sup>` só ganha vírgula com dois dígitos; anexo não é corpo no `ImapMailbox`; `ollama=localhost:11434` sem esquema vale → resolvida aqui.
- resposta do modelo que não é o JSON esperado vira "não é pedido" (e o gasto fica "nada"), como o contrato manda → descartada (decidido no contrato; o log avisa).
- o valor depois do corte de 12 000 caracteres não é achado → descartada (o modelo também não o veria).
- nomes que o modelo escreve diferente em emails do mesmo pedido dão "ambíguo" → descartada (é a regra decidida no preparar; a qualidade se vê à mão no PC).
- os "achou" antigos ficam com o leitor do tradutor → descartada (decidido: a migração só apaga "nada" e "ambíguo").
- `docs/operacao.md` e `CLAUDE.md` ainda falam dos tradutores → resolvida na etapa 4.

## 2. A API de configuração

**Revisar:** não — decidido com o usuário; os fluxos afirmam que nenhum segredo volta.

### Objetivo
O back passa a mostrar, gravar e testar a configuração do Pluggy, do Gmail e do modelo local, gravando os mesmos
arquivos de hoje. Nenhum segredo sai do servidor.

### Onde mexe
`sources` (o Pluggy):

- `sources/application/connection/`: o port `PluggySettingsStore` (o estado sem segredo: `clientId`, se o
  `clientSecret` está configurado, `itemId`, `since`, o caminho do arquivo e se as credenciais vêm das variáveis de
  ambiente; gravar) e o caso de uso `PluggySettingsUseCase` (ler, gravar com validação, testar).
- `sources/infra/pluggy/PluggySettings.java` (ou classe nova ao lado): grava o `pluggy.properties`; o teste chama o
  `POST /auth` pelo `PluggyClient` com as credenciais gravadas (um método novo, `authenticate()`, que não guarda a
  `apiKey` de quem já está em uso) e traduz a recusa (400/401/403: "O Pluggy recusou o clientId ou o clientSecret") e a
  rede ("Não foi possível falar com o Pluggy: …").
- `sources/web/connection/ConnectionSettingsController.java` (novo): `GET` e `PUT /api/connections/settings`,
  `POST /api/connections/settings/test`.

`classification` (o Gmail e o modelo):

- `classification/application/order/`: o port `EmailSettingsStore` (o estado sem segredo: `usuario`, se a `senhaDeApp`
  está configurada, `desde`, `ignorar`, `ollama`, `modelo`, o caminho do arquivo; gravar) e o caso de uso
  `EmailSettingsUseCase` (ler, gravar, testar o Gmail, o Ollama e o modelo). O teste do Gmail usa um método novo do
  port `Mailbox`, `check()` (login e a pasta "Todos os e-mails"); o do Ollama e o do modelo, um método novo do
  `OrderModel`, `check()` (`GET {ollama}/api/tags`: responde? o modelo está na lista?).
- `classification/infra/order/EmailSettings.java`: grava o `email.properties`; `ImapMailbox.check()`;
  `OllamaOrderModel.check()`.
- `classification/web/order/OrderSettingsController.java` (novo): `GET` e `PUT /api/orders/settings`,
  `POST /api/orders/settings/test/{item}` com `item` = `gmail`, `ollama` ou `modelo`.

Demonstração: `boot/infra/demo/DemoSettings.java` (novo, `@Primary` e `@Profile(DemoEnvironment.PROFILE)`, como o
`DemoOrders`), que implementa os dois `*SettingsStore` para gravar e testar lançando `IllegalStateException("Na
demonstração nada é gravado nem testado.")` (o `ApiErrorHandler` já responde 409 `CONFLICT`); o estado vem dos arquivos
`sem-credenciais` da demo (não configurado).

Contrato: `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados.

Docs: `docs/dominio.md` (os endpoints da configuração, onde o domínio já descreve a API dos pedidos e das conexões).

Não mexe: a leitura dos arquivos pelo `SyncScheduler` e pela rodada (continuam relendo a cada vez); o front; o
`HostFilter`.

### Comportamentos
Fluxos via HTTP (`FlowTest`, arquivos de configuração na pasta temporária do teste):

- `GET` sem arquivo: tudo vazio, segredo "não configurado", e o caminho do arquivo;
- `PUT` com usuário e senha de app grava o `email.properties`; o `GET` seguinte mostra o usuário e "configurado", e o
  **corpo de nenhuma resposta** (GET, PUT, test) contém a senha (o teste procura o texto da senha no corpo cru);
  o mesmo para o `clientSecret` do Pluggy;
- `PUT` com a senha vazia ou ausente mantém a gravada; `PUT` com `""` em `usuario` apaga o usuário;
- `PUT` preserva no arquivo as chaves que a tela não conhece;
- `PUT` com `desde` que não é data ISO, `ollama` fora da própria máquina (`http://exemplo.com:11434`) ou `modelo`
  vazio responde 400 com a mensagem em português, e nada é gravado;
- `PUT` com `Content-Type: text/plain` responde 415 (o navegador não manda JSON entre origens sem preflight);
- `POST .../test/ollama` com o `FakeOllama` no ar: ok; fora: não ok com a mensagem; `.../test/modelo` com o modelo
  ausente: não ok com o `ollama pull`; `.../test/gmail` com o `FakeMailbox` que recusa o login: não ok com a mensagem;
  o teste responde 200 com `{ok, message}` (falha do teste não é erro da API);
- `POST /api/connections/settings/test` contra um Pluggy falso (o `FakePluggy` ou um servidor de teste) com credencial
  recusada: não ok com a mensagem;
- com as credenciais do Pluggy nas variáveis de ambiente, o `GET` diz que vêm do ambiente;
- na demonstração (`DemoEnvironmentTest` ou fluxo com o perfil `demo`): `PUT` e `test` respondem 409 com "Na
  demonstração nada é gravado nem testado.", e nenhum arquivo é criado.

Unidade: o `toString` dos records com segredo não mostra o segredo; a gravação é atômica (arquivo temporário na mesma
pasta e `move` com `ATOMIC_MOVE`), e uma falha no meio deixa o arquivo antigo.

### Decidido
- Segredo só de escrita: o `GET` diz só `configured: true|false`; campo de segredo nulo ou vazio no `PUT` mantém o
  gravado. Para apagar o segredo, apaga-se o arquivo (como hoje) — a tela não tem "apagar senha".
- O `PUT` reescreve o arquivo inteiro pelo `Properties` (as chaves desconhecidas ficam; os comentários do arquivo
  feito à mão se perdem, e o `operacao.md` avisa na etapa 4).
- O teste usa o que está **gravado**, não o que está no formulário: a tela grava antes de testar (etapa 3).
- Todo componente do record de entrada leva `@Nullable` (CLAUDE.md); quem recusa o inválido é o caso de uso.
- O celular grava e testa como o PC (ADR-0044, item 2): sem checagem de origem além do `HostFilter` e do JSON.
- Cada contexto tem o seu controller (`sources` o Pluggy, `classification` o email e o modelo): nenhuma dependência
  nova entre contextos.
- Variáveis de ambiente do Pluggy continuam valendo antes do arquivo (`PluggySettings`); o `PUT` grava o arquivo mesmo
  assim, e o estado diz que o ambiente manda.

### Parar se
- A gravação no `C:\ProgramData\Domus\Cofre\dados` pedir mudança de ACL ou do serviço (`deploy/`): isso não anda no
  Piloto.
- O `PluggyClient` não permitir autenticar sem mexer no cache da `apiKey` usada pela sincronização.
- Responder o teste do Gmail pedir uma conexão IMAP que fique aberta além do teste.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado (`OpenApiContratoTest -Dcontrato.atualizar=true` e
  `npm run api:gerar`), `NullableDaApiTest` e ArchUnit sem regra mudada.
- O fluxo que procura os segredos no corpo de todas as respostas passa.
- `node tools/verificar.mjs` sem apontamentos.

### Handoff

**Feito:** a API de configuração. Pluggy: `PluggySettingsStore` (port), `PluggySettingsUseCase`, `PluggySettingsFile` (grava o `pluggy.properties`), `PluggyClient.authenticate()` (extraí `requestKey()`; a `apiKey` em uso não é tocada) e `ConnectionSettingsController` (`GET`/`PUT /api/connections/settings`, `POST .../test`). Email e modelo: `EmailSettingsStore` (port, implementado pelo `EmailSettings`), `EmailSettingsUseCase`, `OrderSettingsController` (`GET`/`PUT /api/orders/settings`, `POST .../test/{gmail|ollama|modelo}`), `Mailbox.check()` (`ImapMailbox`), `OrderModel.checkServer()`/`checkModel()` (`OllamaOrderModel`, `GET /api/tags`), `SettingsCheck` e `OllamaAddress`. Demonstração: `DemoPluggySettings`, `DemoEmailSettings` e os `check` do `DemoOrders` (409 "Na demonstração nada é gravado nem testado."). Fluxos com os segredos procurados no corpo de GET/PUT/test, 415, 400, preservação de chaves, ambiente e demonstração; unidades do `toString`, da gravação atômica e dos checks do Ollama. Contrato, `schema.d.ts` e `docs/dominio.md` atualizados. `mvn install` verde (1292 testes), `verificar.mjs` sem apontamentos.

**Decisões:**
- `null` mantém qualquer campo do `PUT`; `""` apaga a chave (exceto `model`, vazio dá 400, e os segredos, que vazios mantêm).
- O estado do email mostra o `ollama` e o `model` que valem (os do arquivo ou os padrões), com o esquema `http://` acrescentado; a tela grava o que mostra.
- O `PUT` e o teste passam por `ensureEditable()` do store, que a demonstração faz lançar; assim o 409 não depende do caso de uso saber da demonstração.
- A mensagem de recusa do Pluggy ficou "O Pluggy recusou as credenciais (clientId ou clientSecret)", valendo para a sincronização também.
- Cada contexto tem a sua cópia de `AtomicProperties` (sem pacote compartilhado entre contextos, o ArchUnit não deixa).
- O endereço do Ollama sem esquema (`localhost:11434`) agora ganha `http://` em `EmailSettings.model()`; antes a URI saía inválida.

**Pegadinhas:** o `FlowTest` aponta o arquivo de credenciais do Pluggy para um `target/` compartilhado e o do email para o `~/.financas`; os fluxos que gravam trocam os dois por arquivos na pasta temporária do teste (`cofre.pluggy.credentials-file` e `cofre.email.credentials-file`).

**Pendências:**
- (`/code-review`) `save()` do email partia de arquivo vazio se a leitura falhasse e apagaria a senha → resolvida aqui (agora recusa); os `POST .../test` não exigiam JSON e um site aberto no navegador poderia disparar logins → resolvida aqui (`consumes` JSON); a troca atômica no Windows falha com `AccessDeniedException` se outra thread lê o arquivo → resolvida aqui (até 5 tentativas); o teste do Pluggy com variáveis de ambiente testa as do ambiente → resolvida aqui (a mensagem diz isso); o wrapper `EmailSettings.isLocal` → resolvida aqui (removido).
- `model` vazio dá 400 em vez de voltar ao padrão → descartada (decidido no contrato: "modelo vazio responde 400").
- `AtomicProperties` duplicada em `sources` e `classification` → descartada (sem pacote compartilhado entre contextos, o ArchUnit não deixa).
- `isLocal` é textual e recusa formas raras (`localhost.`, `0:0:0:0:0:0:0:1`) → descartada (recusar é o lado seguro: o texto do email não pode sair do PC).
- `clientId`/`clientSecret` aceitam qualquer texto → descartada (o botão Testar mostra a recusa; o contrato valida só o `desde`).
- o estado do email mostra o `ollama` com `http://` mesmo que o arquivo guarde sem → descartada (a tela grava o que mostra, que vale igual).
- o teste do Gmail com o IMAP de verdade só se vê à mão no PC (o `ImapMailbox.check()` não tem teste automático, como o `search`) → descartada (teste nenhum chama o Gmail; conferido na etapa de conferência manual do PR final).
- o teste do Pluggy só autentica; não lê o item → descartada (o contrato manda só o `POST /auth`).

## 3. A seção Configuração no Sistema

**Revisar:** não — decidido com o usuário; o PR leva os prints da seção (`comprovar-pr`).

### Objetivo
Na tela Sistema, uma seção **Configuração** grava e testa o Pluggy, o Gmail e o modelo local, sem abrir arquivo nenhum.

### Onde mexe
- `front/src/app/system/settings-section.{ts,html,css,spec.ts}` (novo): os três cartões; o serviço HTTP da seção (no
  mesmo arquivo ou em `settings-store.ts`), com os tipos do `schema.d.ts` (`front/src/app/api/types.ts`).
- `front/src/app/system/system-page.ts` e `.html`: `{ id: 'configuracao', shortcut: 'Configuração', title:
  'Configuração' }` em `SYSTEM_SECTIONS`, logo depois de `conexao`, e o `@case`; `system-page.spec.ts`.
- `front/src/app/connection/connections-section.html`: o aviso "sem credencial" passa a mandar para
  `/sistema#configuracao` no lugar de ensinar o arquivo; `connections-section.spec.ts`.
- `tools/e2e/configuracao.e2e.mjs` (novo): a jornada na demonstração.

Não mexe: o back (fora correção pequena que a tela revelar, ADR-0034); as outras seções.

### Comportamentos
Specs (Vitest):

- cada cartão mostra "configurado" ou "não configurado" pelo `GET`; o campo de segredo vem vazio, com o texto de
  ajuda "Configurado. Deixe vazio para manter." quando há segredo;
- Gravar manda só o que mudou do segredo (vazio não manda) e mostra o erro 400 junto do campo ou no topo do cartão;
- Testar fica desligado com mudança não gravada (com a dica "Grave antes de testar") e, depois do teste, mostra a
  mensagem de sucesso ou de erro do back;
- na demonstração (o `AppMode.demo`), o cartão mostra o aviso "Na demonstração nada é gravado nem testado." e os botões
  ficam desligados;
- o Pluggy com credencial do ambiente mostra "pelas variáveis de ambiente".

Jornada (`configuracao.e2e.mjs`, sobre a demonstração): abre `/sistema#configuracao`, confere os três cartões contra o
`GET` da API e o aviso da demonstração; o `acessibilidade.e2e.mjs` passa na página Sistema com a seção nova.

### Decidido
- Três cartões na ordem Pluggy, Gmail, Modelo local, no estilo dos cartões da Conexão (`card`, `facts`, `app-tag`,
  `alert`), sem componente visual novo.
- Cada cartão: o título e a etiqueta de estado; os campos (o segredo como `type="password"` com `autocomplete="off"`);
  os botões Gravar e Testar (no Gmail, Testar Gmail; no Modelo local, Testar Ollama e Testar modelo); o resultado do
  teste num `alert` abaixo. Os opcionais (`since`, `desde`, `ignorar`) com a dica do formato.
- No Modelo local, a dica com o comando `ollama pull <modelo>` e que sem o Ollama o Cofre funciona, só sem nome de
  pedido.
- O caminho do arquivo aparece em cada cartão, pequeno (`code.path`), para quem quiser conferir.
- Sem `### Desenho` (CLAUDE.md, #299): a conferência é pelos prints do `comprovar-pr` no PR.

### Parar se
- A seção pedir componente visual que não exista nos cartões do Sistema (um seletor de data próprio, um campo de lista
  com chips): fica para uma issue nova, com o campo de texto simples aqui.
- O `acessibilidade.e2e.mjs` reprovar algo da seção que pedir mudança nas outras seções.

### Pronto quando
- `cd front && npm test`, `npm run lint` e `npm run format:check` verdes; `cd back && mvn install` verde.
- `node tools/e2e/rodar.mjs` verde, com a jornada nova.
- Prints da seção no PR pela demonstração (`node tools/comprovar-pr.mjs`, skill `comprovar-pr`): largura de PC e de
  celular.
- `node tools/verificar.mjs` sem apontamentos.

### Handoff

**Feito:** a seção **Configuração** no Sistema (`front/src/app/system/settings-section.{ts,html,css,spec.ts}`), entre Conexão e Celular: três cartões (Pluggy, Gmail, Modelo local) pelo `GET` das duas APIs, com `SettingsApi` (`api/settings-api.ts`) e os tipos no `api/types.ts`. Segredo `type="password"` que vem vazio ("Configurado. Deixe vazio para manter."), vazio vai como `null`; Gravar mostra o 400 no cartão; Testar fica desligado com mudança não gravada ("Grave antes de testar") e mostra a mensagem do back; Pluggy "pelas variáveis de ambiente"; na demonstração o aviso e os botões desligados. O aviso "sem credencial" da Conexão agora leva a `/sistema#configuracao`. Jornada `tools/e2e/configuracao.e2e.mjs` e a página Sistema na `acessibilidade.e2e.mjs`. Vitest, lint e format verdes.

**Decisões:**
- Gravar no cartão do Gmail manda `ollama`/`model` como `null` (e o do modelo manda `user`/`appPassword`/`since`/`ignore` como `null`): cada cartão grava só o que é dele; como o `PUT` devolve o estado inteiro, os dois cartões do email se reiniciam com ele (edição não gravada no outro cartão se perde).
- Os campos opcionais (`since`, `ignore`) são texto simples com a dica do formato, sem componente novo.

**Pegadinhas:** o teste de uma demonstração nunca roda (botões desligados); a jornada confere só o estado e o aviso.

**Pendências:**
- o aviso de "sem credencial" ensinava o arquivo e as variáveis de ambiente → resolvida aqui (leva à seção).
- (`/code-review`) Enter num campo gravava sem as guardas do botão → resolvida aqui (`canSave`); gravar um cartão do email descartava a edição do outro → resolvida aqui; o `PUT` mandava campos não alterados (podia apagar chave editada à mão) → resolvida aqui (só o que mudou, o resto `null`); o resultado do teste não dizia qual teste o gerou → resolvida aqui (rótulo); "Grave antes de testar" aparecia na demonstração → resolvida aqui.
- carga inicial sem `takeUntilDestroyed` e sem tentar de novo se o `GET` falhar → descartada (as outras seções do Sistema carregam igual; recarregar a página resolve).
- Pluggy "configurado" só pelo segredo, e campos editáveis com credencial do ambiente → descartada (o aviso "pelas variáveis de ambiente" está no cartão, como o contrato manda).
- o bundle inicial passa do orçamento de 550 kB (571 kB) → descartada (o Sistema é carregado sob demanda; o excesso não vem desta etapa).


## 4. Docs e operação

**Revisar:** não — só docs; o que mudou no código já está descrito pelas etapas.

### Objetivo
Quem instala e usa o Cofre sabe configurar o Pluggy, o Gmail e o modelo pela tela, instalar o Ollama e o modelo, e o que
fica de fora sem ele.

### Onde mexe
- `docs/operacao.md`: "Os pedidos do email" reescrita (configurar pela seção Configuração; instalar o Ollama e rodar
  `ollama pull hf.co/prithivMLmods/NuExtract3-GGUF:Q4_K_M`; os ~9 s por email; sem Ollama, sem nome de pedido; o
  arquivo continua valendo, e gravar pela tela perde os comentários dele; revogar); sai "Os esqueletos
  (`amostras-email`)" e entra uma linha dizendo que a pasta antiga pode ser apagada; a parte do Pluggy aponta para a
  seção; a árvore de pastas.
- `docs/adr/0018-fontes-pluggy-sob-demanda.md` e `docs/adr/0021-inicio-do-historico.md`: uma nota no Status de que o
  arquivo agora também se grava pela tela Sistema (ADR-0044), sem mudar a decisão.
- `CLAUDE.md`: "Dados pessoais" (o `email.properties` também com `ollama` e `modelo`); "Teste nenhum chama o Gmail" (o
  `FakeMailbox` sem `.eml`) e uma linha "Teste nenhum chama o Ollama" (o `FakeOllama`, o `NO_OLLAMA`).
- `README.md`: onde ele cita os pedidos do email ou a configuração por arquivo.
- `docs/dominio.md` e `docs/heuristicas.md`: só o que as etapas 1 a 3 deixaram desatualizado.

Não mexe: código.

### Comportamentos
— (só docs; o verificador confere links e ADRs).

### Decidido
- O `operacao.md` não ensina a instalar o Ollama além do link do site oficial e do `ollama pull`: o instalador dele muda
  sem o Cofre saber.

### Parar se
- Alguma doc pedir mudar uma decisão (não só descrever): é issue nova.

### Pronto quando
- `node tools/verificar.mjs` sem apontamentos e `node --test tools/*.test.mjs` verde.
- `grep -rn "tradutor\|amostras-email\|orders/coverage" docs CLAUDE.md README.md` só acha o ADR-0042, os planos
  antigos e este plano.

### Handoff

**Feito:** `docs/operacao.md`, "Os pedidos do email", reescrita (modelo local no Ollama, configuração pela seção Configuração, `ollama pull`,
sem Ollama sem nome de pedido, arquivo ainda válido, revogar, `ollama` e `modelo` no `email.properties`); saíram os esqueletos e a cobertura, e
entrou a linha de que `amostras-email` pode ser apagada; árvore de pastas ajustada. Nota de Status nos ADR-0018 e ADR-0021. `CLAUDE.md`:
"Dados pessoais" (chaves `ollama` e `modelo`, tela grava os arquivos), `FakeMailbox` sem `.eml` e a linha nova do `FakeOllama`/`NO_OLLAMA`.
`README.md`: a configuração pela tela.

**Decisões:** `docs/dominio.md` e `docs/heuristicas.md` já tinham sido atualizados nas etapas 1 a 3; nada a mudar.

**Pegadinhas:** o `grep` do "Pronto quando" ainda acha "tradutor" no `dominio.md` (a linha da migração V16, histórica) e no `operacao.md`
(a frase de que a pasta `amostras-email` é do tempo dos tradutores) → descartada (descrevem o que saiu, de propósito).

**Pendências:** nenhuma.
