---
status: substituido-em-parte
substituido-por: [14, 16]
---

# ADR-0010: Separar fatos de decisões — extrato guardado e histórico de decisões

## Status
Aceito (2026-10-02). Continua o ADR-0009. As quatro entregas estão feitas.

**Depois do corte (v1.0.0, 2026-10-12):** Generalizado pelo ADR-0014 (item 3: fato e decisão dentro da transação) e pelo ADR-0016 (histórico por fotografia de qualquer agregado).

## Contexto
Uma transação do Cofre mistura dois tipos de dado na mesma linha de `bank_transaction`:

| Fatos (o que o banco disse) | Decisões (o que o usuário ou o app decidiu) |
|---|---|
| data, data da compra, tipo, descrição, favorecido, nº do documento, valor | categoria, origem (`AUTO`/`RULE`/`MANUAL`), extraordinário, nome, anotação |

Os fatos nunca são alterados pelo código. As decisões são **sobrescritas sem histórico**,
o que deixa três lacunas:

1. **Não dá para responder "por que esta transação virou Futebol, e quando?".** O
   cadastro do favorecido é reaplicado em lote (ADR-0008), e o efeito some na próxima
   mudança.
2. **Não há desfazer fora da sessão de revisão.** O `ReviewResult` desfaz uma decisão da
   revisão, mas uma correção na gaveta ou uma mudança na tela Favorecidos que mexe em 30
   transações não tem volta.
3. **O extrato original não é guardado** (só o hash do PDF e as linhas já interpretadas).
   Se o leitor do Santander tiver um bug, não dá para reler sem os PDFs, e o "mês já
   importado" impede importar de novo.

A literatura converge (Fowler, *Patterns for Accounting* e *Retroactive Event*; Square
*Books*; Helland, *Immutability Changes Everything*): **guardar os fatos para sempre,
registrar as decisões só acrescentando, e calcular o resto.** Das três formas de
corrigir que o Fowler descreve, o Cofre usa a substituição, que é a que perde a história.

O Cofre é de um usuário, com dezenas de transações por mês. Event sourcing completo
(reconstruir tudo a partir de eventos) seria desproporcional. O que se quer é o estado
atual como hoje, mais um **registro de quem mudou o quê**, que permita explicar e desfazer.

## Decisões propostas

### 1. O extrato original fica guardado
- Tabela nova `statement_file (statement_id PK, content BLOB, content_type, size)` com o
  arquivo como foi enviado. Fica **dentro do banco** para entrar no backup do ADR-0009 (um
  extrato tem dezenas de KB; doze por ano não pesam). Escolha do usuário, contra uma pasta
  ao lado do banco, que o backup não cobriria.
- `bank_transaction.raw_text`: o texto original das linhas daquela movimentação, como
  saiu do PDF. Serve para mostrar "como estava no extrato" e para conferir uma releitura.
- **Extratos antigos:** reenviar o mesmo PDF de um mês já importado (mesmo hash) guarda o
  arquivo que faltava, em vez de só dizer "já importado".

### 2. Reprocessar um extrato
Quando o leitor for corrigido, o mês pode ser relido a partir do arquivo guardado:

1. lê de novo e confere os saldos (se não baterem, nada muda);
2. casa cada linha nova com uma transação existente pela **posição**; se o número de
   linhas mudou, casa por data + valor + favorecido, na ordem;
3. as que casaram ficam com os **fatos novos e as decisões de antes**; as novas entram
   pendentes; as que sumiram são removidas;
4. tudo vira um único lote no histórico (item 3), então dá para desfazer.

A tela mostra a diferença antes de aplicar ("3 linhas mudam, 1 nova, 0 somem").

### 3. Histórico de decisões, só de inclusão
Duas tabelas que **nunca** recebem `UPDATE` nem `DELETE`:

- `change_batch`: uma ação do usuário ou do app (`id`, `at`, `cause`, `summary`).
  `cause` é `REVIEW`, `DRAWER`, `PAYEE` (tela Favorecidos), `IMPORT`, `STARTUP`,
  `REPROCESS` ou `UNDO`. `summary` é um texto como "Sempre: Aurora → Lazer".
- `transaction_change`: o antes e o depois de **uma** transação naquele lote
  (`batch_id`, `transaction_id`, categoria/origem/extraordinário/nome/anotação antes e
  depois).
- `payee_change`: o antes e o depois do cadastro de **um** favorecido no lote, como
  fotografia JSON (apelido, categoria padrão, "sou eu", nomes do extrato, regras). Junta e
  separação também ficam aqui.

