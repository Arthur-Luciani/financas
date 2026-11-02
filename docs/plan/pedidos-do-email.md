# Pedidos do email dão nome aos gastos

Issue: [#404](https://github.com/Arthur-Luciani/financas/issues/404). Nasceu da ideia
[#68](https://github.com/Arthur-Luciani/financas/issues/68). Decisões: [ADR-0042](../adr/0042-pedidos-do-email.md).
Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7 (o Piloto).

Um trabalhador em segundo plano, acordado quando chegam lançamentos novos (nunca de hora em hora), pega cada gasto de conta acompanhada e procura no Gmail, por IMAP com senha de app, um email
com aquele valor numa janela de datas. O email achado passa por um tradutor da loja (ou da plataforma) ou por um
fallback geral; se o pedido lido tem o total (ou a parcela) do gasto, o que foi comprado vira o nome da transação,
sozinho, num lote desfazível. A categoria segue o fluxo de hoje (a classificação age na sincronização, antes); o email
só dá o nome. Nenhuma tela nova. A cobertura sai no log e num endpoint. Cada layout lido ganha uma
assinatura, e o layout novo ou o que o tradutor não leu vira um esqueleto mascarado na pasta de dados. As etapas andam
na branch `entrega/404-pedidos-do-email`.

**Depende da [#406](https://github.com/Arthur-Luciani/financas/issues/406):** o trabalho em segundo plano acordado por
evento (o aviso de lote gravado depois do commit), que nasce na consulta de CNPJ. Nada aqui roda de hora em hora.

**Fora do escopo:** a varredura pelo lado do email (pedido sem transação, "A fazer"); o PDF anexo (o ElevenTickets só
põe o valor nele); a Gmail API; LLM; a sugestão de categoria; Amazon e iFood; as plataformas Tray, Tiny, Bling e
Cartpanda; tela para a cobertura; `deploy/` e `installer/`.

**Fixtures:** os emails de `back/src/test/resources/pedidos/` foram **reconstruídos** no preparar a partir dos emails
reais do usuário (mesmos remetentes, rótulos, ordem dos campos e as pegadinhas, como os centavos em `<sup>` do Mercado
Livre), com todo dado pessoal trocado: nome, endereço, CPF, telefone, números de pedido, valores, itens, vendedores.
Não são cópias byte a byte (o email real tem de 50 a 200 KB). Nenhuma etapa lê o Gmail do usuário; fixture nova é
reconstruída do mesmo jeito, com dado fictício.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [A busca pelo gasto](#1-a-busca-pelo-gasto) | não |
| 2 | [O nome sozinho](#2-o-nome-sozinho) | não |
| 3 | [Tradutores de Google Play, Sympla e ingresso.com](#3-tradutores-de-google-play-sympla-e-ingressocom) | não |
| 4 | [Tradutores de plataforma: Shopify e VTEX](#4-tradutores-de-plataforma-shopify-e-vtex) | não |
| 5 | [O fallback geral](#5-o-fallback-geral) | não |
| 6 | [Os layouts](#6-os-layouts) | não |

## 1. A busca pelo gasto

**Revisar:** não — nada muda para quem usa: o job só grava o resultado da busca, e os testes de fluxo dizem se ele
acha o email certo.

### Objetivo
Com o `email.properties` configurado, o Cofre procura no Gmail, quando chegam lançamentos novos e na subida, o email de cada gasto ainda não
buscado e guarda o resultado (achou, nada, ambíguo). O Mercado Livre já é lido. A cobertura sai no log e em
`GET /api/orders/coverage`. Nada aparece na tela.

### Onde mexe
Back (`back/src/main/java/dev/financas/classification/`):

- `domain/order/` (novo, Java puro): o pedido (`Order`: loja, número nulável, data, total, valor da parcela nulável,
  itens como lista de texto, com validação no construtor: total positivo em escala 2, loja e itens sem texto vazio);
  o resultado da busca de uma transação (achou com o pedido, o tradutor e o `Message-ID`; nada; ambíguo) e a regra do
  casamento: dado o valor do gasto e os pedidos lidos dos emails achados, qual vale (total ou parcela igual ao valor) e
  quando é ambíguo; e o desempate entre transações que disputam o mesmo pedido (a de data mais perto; empate, todas
  ambíguas). A classe do casamento leva `Heurística: … (docs/heuristicas.md)` no Javadoc.
- `application/order/` (novo): os ports `Mailbox` (busca por valor e janela, com as respostas "achou estas
  mensagens", "falhou": rede, login) e `OrderReader` (uma mensagem → pedido, "não é comigo" ou "não consegui ler");
  `OrderSearchRepository`; o caso de uso da rodada (`SearchOrdersUseCase`): os gastos (`Nature.EXPENSE`, lançamento
  confirmado em conta acompanhada) com data a partir do `desde`, sem resultado guardado, os mais recentes primeiro, até
  `MAX_PER_ROUND = 50`; para cada um, a busca, a leitura e o casamento; grava o resultado; na falha da caixa, para a
  rodada sem gravar. E o caso de uso da cobertura (`OrderCoverageUseCase`).
- `infra/order/` (novo): o `ImapMailbox` (Jakarta Mail pela Angus, `imap.gmail.com:993`, pasta "Todos os e-mails"
  aberta só para leitura achada pelo atributo `\All`, busca `X-GM-RAW` pelo `GmailRawSearchTerm` do `gimap`, a mensagem
  como remetente, assunto, data, `Message-ID` e o HTML); a montagem da busca (`"52,74"`; de mil para cima,
  `"1.169,99" OR "1169,99"`; `after:` 5 dias antes, `before:` 2 dias depois); as configurações (`EmailSettings`, que lê
  o `email.properties` a cada rodada: `usuario`, `senhaDeApp`, `desde`, `ignorar`); o leitor que escolhe o tradutor
  pelo remetente e o `MercadoLivreTranslator` (Jsoup: "Você comprou {item}", "Você comprou de {vendedor}", "Você pagou
  R$ {inteiro}<sup>{centavos}</sup>" e a variante "Você pagou {n}x R$ …" para a parcela, com o total do "Total R$ …";
  a loja é "Mercado Livre", o item é só o produto, "Fone de ouvido com fio", e o vendedor fica fora); o repositório JDBC; o trabalhador (`OrderSearchWorker`, no mecanismo da #406, como o `CompanyWorker`: acorda pelo
  aviso de lote gravado quando o lote trouxe lançamento de fato novo, com o critério do `ClassifyOnBatchClose`, e
  pelo `ApplicationReadyEvent`; com `more` no `Round`, roda de novo até zerar ou a caixa falhar; desligado por
  `cofre.email.enabled=false` e quando o arquivo não tem
  `usuario` e `senhaDeApp`).
- `web/order/` (novo): `OrderController` com `GET /api/orders/coverage?from=&to=` (datas ISO; sem elas, os últimos 30
  dias): buscados, achados por tradutor, ambíguos, nada, e a lista dos gastos sem email (id, data, valor, nome).
- `back/pom.xml`: `org.eclipse.angus:angus-mail`, `org.eclipse.angus:gimap` e `org.jsoup:jsoup` (a última versão
  estável de cada um).
- `back/src/main/resources/cofre.yml`: o bloco `cofre.email` (`enabled`, `credentials-file` ao lado do banco como o do
  Pluggy) com o comentário de cada um. Sem `interval`: a busca é por evento.
- `back/src/main/resources/db/cofre/V13__…sql` (nova): a tabela do resultado por transação (a transação como chave,
  com `ON DELETE CASCADE`; o resultado; no "achou", loja, número, data, total e parcela como texto decimal, itens, o
  tradutor, o `Message-ID`; o instante da busca). Sem coluna para o corpo do email.
- Demonstração: `boot/infra/demo/DemoEnvironment.java` força `cofre.email.enabled=false` e aponta o arquivo para a
  pasta `sem-credenciais`, como faz com o Pluggy.
- Testes: `FlowTest` ganha `NO_EMAIL = "cofre.email.enabled=false"` na lista de propriedades, e os contextos fora dele
  que repetem a lista (o `UndoPropertyTest` e os que acharem por `NO_CNPJ`) também; o domínio (`domain/order`); o
  `MercadoLivreTranslatorTest` com `pedidos/mercado-livre.eml`; um `FakeMailbox` de teste que carrega os `.eml` de
  `back/src/test/resources/pedidos/` e responde à busca pelo valor e pela data do cabeçalho; o fluxo da rodada e da
  cobertura; o `DemoEnvironmentTest`.
- Docs: `docs/heuristicas.md` (linha "Pedido do email casado por valor e data", com a classe e o ADR-0042);
  `docs/dominio.md` (a tabela e a busca); `docs/operacao.md` (o `email.properties`: criar a senha de app na conta do
  Google com a verificação em duas etapas, os campos, que só o IMAP do Google é chamado, como revogar); `CLAUDE.md`
  (em "Dados pessoais": o `email.properties` ao lado do `pluggy.properties`, e "Teste nenhum chama o Gmail": o
  `FlowTest` desliga o trabalhador, e os fluxos usam o `FakeMailbox`).

Não mexe: `sources` e o `SyncScheduler`; o histórico (a busca é fato externo, sem lote); as telas; o nome das transações
(etapa 2).

### Comportamentos
Domínio (TDD): pedido com total zero, negativo ou fora da escala 2 é recusado; o casamento vale com o total igual e
com a parcela igual; com dois pedidos válidos, é ambíguo; sem nenhum, é nada; o mesmo pedido para duas transações fica
com a de data mais perto, e com datas à mesma distância as duas ficam ambíguas. Invariante (jqwik): para qualquer
conjunto de gastos e pedidos, cada pedido fica com no máximo uma transação no "achou".

Tradutor (`pedidos/mercado-livre.eml`): lê o item (sem o vendedor) e o total `42,90` com os centavos em `<sup>`; a variante
parcelada lê a parcela; um email do Mercado Livre que não é de compra (`mercado-livre-entrega.eml`, "Sua compra está a
caminho") é "não consegui ler" sem lançar exceção.

Fluxo: com o `FakeMailbox` e um gasto de R$ 42,90 na data do email, a rodada grava "achou" com loja "Mercado Livre" e
o `Message-ID`; um gasto sem email grava "nada"; dois gastos de R$ 42,90 no mesmo dia ficam ambíguos; a receita e a
transferência não são buscadas; um gasto já buscado não é buscado de novo; a caixa que falha não grava nada, e a rodada
seguinte busca; o remetente em `ignorar` não vale (`pedidos/banco-aviso.eml`). `GET /api/orders/coverage` devolve as
contagens e a lista dos sem email. Com o trabalhador ligado num contexto de teste, a sincronização que traz um gasto novo de R$ 42,90 o
acorda, e o resultado aparece gravado sem chamada à mão; um lote sem lançamento novo (editar um nome) não o acorda.

### Decidido
- A janela é de 5 dias antes a 1 dia depois da data do gasto (ADR-0042, item 3); o teto da rodada é 50, os mais
  recentes primeiro, para a primeira rodada não demorar.
- `desde` ausente vale 90 dias antes do dia da rodada.
- A busca pela grafia: o valor com vírgula e, de mil para cima, com e sem o ponto. O Gmail trata o ponto como decimal;
  a grafia com ponto é a que o email traz.
- Só o `Message-ID` identifica o email; nada do corpo é guardado.
- A transação removida pela fonte leva o resultado (`ON DELETE CASCADE`); a revisada pela fonte (valor mudou) não é
  buscada de novo nesta entrega.

### Parar se
- O aviso de lote gravado e o trabalhador por evento da [#406](https://github.com/Arthur-Luciani/financas/issues/406)
  não estiverem na `main` (esta etapa usa o mecanismo; não o recria).
- O `gimap` da Angus não existir, não fizer a busca `X-GM-RAW` ou pedir um provedor que não roda no JDK 25.
- O `jdeps` do jar novo apontar módulo fora de `installer/runtime-modules.txt` (o instalador não anda no Piloto).
- A consulta dos gastos pedir mudar o `ledger` além de um método novo de leitura no port e no JDBC.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado (`mvn test -Dtest=OpenApiContratoTest
  -Dcontrato.atualizar=true` e `npm run api:gerar` em `front/`).
- `node tools/verificar.mjs` verde (a classe da heurística está no mapa).
- O `ArchitectureTest` passa sem regra nova nem mudada.

### Handoff

**Feito.** `domain/order` (`Order`, `ReadOrder`, `SearchOutcome`, `Claim`, `OrderMatching`: casamento por total ou parcela e desempate por data mais perto), `application/order` (`Mailbox`, `OrderReader`, `OrderSettings`, `OrderSearchRepository`, `SearchOrdersUseCase`, `OrderCoverageUseCase`), `infra/order` (`ImapMailbox`, `GmailQuery`, `EmailSettings`, `MercadoLivreTranslator`, `TranslatingOrderReader`, `JdbcOrderSearchRepository`, `OrderSearchWorker` no mecanismo da #406), `web/order/OrderController` (`GET /api/orders/coverage`), a migração V13 (`order_search`), `cofre.email.*` no `cofre.yml`, a demonstração desligada, `FlowTest.NO_EMAIL`, o contrato regenerado e as docs (`dominio`, `operacao`, `heuristicas`, `CLAUDE.md`).

**Pendente.** O "Parar se" do `jdeps` disparou (o jar pede `java.security.sasl`, da Jakarta Mail); o usuário autorizou na #404 acrescentar a linha em `installer/runtime-modules.txt` → resolvida aqui. Não foi testado contra o Gmail de verdade (nenhum teste chama o Gmail): o `ImapMailbox` e o `GmailQuery` seguem a documentação do `gimap` e do `X-GM-RAW`, e o que só o uso real mostra (a pasta `\All` achada, o `Message-ID`, a grafia do valor) aparece na cobertura quando o `email.properties` for posto.

**Decisões.**
- O gasto buscado é a transação com parte `EXPENSE`, um só lançamento de fato não removido, confirmado (`POSTED`); o valor é o do lançamento; a janela usa a data da transação.
- O desempate também considera os "achou" já guardados com o mesmo `Message-ID`: se o recém-chegado está mais perto, o antigo vira "ambíguo".
- Na falha da caixa, o que a rodada já buscou é gravado e a rodada para (o `more` fica falso); o resto é retomado no próximo evento.
- O `desde` ausente vale 90 dias antes do dia da rodada; `ignorar` casa por pedaço do remetente, sem diferenciar maiúsculas.
- Email sem `Message-ID` é descartado (sem ele não há como guardar nem desempatar o pedido); o IMAP do Gmail sempre o traz.
- O leitor do Mercado Livre trabalha por texto ("Você comprou", "Você pagou", "Total"), não por classe CSS, e põe a vírgula antes do `<sup>` dos centavos.
- As fixtures de `pedidos/` não foram mudadas.

**Pegadinhas.** O texto do `<sup>` cola no inteiro ("R$4290"); o Error Prone reprova `LocalDate.now()` e `Date` sem zona (o `ImapMailbox` usa `ZoneId.systemDefault()` com `@SuppressWarnings`). O `FakeMailbox` acha o valor pelos dígitos do texto do email, o que é mais frouxo que o Gmail.

**Pendências descobertas.** Nenhuma. → descartada (nada achado fora do escopo)

## 2. O nome sozinho

**Revisar:** não — o usuário pediu a entrega sem parar em etapa; a mudança que ele sente (o Cofre dá nome sozinho) se confere no PR final, e o lote "Pedidos do email" se desfaz.

### Objetivo
No "achou", o que foi comprado vira o nome da transação, sozinho, num lote "Pedidos do email" que se desfaz pelo
Histórico. O nome aparece onde o nome da transação já aparece (Revisão, Transações, Mês). A categoria não muda: ela é
da classificação, que já agiu na sincronização. A demonstração mostra transações com o nome vindo do email.

### Onde mexe
- `back/src/main/java/dev/financas/history/domain/ChangeCause.java`: a causa `ORDERS("Pedidos do email", true)`.
- `classification/domain/order/`: o nome do pedido (`Order.name()`): o primeiro item; com mais de um, `{primeiro} e
  mais {n}`; cortado em `Transaction.MAX_TITLE_LENGTH` (60) sem deixar o "e mais" pela metade (corta o item, mantém o
  sufixo).
- `classification/application/order/`: o caso de uso que aplica (`ApplyOrderNamesUseCase`): os "achou" ainda não
  aplicados dão o nome à transação (`Transaction.withTitle`), num lote só por rodada, pelo `ChangeRecorder`; a
  transação que já tem nome dado pela pessoa (`title` não nulo) fica como está e é marcada como aplicada, para não
  tentar de novo. O trabalhador da etapa 1 chama a aplicação ao fim da rodada. O resultado guardado ganha a marca de
  aplicado (migração nova `V14__…sql`, coluna com o instante ou nula).
- Demonstração: um `Mailbox` fictício do perfil `demo` (em `boot/infra/demo/`, como o registro fictício do CNPJ) com
  dois ou três pedidos para gastos da `boot/domain/demo/DemoLife.java` (um Mercado Livre e um ingresso), para os
  prints. O `DemoEnvironment` deixa o trabalhador ligado no perfil `demo` só com esse `Mailbox`.
- Docs: `docs/dominio.md` (a causa nova e a aplicação).

Não mexe: a classificação, os palpites e as regras (o pedido não dá categoria); a anotação; o front (nenhuma tela
nova: o nome já é mostrado); o "Padronizar nomes"; o favorecido.

### Comportamentos
Domínio (TDD): o nome de um item é o item; de três, `{primeiro} e mais 2`; um item de 80 letras sai com 60; com o
sufixo, o corte é no item e o sufixo fica inteiro.

Fluxo: depois da rodada, a transação do "achou" tem o nome `Fone de ouvido com fio`, a categoria que a classificação
deu continua a mesma, e o Histórico tem um lote "Pedidos do email" que, desfeito, volta o nome ao de antes (nulo); a
transação com nome dado pela pessoa fica com o dela; a rodada seguinte não aplica de novo; o ambíguo e o nada não
mudam nada; a anotação nunca é tocada.

### Decidido
- Só o que foi comprado, sem a loja: a loja já está no favorecido.
- Um lote por rodada, não um por transação: o Histórico não enche, e desfazer a rodada desfaz todos os nomes dela.
- O nome dado pela pessoa nunca é trocado.
- O nome do pedido vale sobre o nome que uma regra dá (a regra nomeia pelo favorecido, ex.: "Mercado Livre"; o pedido
  diz o que foi comprado). Ele é gravado no `title`, como o nome dado à mão, e por isso aparece no lugar do da regra.
- Depois de desfeito, o pedido continua marcado como aplicado: o trabalhador não põe o nome de volta.

### Parar se
- O `ChangeRecorder` não aceitar um lote aberto fora de uma requisição (o trabalhador roda na thread dele).
- O `title` não nulo não distinguir o nome dado pela pessoa de um nome dado por regra (se a regra também grava
  `title`, a regra "nunca trocar o nome da pessoa" precisa de outro critério).

### Pronto quando
- `cd back && mvn install` verde.
- `node tools/verificar.mjs` verde.
- Prints do `comprovar-pr` da Revisão e de Transações da demonstração, com transações nomeadas pelo email, e do
  Histórico com o lote "Pedidos do email".

### Handoff

- **Feito:** `ChangeCause.ORDERS` ("Pedidos do email", desfaz); `Order.name()` (primeiro item, ou "{primeiro} e mais {n}", cortado em 60
  mantendo o sufixo); migração `V14` (`order_search.named_at`); `ApplyOrderNamesUseCase` (um lote por rodada, `title` só onde é
  nulo, resultado marcado como aplicado também quando a pessoa já tinha nome); o `OrderSearchWorker` chama a aplicação ao fim de cada
  rodada; `DemoOrders` (caixa, leitor e configuração fictícios do perfil `demo`, com o pedido de dois gastos da `DemoLife`: R$ 340,00 e
  R$ 1.480,00, de duas lojas fictícias da demonstração em vez de um Mercado Livre e um ingresso, porque a `DemoLife` não tem compras dessas lojas); o `Order.name()` também junta espaços e quebras de linha do item; o `DemoEnvironment` liga o trabalhador (`cofre.email.enabled=true`). O rótulo `ORDERS` entrou no `history.ts` (o tipo
  `Record<ChangeCause, …>` pede) e o contrato foi regenerado.
- **Pendente:** nada desta etapa.
- **Decisões:** o `title` só é gravado pela pessoa (o nome da regra e o do CNPJ são derivados na leitura), então "title não nulo" distingue
  o nome dela e o "Parar se" não disparou. O `ChangeRecorder` aceita o lote na thread do trabalhador (como o `ClassifyOnBatchClose`). A
  aplicação roda no trabalhador, não dentro de `SearchOrdersUseCase.round()`, para a rodada seguir sem lote e os testes da busca não
  mudarem nome.
- **Pegadinhas:** o lote `ORDERS` na demonstração nasce de forma assíncrona (um por rodada, então até dois); os testes que desfazem o
  lote `DEMO` esperam os nomes (`awaitOrderNames`) e desfazem os `ORDERS` antes, como já faziam com as correções. O `HealthFlowTest`
  confere a versão do schema (14) e a lista de migrações.
- **Pendências descobertas:** nenhuma.

## 3. Tradutores de Google Play, Sympla e ingresso.com

**Revisar:** não — o mesmo padrão do Mercado Livre, coberto por fixtures.

### Objetivo
Os recibos do Google Play, os ingressos da Sympla e os do ingresso.com passam a ser lidos.

### Onde mexe
- `classification/infra/order/`: `GooglePlayTranslator` (remetente `googleplay-noreply@google.com`; loja "Google
  Play", item da linha "Item / Preço", total do "Total:
  R$ …", aceitando o sufixo `/mês`), `SymplaTranslator` (`sympla@sympla.com.br`; loja "Sympla"; item o evento e o
  ingresso de "Quais são os ingressos?"; total do "Total R$ …"; número do "Número do pedido"), `IngressoTranslator`
  (`ingresso@t.ingresso.com`; loja "Ingresso.com"; item o título e o cinema; total do "Valor total"; número do "Número
  do pedido"). O leitor da etapa 1 os registra pelo remetente.
- Testes: um por tradutor, com `pedidos/google-play.eml`, `pedidos/sympla.eml` e `pedidos/ingresso.eml`; o fluxo da
  rodada com um gasto de cada.

Não mexe: o casamento, a aplicação, a tela.

### Comportamentos
Cada tradutor lê loja, número (quando há), total e itens da sua fixture; um email do mesmo remetente que não é recibo
(o "Está chegando!" da Sympla, `pedidos/sympla-lembrete.eml`; o de cancelamento de assinatura do Google Play,
`pedidos/google-play-cancelamento.eml`) é "não consegui ler" sem exceção. Fluxo: os três gastos ficam "achou" com o
tradutor certo na cobertura.

### Decidido
- O ElevenTickets fica fora: o valor só está no PDF anexo (ADR-0042).
- Do Google Play, o item é o nome do produto como o recibo escreve (o app e o plano), sem o "Assinatura com renovação".

### Parar se
- Uma fixture não tiver o rótulo que o tradutor precisa (a reconstrução errou): não inventar o rótulo, parar.

### Pronto quando
- `cd back && mvn install` verde.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito:** `GooglePlayTranslator` (item da linha "Item / Preço", total do "Total:" com o sufixo `/mês`), `SymplaTranslator` (evento, "Total R$", "Número do pedido"), `IngressoTranslator` ("Valor total", "O número do seu pedido é") e o `ReceiptText` (dinheiro e rótulos em comum); o `TranslatingOrderReader` os pega pelo remetente (são `@Component`). Testes: `StoreTranslatorsTest` (as fixtures, o cancelamento e o lembrete como "não consegui ler") e um fluxo em `OrderSearchFlowTest` com um gasto de cada loja, cada um "achou" com o tradutor certo.
- **Pendente:** nada desta etapa.
- **Decisões:** seguindo o contrato (resposta do usuário na #404, opção B), os itens da Sympla são o evento e o ingresso ("Inteira - Lote 2"), e os do ingresso.com, o título e o cinema; o nome da transação sai com o "e mais 1" da regra da etapa 2. O Google Play lê o item da primeira linha de duas células cujo preço é "R$ x,xx" com ou sem `/mês`.
- **Pegadinhas:** o `{@code &nbsp;}` no Javadoc reprova o build (Error Prone `EscapedEntity`).
- **Pendências descobertas:** nenhuma. → descartada (nada achado fora do escopo)

## 4. Tradutores de plataforma: Shopify e VTEX

**Revisar:** não — o padrão das etapas 1 e 3, para lojas que usam a mesma plataforma.

### Objetivo
Toda loja sobre Shopify ou VTEX passa a ser lida por um tradutor só, com o nome da loja que o email traz.

### Onde mexe
- `classification/infra/order/`: `ShopifyTranslator` (remetente em `shopifyemail.com`, inclusive `store+…@`; loja o
  nome de exibição do remetente ou o cabeçalho do email; itens das linhas "{item} × {qtd}" do "Resumo do pedido";
  total do "Total R$ … BRL"; número do "Pedido {n}") e `VtexTranslator` (remetente em `vtex.com.br`; loja do "Fornecido
  e entregue por {loja}"; itens da lista do pacote; total da linha "Total"; número do "Pedido #{n}").
- O leitor escolhe por domínio do remetente, além do endereço exato.
- Testes: `pedidos/shopify.eml` e `pedidos/vtex.eml`, e os emails de envio das mesmas plataformas
  (`pedidos/shopify-envio.eml`) como "não consegui ler".

Não mexe: o casamento, a aplicação, a tela.

### Comportamentos
Shopify: loja "Loja Exemplo", item "Camiseta Exemplo", total `189,90` com o desconto Pix já aplicado (o total, não o
subtotal); o "Atualização de envio" não lê. VTEX: loja "lojaexemplo", item "Tênis Exemplo 42", total `1.099,90`
(o valor de mil para cima), número `1600000000000-01`. Fluxo: dois gastos ficam "achou" com o tradutor da plataforma.

### Decidido
- A loja é a que o email diz (Shopify: o remetente; VTEX: o "Fornecido e entregue por"), não a plataforma: a
  plataforma não é onde a pessoa comprou.
- Tray, Tiny, Bling e Cartpanda ficam fora; viram issue se a cobertura mostrar volume.

### Parar se
- Uma fixture não tiver o rótulo que o tradutor precisa.

### Pronto quando
- `cd back && mvn install` verde.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito:** `ShopifyTranslator` (remetente em `shopifyemail.com`; loja o nome de exibição do remetente, com o cabeçalho do email de reserva; itens das linhas "item × quantidade", sem a quantidade; total do "Total R$ …"; número do "Pedido n") e `VtexTranslator` (remetente em `vtex.com.br`; loja do "Fornecido e entregue por"; itens da lista do pacote; total da linha "Total"; número do "Pedido #"). Ambos são `@Component` e o leitor já os escolhe pelo remetente (a escolha é por domínio, não pelo endereço exato). Testes: quatro em `StoreTranslatorsTest` (as duas fixtures, o aviso de envio como "não consegui ler", os remetentes que não são deles) e um fluxo em `OrderSearchFlowTest` com um gasto de cada plataforma, "achou" com o tradutor certo.
- **Pendente:** nada desta etapa.
- **Decisões:** a quantidade ("× 1") sai do item, para o nome da transação ficar só com o produto.
- **Pegadinhas:** o "Subtotal" do Shopify não confunde o total porque o rótulo só casa sem letra antes.
- **Pendências descobertas:** nenhuma. → descartada (nada achado fora do escopo)

## 5. O fallback geral

**Revisar:** não — o usuário pediu a entrega sem parar em etapa; é a heurística que erra mais, então se confere no PR final, e o lote se desfaz.

### Objetivo
O email de remetente sem tradutor também vale, se o valor aparece perto de um rótulo de total. A cobertura conta os
achados pelo fallback à parte.

### Onde mexe
- `classification/infra/order/`: `GenericOrderReader` (Jsoup, texto do HTML): vale se o valor do gasto, na grafia
  brasileira, aparece no mesmo bloco de texto ou no seguinte a um rótulo de `total`, `valor total`, `total pago`,
  `você pagou`, `pagamento` ou `valor` (sem diferença de caixa e acento); loja: o nome de exibição do remetente ou,
  sem ele, o domínio sem `noreply`, `no-reply`, `naoresponda`, `nao-responder` e subdomínios técnicos (`t.`, `mail.`,
  `email.`); itens: o assunto, sem prefixos e sufixos como "Seu pedido", "Pedido #…", "foi confirmado"; se não sobrar nada, o
  item é a loja. Javadoc com `Heurística: …
  (docs/heuristicas.md)`.
- O leitor chama o fallback só para remetente sem tradutor e fora de `ignorar`.
- A cobertura ganha a contagem `GENERIC` (o tradutor `generic`).
- Testes: `pedidos/generico.eml` (loja fictícia, valor ao lado de "Total do pedido") e `pedidos/generico-sem-total.eml`
  (o valor no meio de uma newsletter, longe de rótulo), `pedidos/banco-aviso.eml` (ignorado); o fluxo.
- Docs: `docs/heuristicas.md` (linha "Fallback geral do pedido do email").

Não mexe: os tradutores (eles têm prioridade); o casamento.

### Comportamentos
O genérico lê `generico.eml` com a loja "Papelaria Exemplo" (o assunto "Seu pedido #5521 foi confirmado" limpo não
deixa nada, então o item é a loja); não lê `generico-sem-total.eml`; não
é chamado para remetente com tradutor nem para o de `ignorar`. Fluxo: o gasto do `generico.eml` fica "achou" com o
tradutor `generic`, e o nome "Papelaria Exemplo" entra.

### Decidido
- Sem LLM e sem schema.org (ADR-0042).
- O fallback não tenta número do pedido nem parcela.

### Parar se
- A regra de proximidade do rótulo pegar o email de `generico-sem-total.eml` em qualquer variação razoável (o
  critério precisaria de outra forma, e isso é decisão).

### Pronto quando
- `cd back && mvn install` verde.
- `node tools/verificar.mjs` verde (a classe da heurística está no mapa).

### Handoff

- Feito: `GenericOrderReader` (fallback), chamado pelo `TranslatingOrderReader` só quando nenhum tradutor é do remetente; a
  cobertura já contava por tradutor, então `generic` aparece sozinho em `byTranslator`; linha em `heuristicas.md`.
- O `ignorar` continua sendo aplicado pelo `SearchOrdersUseCase` antes do leitor (o leitor não o conhece), então o
  `banco-aviso.eml` é coberto pelo fluxo de `ignorar`; sem `ignorar` o fallback o leria (tem "Valor total").
- Decisão: o leitor não sabe o valor do gasto, então o fallback extrai o total junto ao rótulo (o mais forte, o primeiro)
  e o casamento por valor compara depois; o contrato dizia "o valor do gasto aparece perto do rótulo", o efeito é o mesmo
  com um candidato. → resolvida aqui
- `Reading.NotMine` deixou de ser produzido pelo leitor real (só pela demonstração); o remetente sem total vira
  `Unreadable("generic")`. → resolvida aqui
- `/code-review`, o que ficou: o total parcial ("Total dos produtos") pode vir antes do total real, e o fallback lê todo
  remetente sem tradutor que tenha um valor junto a um rótulo fraco ("valor", "pagamento"); o guarda é o `ignorar` e o casamento por valor e
  data. → descartada (é o risco já assumido da heurística, no mapa e conferido no PR final). Os padrões não são
  estáticos. → descartada (custo irrelevante). O resto (prefixo do assunto, dígito antes do valor) → resolvida aqui.
- Pegadinha: o texto vai sem acento e em minúsculas antes de casar; `R$` precisa de `CASE_INSENSITIVE`.

## 6. Os layouts

**Revisar:** não — fica na máquina do usuário e é testado por propriedade; a cobertura diz o que foi guardado.

### Objetivo
Cada email lido ganha uma assinatura do layout. A cobertura mostra os layouts novos por loja e os emails que um
tradutor reconheceu e não leu; nesses casos o Cofre guarda um esqueleto mascarado do email na pasta de dados, que
serve de fixture para ajustar ou criar um tradutor.

### Onde mexe
- `classification/infra/order/`: `LayoutSignature` (Jsoup: a sequência de tags e classes do `<body>`, sem texto e sem
  atributos, em SHA-256, os 16 primeiros caracteres hexadecimais) e `LayoutSkeleton` (a máscara: todo nó de texto tem
  as letras trocadas por `a`/`A` e os dígitos por `9`, mantendo acento como letra, pontuação e espaços; atributos
  `href`, `src`, `alt`, `title` e `data-*` apagados; comentários e `<script>` fora; os rótulos que os tradutores
  declaram, e só eles, ficam como estão).
- Cada tradutor declara os rótulos que usa (os da etapa 1, 3 e 4), numa lista que a máscara lê.
- O resultado guardado ganha a assinatura (migração nova). A rodada, para cada email de remetente com tradutor: se o
  tradutor não leu, ou a assinatura não foi vista antes para aquela loja, grava o esqueleto em
  `<pasta do banco>/amostras-email/<loja>/<assinatura>.html` (não sobrescreve o que existe).
- A cobertura ganha `newLayouts` (loja, assinatura, quando) e `unreadByTranslator` (loja, quantos).
- Testes: assinatura igual para o mesmo HTML com texto diferente, e diferente com uma tabela a mais; a máscara sobre as
  fixtures; o fluxo grava o esqueleto do email que o tradutor não leu e não grava de novo.
- Docs: `docs/operacao.md` (a pasta `amostras-email`: o que tem, que fica na máquina, como virar fixture: copiar para
  `back/src/test/resources/pedidos/` conferindo à mão); `docs/dominio.md` (a assinatura).

Não mexe: o casamento, a aplicação, a tela.

### Comportamentos
Propriedade (jqwik): para qualquer texto sem rótulo declarado, o esqueleto não contém nenhuma letra que não seja
`a`/`A` nem dígito que não seja `9`; o esqueleto de qualquer fixture não contém nenhum trecho de 4 caracteres ou mais
do texto original que não seja rótulo declarado; a assinatura do esqueleto é a mesma do original. Fluxo: o email do
Mercado Livre que não é de compra deixa um esqueleto em `amostras-email/Mercado Livre/`, e a cobertura o lista; rodar
de novo não cria outro arquivo.

### Decidido
- O esqueleto fica na pasta de dados, nunca no repositório; virar fixture é passo à mão, com conferência.
- Só o layout novo ou não lido é guardado, não todo email: a pasta não cresce com o uso normal.

### Parar se
- A máscara não conseguir passar no teste de propriedade sem tirar um rótulo que um tradutor usa.

### Pronto quando
- `cd back && mvn install` verde.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito:** `LayoutSignature` (tags e classes do `<body>`, sem `script`/`style`, SHA-256, 16 hex) e `LayoutSkeleton` (máscara `a`/`A`/`9`, só os rótulos
  declarados ficam, atributos reduzidos a `class`/`colspan`/`rowspan`, comentários, `script`, `style` e `<head>` fora); `OrderTranslator.store()` e
  `labels()` em cada tradutor (mais o "R$"); `ReadOrder.layout` e `Reading.Unreadable.layout`, preenchidos pelo `TranslatingOrderReader` (o fallback
  geral não tem layout); a porta `LayoutLog` (`seen`, `newLayouts`, `unreadByStore`) e o `JdbcLayoutLog`, que grava o esqueleto em
  `<pasta do banco>/amostras-email/<loja>/<assinatura>.html` (só layout novo ou email não lido; não sobrescreve); migração V15
  (`order_search.layout` e `order_email`); `newLayouts` e `unreadByTranslator` na cobertura; contrato e `schema.d.ts` regenerados; docs
  (`operacao`, `dominio`). Testes: assinatura, máscara, propriedade (jqwik) e as fixtures em `LayoutSkeletonTest`; `OrderLayoutFlowTest` (o email do
  Mercado Livre que não é compra deixa o esqueleto, não grava de novo, a cobertura lista).
- **Pendente:** nada desta etapa.
- **Decisões:** o registro é por `Message-ID` (`order_email`), então "layout novo" é a assinatura nunca vista para a loja, e `unreadByTranslator` conta
  emails, não pedidos; a chave de `newLayouts` e `unreadByTranslator` é o nome da loja da pasta ("Mercado Livre"), não o nome do tradutor.
  O esqueleto guarda menos atributos que o plano pedia (só `class`, `colspan`, `rowspan`): é mais estrito e a assinatura continua a mesma. Falha ao gravar o
  esqueleto não derruba a rodada nem registra o email (volta a tentar no próximo). Sem `email.properties` nada disso roda.
- **Pegadinhas:** o `HealthFlowTest` confere a versão do schema (15) e as tabelas; a máscara de "Total" respeita fronteira de palavra ("Totalizado" é mascarado);
  um teste de fluxo que disputa o mesmo email de outro teste da classe vira "ambíguo", por isso o fluxo dos layouts tem classe própria.
- **Pendências descobertas:** o `deploy/app.json` não passa `--cofre.email.credentials-file`, então o instalado procura o `email.properties` em `~/.financas`
  do usuário do serviço, não na pasta de dados; os esqueletos já seguem o banco (`cofre.data.db-path`). → #417, resolvida no PR #420 (na entrega)
- **Achados do `/code-review`:** assinatura defensiva, registro do email independente da gravação do arquivo, `ON CONFLICT DO NOTHING`, primeiro instante achado em Java e linha da V15 no lugar → resolvidos aqui. `unreadByTranslator` por loja (o nome vem do plano) → descartada (o plano fixa o nome; a chave é a loja, dito nas Decisões). Classe CSS com identificador embutido → descartada (a assinatura precisa das classes; o aviso de conferir à mão está em `operacao.md`). Nome da pasta da loja → descartada (constante dos tradutores).

## Depois das etapas

- **A saída em "A classificar" entra na busca** (decisão do usuário na #404, 02/11/2026): o gasto que chega do Open Finance sem categoria é o
  caso principal (`MERCADOLIVRE*`, que nenhuma regra classifica), e o nome do pedido ajuda a classificar. `OrderExpenses` aceita, além da parte
  `EXPENSE`, a contrapartida em "A classificar" que cresce no positivo (o dinheiro saiu); a entrada pendente não. A transação ganha o nome e
  continua em "A classificar". Testes: `OrderNamesFlowTest` (a pendente é buscada, ganha o nome e segue na fila da Revisão) e
  `OrderSearchFlowTest` (a saída pendente é buscada, a entrada não). ADR-0042 e `dominio.md` atualizados. → resolvida no PR #420 (na entrega)
