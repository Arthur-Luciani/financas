---
status: substituido-em-parte
substituido-por: [45]
---

# ADR-0044: Pedidos do email lidos por um modelo local, e a configuração de Pluggy, email e modelo pela tela Sistema

## Status
Aceito (2026-11-02, etapa 1); o gatilho por evento da busca (o trabalhador acordado pelo lote gravado) agora é o [ADR-0045](0045-eventos-de-dominio.md), e o resto vale. Decidido com o usuário no preparar da [#422](https://github.com/Arthur-Luciani/financas/issues/422).
O [ADR-0054](0054-ollama-ligado-pela-bandeja.md) completa o item "Um programa a mais no PC": o Ollama continua fora do instalador e opcional, e a bandeja do Cofre o liga (pedido em Sistema ou ao entrar no Windows).
Plano: [`pedidos-pelo-modelo.md`](../plan/pedidos-pelo-modelo.md). Aceito na etapa 1, que também marcou o
[ADR-0042](0042-pedidos-do-email.md) como substituído em parte (os itens 4 e 7, a parte "nada de LLM" do item 4, a
conferência pelo total do item 3 e as colunas de tradutor e layout do item 5). O "é pedido" do modelo e a conferência do
valor no texto são heurísticas ([ADR-0035](0035-heuristica-nova-so-com-adr.md)): entram em
[`heuristicas.md`](../heuristicas.md) na etapa 1.

## Contexto
Os nomes dos pedidos dependem de um tradutor por loja (ADR-0042, item 4). Em uso real isso quebra: o Mercado Livre
trocou o markup do preço (o centavo colado ao inteiro) e o recibo deixou de ser lido; uma loja Shopify que manda do
próprio domínio não tem tradutor; o fallback geral pode usar o assunto de um aviso de falha de pagamento como nome. São
uns 4 ou 5 emails de pedido por mês: manter um tradutor por loja custa mais do que vale.

Um ensaio local (NuExtract 3, 4B, pelo Ollama, em 19 emails reais) separou bem pedido de aviso de Pix (1 falso aceito em
11) e leu 7 de 8 pedidos; o erro que sobrou veio do pré-processamento do texto, não do modelo. A GTX 1650 de 4 GB faz
uns 9 s por email.

Configurar o Pluggy e o email é editar dois arquivos de texto numa pasta que só o administrador abre, sem validação nem
retorno de erro.

## Decisão

### 1. Um modelo local lê o email, pelo Ollama
- A busca no Gmail não muda (o valor do gasto numa janela de datas, só leitura; ADR-0042, itens 2 e 3).
- Cada email achado, fora os remetentes em `ignorar`, vira **texto** (o HTML sem marcação; o conteúdo de um `<sup>`
  logo depois de um dígito ganha uma vírgula antes, para "R$ 37<sup>48</sup>" virar "R$ 37,48"; o mesmo para o
  `<span class="price-tag-decimal-separator">` vazio do Mercado Livre entre o inteiro e os centavos) e passa por duas
  provas, nesta ordem:
  1. **o valor do gasto aparece no texto** (código comum: "42,90"; de mil para cima, "1.169,99" ou "1169,99"; sem dígito
     colado antes nem depois); sem isso, o email não vai ao modelo;
  2. **o modelo diz que é pedido**: ele devolve só `é pedido` (sim ou não) e os `itens` (o que foi comprado). Não devolve
     total, loja nem número.
- O modelo roda no **Ollama** (`http://localhost:11434`), instalado à parte e **opcional**: sem ele, a rodada para sem
  gravar nada, como na falha da caixa de entrada, e o próximo evento tenta de novo. Modelo padrão:
  `hf.co/prithivMLmods/NuExtract3-GGUF:Q4_K_M` (a conversão GGUF do NuExtract 3, Apache-2.0; o Ollama ainda não tem
  tag oficial), trocável. O endereço do Ollama só aceita a própria máquina (`localhost`, `127.0.0.1`, `::1`): o texto do
  email nunca sai do PC.
- **Vários emails do mesmo pedido** (no Mercado Livre: "Você comprou", NF-e, "a caminho", "chegou"): se todos os emails
  que passaram pelas duas provas dão o **mesmo nome**, vale o mais antigo; com nomes diferentes, é ambíguo. O desempate
  entre transações que disputam o mesmo email (ADR-0042, item 3) não muda.
- O nome segue o ADR-0042, item 6: só o que foi comprado, só na transação ainda sem nome dado pela pessoa, num lote
  `ORDERS` que se desfaz. O valor da transação nunca muda.
- Saem os tradutores (Google Play, ingresso.com, Mercado Livre, Shopify, Sympla, VTEX), o fallback geral, as assinaturas
  e os esqueletos de layout (ADR-0042, item 7), o endpoint da cobertura e as fixtures `.eml`. Ficam o `ImapMailbox`, o
  resultado guardado e o trabalhador por evento (ADR-0043). A cobertura fica numa linha de log por rodada.
- Uma migração nova limpa o que só servia aos tradutores (o total, a parcela, o número, a loja, o layout e a tabela
  `order_email`) e **apaga os resultados "nada" e "ambíguo"**, para o modelo buscar esses gastos de novo. Os "achou", os
  nomes já aplicados e o histórico `ORDERS` ficam.

### 2. A configuração pela tela Sistema
- Uma seção nova, **Configuração**, com o Pluggy (`clientId`, `clientSecret`, `itemId`, `since`), o Gmail (`usuario`,
  `senhaDeApp`, `desde`, `ignorar`) e o modelo local (`ollama` e `modelo`, no `email.properties`: o modelo só serve aos
  pedidos).
- O serviço grava os **mesmos arquivos** de hoje (`pluggy.properties`, `email.properties`), na pasta dos dados. O
  arquivo continua sendo a fonte: revogar é apagar a senha na conta ou apagar o arquivo.
- **Segredo só de escrita**: a senha de app e o `clientSecret` nunca voltam ao navegador, ao log nem ao `toString`; a
  tela mostra "configurado". Campo de segredo vazio mantém o que está gravado.
- Um **Testar** por item: Pluggy (a autenticação), Gmail (o login no IMAP e a pasta "Todos os e-mails"), Ollama (o
  endereço responde) e o modelo (está baixado). O teste usa o que está gravado e responde com a mensagem em português.
- **Do celular também**: o tailnet é só do usuário, e o filtro de `Host` (ADR-0025, item 9) já barra outro nome. Contra
  um site aberto no PC, a gravação só aceita `application/json` (o navegador pede preflight, que o Cofre não libera) e o
  endereço do Ollama só aceita a própria máquina.
- **Na demonstração** a seção aparece, mas gravar e testar respondem "Na demonstração nada é gravado nem testado."

## Consequências
- O ADR-0042 é substituído em parte: os itens 4 e 7 saem, o item 3 perde a conferência pelo total e o item 5 perde as
  colunas de tradutor, total e layout. O resto vale.
- Um programa a mais no PC (o Ollama, com uns 3 GB de modelo), opcional; o instalador não o traz.
- Uns 9 s por email na GPU do usuário: a rodada fica mais lenta, mas roda em segundo plano e só os emails que citam o
  valor vão ao modelo.
- Teste nenhum chama o Ollama: os fluxos usam um `FakeOllama`, como o `FakeMailbox`.
- Os ADR-0018 e ADR-0021 passam a citar a tela como o jeito de configurar o arquivo do Pluggy.
- A [#421](https://github.com/Arthur-Luciani/financas/issues/421) (fila em outbox) vem depois e vale sobre o leitor já
  simplificado.

## Fora
Baixar o modelo pela tela (o Testar ensina o `ollama pull`), o Ollama no instalador, modelo por API (o email sairia do
PC), a sugestão de categoria pelo modelo, a leitura do PDF anexo, o "buscar de novo" (é da #421).