O estado atual continua em `bank_transaction` e `payee`; o histórico é a trilha de
auditoria. Quem grava é a camada de aplicação, numa única peça (um "registrador de
mudanças" em volta dos casos de uso), para nenhum caminho escapar. O `ReviewResult`
passa a ser só o id do lote.

### 4. Desfazer qualquer lote
Desfazer um lote aplica os "antes" das suas linhas e grava um lote novo com `cause =
UNDO` (o histórico não apaga nada; desfazer o desfazer é refazer).

Dá para desfazer **qualquer lote sem conflito**: permitido se nenhuma das transações ou
favorecidos dele mudou depois; senão, a tela diz quais lotes posteriores desfazer antes.
Escolha do usuário, contra só desfazer em pilha (o mais recente primeiro).

### 5. Onde o usuário vê isso (escolha do usuário: gaveta e tela Atividade)
- **Na gaveta:** "Histórico" da transação: "02/10 · Revisão: Pessoas → Hobbies ›
  Futebol", "05/10 · Favorecidos: regra 'quando for R$ 55' → nome Futebol". A gaveta já
  está no limite de altura (ADR-0004/0008), então o histórico **troca o conteúdo** da
  gaveta (um link "Histórico" no cabeçalho e "← Voltar") em vez de somar uma seção.
- **Tela Atividade** (em Ajustes): os últimos lotes, do mais novo para o mais velho, com
  o resumo, quantas transações mudaram e o botão Desfazer.

## Fora do escopo
- Event sourcing completo (estado reconstruído a partir dos eventos). O estado continua
  sendo a tabela; o histórico explica e desfaz.
- Histórico de categorias (renomear e arquivar). Elas mudam pouco, e o histórico guarda o
  id.
- Partida dobrada e dividir transação (ADR-0009).

## Migração (expandir, ADR-0009)
Só **acrescentar**: a V10 (entrega 1) cria `statement_file` e `bank_transaction.raw_text`
(nula nos meses antigos); a V11 (entrega 2) cria `change_batch`, `transaction_change` e
`payee_change`. Nenhuma tabela ou coluna existente muda, então o jar anterior continua
funcionando com o banco novo.

## Entregas
1. **Extrato guardado** (feita). `statement_file`, `raw_text` (V10), guardar o arquivo no
   import e ao reenviar o mesmo PDF (completando também o `raw_text` dos meses antigos,
   quando as linhas batem por posição, data e valor); "como estava no extrato" num balão
   (📄) no cabeçalho da gaveta, sem ocupar altura. O resultado do import ganhou
   `archived`.
2. **Histórico** (feita). As três tabelas (V11), com gatilhos que recusam `UPDATE` e
   `DELETE`. O registrador (`ChangeRecorder`) abre um lote em cada ponto de entrada
   (`within(REVIEW, …)` etc.; um lote dentro de outro entra no de fora) e os repositórios
   de transações e favorecidos que os casos de uso recebem (`RecordingTransactionRepository`,
   `RecordingPayeeRepository`, decorando os de JDBC) anotam o antes e o depois de cada
   gravação. Várias gravações da mesma transação viram uma mudança; o que voltou ao que
   era e o lote vazio não entram; **mudar uma decisão fora de um lote é erro**, para nenhum
   caminho escapar. `GET /api/history` e `GET /api/transactions/{id}/history`; o 🕘 na
   gaveta troca a correção pela linha do tempo; tela Atividade em Ajustes (só leitura).
   `transaction_change` não tem FK para `bank_transaction`, para o histórico sobreviver a
   uma linha que some ao reprocessar.
3. **Desfazer** (feita). `POST /api/history/{id}/undo`: o conflito é pelo **estado**
   (cada transação e favorecido do lote precisa estar como o lote deixou); com conflito,
   409 com os lotes posteriores que mexeram nas mesmas coisas. Sem conflito, os "antes"
   voltam num lote `UNDO` ligado ao desfeito (`undoes_batch_id`, V12), favorecidos
   primeiro (os que mudaram, depois sai o criado, por fim volta o apagado com o mesmo id,
   `PayeeRepository.restore`). Desfazer um desfazer é refazer, e os resumos não encadeiam
   prefixos. O desfazer próprio da revisão (`/api/review/undo` e `UndoReviewUseCase`)
   saiu: as respostas da revisão, da gaveta e de Favorecidos trazem o `batchId`
   (`ChangeRecorder.lastBatchId`), e o aviso oferece "Desfazer". A gaveta salva nome e
   categoria numa chamada só (`POST /api/transactions/{id}/correction`), um lote só.
   Limite: salvar cadastro e regras juntos na tela Favorecidos ainda são dois lotes (o
   "Desfazer" do aviso desfaz o último).
4. **Reprocessar extrato** (feita). `GET`/`POST /api/statements/{id}/reprocess` e a tela
   Extratos (Ajustes). Só relê se a conta, o mês e os saldos batem com os gravados. O
   casamento (`StatementMatcher`) é pela posição quando o número de linhas é o mesmo;
   senão por data + valor + favorecido, depois por data + valor. Mudar só de posição, ou só
   completar o texto original que faltava, não aparece como diferença. Reprocessar muda
   **fatos**, que o histórico de decisões não cobria: a V13 cria `transaction_fact_change`
   (só de inclusão), com a fotografia completa antes e depois de cada linha afetada. O
   registrador anota fatos em qualquer lote menos o import (transação nova do extrato não é
   mudança a desfazer). O desfazer volta decisões e depois fatos (sai a linha que entrou,
   volta com o mesmo id a que saiu), passando por posições temporárias porque a posição no
   extrato é única.

## Consequências
- Toda decisão passa a ter autor, hora e motivo. O "por quê" sai do histórico, não da
  memória.
- Um bug no leitor deixa de ser irreversível: corrige o código e reprocessa o mês.
- O banco cresce com o histórico. No volume de um usuário são milhares de linhas por ano,
  sem impacto real; se um dia pesar, os lotes antigos podem ser compactados.
- Os casos de uso que mudam decisões ganham uma dependência a mais (o registrador). É o
  custo de não deixar nenhuma mudança fora do histórico.

## Referências
- Martin Fowler, *Patterns for Accounting* (substituição, estorno e diferença) e
  *Retroactive Event*.
- Square, *Books, an immutable double-entry accounting database service*.
- Pat Helland, *Immutability Changes Everything* (CIDR 2015): fatos guardados para
  sempre, o resto calculado.
- JUXT, *Bitemporality: More Than a Design Pattern* (quando aconteceu × quando foi
  registrado).
