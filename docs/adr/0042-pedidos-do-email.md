---
status: substituido-em-parte
substituido-por: [44, 45]
---

# ADR-0042: Pedidos do email: a busca parte do gasto, tradutores por loja e layouts que se acumulam

## Status
Substituído em parte pelo [ADR-0044](0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md): os itens 4 e 7 saem (o modelo local lê o email no lugar dos tradutores e dos layouts), o item 3 perde a conferência pelo total e o item 5 perde as colunas de tradutor, total e layout; o gatilho por evento (a rodada acordada pelo aviso de lote) agora é o [ADR-0045](0045-eventos-de-dominio.md) (`ExpenseRecorded`, `OrderFound` e `EmailSinceMovedBack`, sem rodada nem teto); o resto vale.

Aceito (2026-11-01). Decidido com o usuário no preparar da ideia
[#68](https://github.com/Arthur-Luciani/financas/issues/68), que virou a
[#404](https://github.com/Arthur-Luciani/financas/issues/404). Plano: [`pedidos-do-email.md`](../plan/pedidos-do-email.md).
O casamento por valor e data e o fallback geral são heurísticas
([ADR-0035](0035-heuristica-nova-so-com-adr.md)): entram em [`heuristicas.md`](../heuristicas.md) nas etapas que os
criam.

## Contexto
Compra online chega com um descritor que não diz o que foi comprado (`MERCADOLIVRE*`, `PAG*`, o nome da bilheteria, um
Pix para um CNPJ), e o recibo com os itens está no email. Em 01/11/2026 olhamos o Gmail do usuário (o último ano, pelo
conector, só leitura):

- O Mercado Livre domina (cada pedido gera uns 4 emails: "Você comprou", NF-e, "a caminho", "chegou"). Depois vêm o
  Google Play (assinaturas), os ingressos (Sympla, ingresso.com, ElevenTickets) e uma cauda longa de lojas, muitas sobre
  uma plataforma (Shopify, VTEX, Tray/Tiny/Bling, Cartpanda). Amazon e iFood não apareceram.
- Muitas compras foram pagas por **Pix**: o gasto está na conta corrente, não só no cartão.
- Quase não há schema.org (`Order`): o Google Play tem um `itemprop=price` solto, e nenhum outro tem nada.
- A aba **Compras** do Gmail (`category:purchases`) **não é assertiva**: deixou fora os ingressos da Sympla e do
  ingresso.com, pedidos de Shopify, VTEX e Hering, e trouxe desconto do GitHub, Pix que falhou e mensagem de vendedor.
- Buscar **pelo valor** numa janela de datas acha o recibo: `"52,74"` (Sympla), `"37,48"` (Mercado Livre, com os
  centavos em sobrescrito no HTML) e `"35,99"` (Google Play) devolveram, cada um, exatamente o email certo.
- No texto puro do Mercado Livre, "R$ 37,48" vira "R$3748" (os centavos em `<sup>`): o tradutor lê o HTML.
- O ElevenTickets não põe o valor no corpo, só no PDF anexo.

## Decisão

### 1. O email é fonte de decisão, e mora em `classification`
O email nunca cria nem muda lançamento (fato, ADR-0014): ele dá o **nome** da transação: o que foi comprado. Como a
consulta de CNPJ (ADR-0041, item 1), o código fica em `classification`: o resultado vira decisão, e quem decide já está
lá. Nenhuma regra do ArchUnit muda.

- `classification/domain/order/` (Java puro): o **pedido** (loja, número, data, total, valor da parcela quando o email
  diz, itens) e o resultado da busca de uma transação. O domínio conhece "pedido", não "email", "IMAP" nem nome de loja.
- `classification/application/order/`: os ports (a caixa de entrada; a leitura de um email em pedido) e os casos de
  uso (a rodada da busca, a aplicação, a cobertura).
- `classification/infra/order/`: o cliente IMAP, os tradutores, o fallback, o repositório JDBC e o trabalhador em segundo plano.

### 2. A leitura: IMAP com senha de app
- **IMAP** no `imap.gmail.com` com uma **senha de app** do Google (exige verificação em duas etapas), pela Jakarta Mail
  (implementação Eclipse Angus, com o provedor `gimap` para a busca do Gmail). A senha fica em `email.properties` ao
  lado do banco, como o `pluggy.properties` (ADR-0018), e o usuário a revoga a qualquer hora na conta do Google.
- O arquivo: `usuario` e `senhaDeApp` (sem eles, o job não roda), `desde` (data a partir da qual os gastos são
  buscados; sem ela, 90 dias antes da primeira rodada) e `ignorar` (remetentes que nunca valem, separados por vírgula,
  para o aviso de compra do próprio banco). Relido a cada rodada, como o do Pluggy.
- A senha dá acesso à caixa toda; o código só faz buscas (`X-GM-RAW`) e lê as mensagens achadas, sem marcar, mover
  nem apagar nada (pasta aberta só para leitura, `[Gmail]/Todos os e-mails` ou o nome local dela).
- Descartados: a **Gmail API** com OAuth (com o app em modo de teste o token vence a cada 7 dias; fica como saída se o
  Google deixar de aceitar senha de app); a **aba Compras** e o **marcador** do usuário como filtro (a aba erra para os
  dois lados; o marcador pede um filtro por loja).

### 3. A busca parte do gasto (heurística: valor e data)
Um **trabalhador em segundo plano** em `classification/infra`, **acordado por evento**, nunca de hora em hora: o
mecanismo da [#406](https://github.com/Arthur-Luciani/financas/issues/406) (ADR-0043), que nasce na consulta de CNPJ.
O lote gravado que trouxe **lançamento de fato novo** (a sincronização, o lançar à mão) o acorda depois do commit, e a
subida do app também (para pôr em dia o pendente e retomar o que falhou). Cada vez, ele processa o que está pendente no
banco:

- **Quais transações:** todo **gasto** (natureza derivada, ADR-0014) com lançamento confirmado numa conta acompanhada
  (cartão ou conta; Pix incluído), com data a partir do `desde`, ainda sem resultado guardado, **e a saída ainda em "A
  classificar"**: é o caso principal (o descritor que não diz o que foi comprado é o que nenhuma regra classifica), e o
  nome do pedido ajuda a classificar. Transferência, receita, pagamento de fatura e entrada em "A classificar" não. Até um
  teto por rodada, os mais recentes primeiro.
- **A busca:** `X-GM-RAW` com o valor entre aspas, na grafia brasileira (`"52,74"`; de mil para cima, as duas grafias,
  `"1.169,99"` e `"1169,99"`), e a janela `after:` 5 dias antes da data do gasto, `before:` 2 dias depois (o `before`
  exclui o dia: a janela vai até o dia seguinte). O cartão data o lançamento no dia da compra e o email chega no mesmo
  dia; a folga cobre fuso, compra de madrugada e cobrança um pouco depois.
- **O email só vale lido:** cada mensagem achada passa pelos tradutores (o do remetente) ou, sem tradutor, pelo
  fallback (item 4); vale se o pedido lido tem **total ou valor da parcela igual** ao valor do gasto. Remetente em
  `ignorar` nunca vale.
- **Resultado guardado** por transação: **achou** (um pedido só), **nada** (nenhum email válido) ou **ambíguo** (mais
  de um pedido válido, ou o mesmo pedido válido para mais de uma transação; neste caso, fica com a de data mais perto e
  as outras ficam ambíguas; empate, todas ambíguas). Cada transação é buscada **uma vez**; erro de rede ou de login não
  grava nada e encerra a rodada, e o próximo evento tenta de novo.
- **Limites aceitos:** compra parcelada cujo email não diz o valor da parcela; compra em moeda estrangeira (o IOF muda
  o valor); frete ou taxa cobrados à parte; valor só no anexo (ElevenTickets). Ficam como "nada" e aparecem na
  cobertura.

### 4. A leitura do email: tradutores e fallback (heurística)
- **Um tradutor por loja ou plataforma**, escolhido pelo remetente: Mercado Livre, Google Play, Sympla, ingresso.com,
  Shopify, VTEX. Cada um lê o **HTML** (Jsoup) pelos rótulos do próprio email ("Você pagou", "Total", "Valor total") e
  devolve o pedido ou "não consegui ler".
- **O fallback geral** para remetente sem tradutor: o email vale se o valor aparece perto de um rótulo de total
  ("total", "pago", "valor", "pagamento"); a loja é o nome de exibição do remetente (ou o domínio, sem `noreply`); os
  itens, o assunto. Nada de LLM: o local pesa no instalador e no job; o por API manda o email para fora do PC.
- Sem categoria: a loja nem sempre diz o ramo (o Mercado Livre vende de tudo), e o palpite pelos itens erraria demais.

### 5. O que se guarda
Uma tabela nova, por transação: o resultado, e no "achou" a loja, o número do pedido, a data, o total, a parcela, os
itens (texto curto), o tradutor que leu, a assinatura do layout (item 7) e o `Message-ID`. **Nunca o corpo do email.**
A busca é **fato externo** (como a resposta do CNPJ): não passa por lote nem se desfaz. A transação que a fonte remove
leva o resultado junto.

### 6. O que muda para quem usa
- **O nome entra sozinho**: no "achou", o caso de uso grava o **nome da transação** (o `title`) com **o que foi
  comprado**: o item ("Fone de ouvido com fio", "Festival Exemplo 2026", "Exemplo Plus"); com mais de um, o primeiro
  e "e mais N". A loja não entra no nome (ela já está no favorecido). O lote leva a causa nova **"Pedidos do email"**
  e se desfaz como qualquer decisão. Só se a transação ainda não tem nome dado pela pessoa: o dela nunca é trocado.
  Nada vai para a anotação.
- **A categoria segue o fluxo de hoje**: a sincronização traz o fato, a classificação (regras, palpites) age no lote
  dela, e só depois do commit o evento acorda a busca, que só dá o nome. O pedido não sugere categoria nem cria
  regra.
- **Nenhuma tela nova**: o nome aparece onde o nome da transação já aparece (Revisão, Transações, Mês).
- **A cobertura**: o trabalhador loga um resumo por rodada, e `GET /api/orders/coverage` devolve, num período, os buscados, os
  achados por tradutor e pelo fallback, os ambíguos e a lista dos sem email. Sem tela.

### 7. Layouts que se acumulam
- Cada email lido ganha uma **assinatura do layout**: o hash da estrutura do HTML (tags e classes, sem texto, sem
  atributos de link ou imagem).
- A cobertura mostra a **assinatura nova** de um remetente com tradutor e o **tradutor que falhou** (reconheceu o
  remetente, não conseguiu ler).
- Nesses dois casos, o Cofre guarda na pasta de dados (`amostras-email/<loja>/<assinatura>.html`, ao lado do banco,
  **nunca no repositório**) um **esqueleto mascarado** do email: a estrutura inteira, com cada letra de texto trocada
  por `a`/`A`, cada dígito por `9`, links e imagens apagados, e só os rótulos que os tradutores usam mantidos. Ele já
  serve de fixture para ajustar um tradutor ou criar um novo.

## Consequências
- Primeira leitura do email do usuário. O Cofre guarda dado pessoal novo (loja, itens), só o extraído.
- Duas dependências novas no back: Angus Mail (Jakarta Mail) e Jsoup.
- Teste nenhum chama o Gmail: os fluxos usam um falso da caixa de entrada que carrega fixtures `.eml`, reconstruídas
  a partir dos emails reais e anonimizadas (`back/src/test/resources/pedidos/`). O `CLAUDE.md` ganha o Gmail na lista
  de "teste nenhum chama".
- O layout de uma loja muda sem aviso: o tradutor passa a falhar, a cobertura mostra, e o esqueleto mascarado é o
  insumo da correção.
- Parentesco com a [#110](https://github.com/Arthur-Luciani/financas/issues/110) (anotação à espera do fato): as duas
  casam por valor e data em `classification`. Esta não guarda decisão à espera (parte do fato que já chegou); a #110
  pode reaproveitar a janela e o desempate.

## Fora
A varredura pelo lado do email (pedido sem transação, "A fazer" de pedido órfão), o PDF anexo, a Gmail API, o LLM,
a sugestão de categoria, Amazon e iFood (não apareceram), as outras plataformas (Tray, Tiny, Bling, Cartpanda: viram
issue se a cobertura mostrar volume).
