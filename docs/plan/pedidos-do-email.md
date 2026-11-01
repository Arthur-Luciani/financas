# Pedidos do email anotam os gastos

Issue: [#404](https://github.com/Arthur-Luciani/financas/issues/404). Nasceu da ideia
[#68](https://github.com/Arthur-Luciani/financas/issues/68). Decisões: [ADR-0042](../adr/0042-pedidos-do-email.md).
Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7 (o Piloto).

Um trabalhador em segundo plano, acordado quando chegam lançamentos novos (nunca de hora em hora), pega cada gasto de conta acompanhada e procura no Gmail, por IMAP com senha de app, um email
com aquele valor numa janela de datas. O email achado passa por um tradutor da loja (ou da plataforma) ou por um
fallback geral; se o pedido lido tem o total (ou a parcela) do gasto, a anotação com os itens entra sozinha num lote
desfazível, e a Revisão sugere o nome da loja. A cobertura sai no log e num endpoint. Cada layout lido ganha uma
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
| 2 | [A anotação sozinha e o nome sugerido na Revisão](#2-a-anotação-sozinha-e-o-nome-sugerido-na-revisão) | sim |
| 3 | [Tradutores de Google Play, Sympla e ingresso.com](#3-tradutores-de-google-play-sympla-e-ingressocom) | não |
| 4 | [Tradutores de plataforma: Shopify e VTEX](#4-tradutores-de-plataforma-shopify-e-vtex) | não |
| 5 | [O fallback geral](#5-o-fallback-geral) | sim |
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
  a loja é "Mercado Livre", e o item leva o vendedor entre parênteses: "Fone de ouvido com fio (Loja Exemplo)"); o repositório JDBC; o trabalhador (`OrderSearchWorker`, no mecanismo da #406, como o `CompanyWorker`: acorda pelo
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

Não mexe: `sources` e o `SyncScheduler`; o histórico (a busca é fato externo, sem lote); as telas; a anotação e o nome
das transações (etapa 2).

### Comportamentos
Domínio (TDD): pedido com total zero, negativo ou fora da escala 2 é recusado; o casamento vale com o total igual e
com a parcela igual; com dois pedidos válidos, é ambíguo; sem nenhum, é nada; o mesmo pedido para duas transações fica
com a de data mais perto, e com datas à mesma distância as duas ficam ambíguas. Invariante (jqwik): para qualquer
conjunto de gastos e pedidos, cada pedido fica com no máximo uma transação no "achou".

Tradutor (`pedidos/mercado-livre.eml`): lê o item, o vendedor e o total `42,90` com os centavos em `<sup>`; a variante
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

## 2. A anotação sozinha e o nome sugerido na Revisão

**Revisar:** sim — é a mudança que o usuário sente: o Cofre grava a anotação sem perguntar, e a Revisão ganha a
sugestão do nome.

### Objetivo
No "achou", a anotação com a loja e os itens entra sozinha na transação, num lote "Pedidos do email" que se desfaz
pelo Histórico. Na Revisão, ao lado do nome, aparece "Pedido no email: {loja}" com o botão **Usar**, que põe a loja no
nome desta transação (gravado quando a pessoa decide, como hoje). A demonstração mostra os dois.

### Onde mexe
- `back/src/main/java/dev/financas/history/domain/ChangeCause.java`: a causa `ORDERS("Pedidos do email", true)`.
- `classification/application/order/`: o caso de uso que aplica (`ApplyOrderNotesUseCase`): os "achou" ainda não
  aplicados viram a anotação da transação (`Transaction.withNote`), num lote só por rodada, pelo `ChangeRecorder`; a
  transação que já tem anotação fica como está (e é marcada como aplicada, para não tentar de novo). A rodada da
  etapa 1 chama a aplicação ao fim. O resultado guardado ganha a marca de aplicado (migração nova `V14__…sql`, coluna
  com o instante ou nula).
- O texto da anotação: `{loja}: {itens separados por "; "}`, cortado no tamanho que a anotação aceita hoje.
- `classification/application/review/ReviewUseCase.java` e `classification/web/correction/CorrectionController.java`:
  o `ReviewItem` ganha `@Nullable String orderStore` (a loja do "achou" da transação).
- `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados.
- `front/src/app/review/review-page.html` e `review-page.ts`: abaixo do nome, como o "No CNPJ" do `registryOf`, a
  linha "Pedido no email: {loja}" com o botão "Usar" (põe a loja no `titleDraft`); some quando o nome mostrado já é a
  loja. O `review-page.spec.ts` cobre.
- Demonstração: um `Mailbox` fictício do perfil `demo` (em `boot/infra/demo/`, como o registro fictício do CNPJ) com
  dois ou três pedidos para gastos da `boot/domain/demo/DemoLife.java` (uma compra parcelada não; um Mercado Livre e um
  ingresso), para os prints. O `DemoEnvironment` deixa o trabalhador ligado no perfil `demo` só com esse `Mailbox`.
- Docs: `docs/dominio.md` (a causa nova e a aplicação).

Não mexe: a categoria (nada sugere categoria); o "Padronizar nomes"; as regras.

### Comportamentos
Fluxo: depois da rodada, a transação do "achou" tem a anotação `Mercado Livre: Fone de ouvido com fio (Loja Exemplo)`,
e o Histórico tem um lote "Pedidos do email" que, desfeito, tira a anotação; a transação com anotação do usuário fica
com a dela; a rodada seguinte não aplica de novo; o ambíguo e o nada não anotam. `GET` da fila da Revisão traz
`orderStore` na transação do "achou" e nulo nas outras.

Spec: com `orderStore` diferente do nome mostrado, a linha aparece; o "Usar" põe a loja no campo do nome; com o nome
igual à loja, a linha some.

### Decidido
- Um lote por rodada, não um por transação: o Histórico não enche, e desfazer a rodada desfaz tudo o que ela anotou.
- O nome não é gravado pelo trabalhador: ele vira o nome só quando a pessoa usa o botão e decide a transação.
- A anotação do usuário nunca é trocada nem completada.

### Parar se
- A anotação tiver limite de tamanho que corte a loja (o formato ficaria sem sentido).
- O `ChangeRecorder` não aceitar um lote aberto fora de uma requisição (o trabalhador roda na thread dele, fora de uma requisição).

### Desenho
Revisão (`/revisao`), 1280×800 e 390×844, com uma pendente que tem pedido (a linha "Pedido no email" e o botão), o
mesmo depois do "Usar", e uma pendente sem pedido.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado.
- `node tools/verificar.mjs` verde.
- Prints do `comprovar-pr` da Revisão nos estados do Desenho, e do Histórico com o lote "Pedidos do email".

### Handoff

## 3. Tradutores de Google Play, Sympla e ingresso.com

**Revisar:** não — o mesmo padrão do Mercado Livre, coberto por fixtures.

### Objetivo
Os recibos do Google Play, os ingressos da Sympla e os do ingresso.com passam a ser lidos.

### Onde mexe
- `classification/infra/order/`: `GooglePlayTranslator` (remetente `googleplay-noreply@google.com`; loja "Google
  Play", item da linha "Item / Preço" com o nome do vendedor do "Você comprou … de {vendedor}", total do "Total:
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

## 5. O fallback geral

**Revisar:** sim — é a heurística que erra mais, e o que ela lê também anota sozinho.

### Objetivo
O email de remetente sem tradutor também vale, se o valor aparece perto de um rótulo de total. A cobertura conta os
achados pelo fallback à parte.

### Onde mexe
- `classification/infra/order/`: `GenericOrderReader` (Jsoup, texto do HTML): vale se o valor do gasto, na grafia
  brasileira, aparece no mesmo bloco de texto ou no seguinte a um rótulo de `total`, `valor total`, `total pago`,
  `você pagou`, `pagamento` ou `valor` (sem diferença de caixa e acento); loja: o nome de exibição do remetente ou,
  sem ele, o domínio sem `noreply`, `no-reply`, `naoresponda`, `nao-responder` e subdomínios técnicos (`t.`, `mail.`,
  `email.`); itens: o assunto, sem prefixos como "Seu pedido", "Pedido #…", "confirmado". Javadoc com `Heurística: …
  (docs/heuristicas.md)`.
- O leitor chama o fallback só para remetente sem tradutor e fora de `ignorar`.
- A cobertura ganha a contagem `GENERIC` (o tradutor `generic`).
- Testes: `pedidos/generico.eml` (loja fictícia, valor ao lado de "Total do pedido") e `pedidos/generico-sem-total.eml`
  (o valor no meio de uma newsletter, longe de rótulo), `pedidos/banco-aviso.eml` (ignorado); o fluxo.
- Docs: `docs/heuristicas.md` (linha "Fallback geral do pedido do email").

Não mexe: os tradutores (eles têm prioridade); o casamento.

### Comportamentos
O genérico lê `generico.eml` com a loja do remetente e o assunto limpo como item; não lê `generico-sem-total.eml`; não
é chamado para remetente com tradutor nem para o de `ignorar`. Fluxo: o gasto do `generico.eml` fica "achou" com o
tradutor `generic`, e a anotação entra.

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
