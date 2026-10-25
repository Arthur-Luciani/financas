---
status: substituido-em-parte
substituido-por: [36]
---

# ADR-0014: Livro em partida dobrada, fontes separadas do domínio

## Status
Aceito (2026-10-09). **Substituído em parte pelo [ADR-0036](0036-regras-por-especificidade.md) (2026-10-25), no item 7:** a conta padrão e o "sou eu" deixam de ser do favorecido e viram regras. O resto vale. Decide as questões em aberto de `docs/estudos/redesign/04-conceitos-e-tradeoffs.md`.
A refatoração ainda não foi planejada: o caminho de migração é assunto do próximo ADR.

## Contexto
O Cofre nasceu em cima do PDF mensal do Santander, e o domínio foi moldado pela importação
(`docs/estudos/redesign/02-mapa-do-acoplamento.md`): a transação pertence ao extrato e é identificada
pela linha, a conta é um texto dentro do extrato, o saldo só existe nas bordas do documento,
os meses que existem são os importados, o tipo da transação é o vocabulário do Santander e a
natureza da operação (entrada, estorno, transferência própria) virou a categoria "Não é gasto".

O próximo passo é a integração com o Pluggy (Open Finance), que entrega o mundo como contas
com lançamentos, com status pendente/efetivado, contraparte identificada por CPF/CNPJ e
cartão de crédito com fatura. Nada disso cabe no modelo atual.

O ADR-0009 já previa: "a partida dobrada explícita fica para quando aparecer 'dividir
transação' ou mais de uma conta. Até lá, o Cofre é uma partida dobrada com uma perna
implícita". Este ADR torna a perna explícita.

**Os dados atuais não restringem o modelo** (escolha do usuário). Há um mês importado
(agosto/2026, 46 transações), e o Pluggy trará o histórico de novo, com mais informação. A
versão nova pode nascer com um banco próprio; o que der para migrar do banco atual (categorias,
favorecidos, regras, decisões de agosto) é avaliado depois, sem moldar o desenho.

## Decisões

### 1. Partida dobrada completa
Escolha do usuário, contra o modelo híbrido (lançamento + operação) recomendado no estudo:
mais trabalho agora, em troca de um modelo que comporta cartão, investimentos, dividir
transação e relatórios (balanço e resultado) sem mudar de forma.

- Uma **transação** tem dois ou mais **lançamentos**; cada lançamento está numa **conta** e
  tem um valor com sinal. **Os lançamentos de uma transação somam zero.**
- O sinal segue o ADR-0009, generalizado com a convenção do Beancount: **ativo e despesa
  crescem no positivo; passivo, receita e patrimônio crescem no negativo**. Na conta corrente
  nada muda (negativo = saída). Gastar R$ 10 é `corrente −10 / despesa +10`; receber o salário
  é `corrente +4.100 / receita −4.100`; a dívida do cartão aparece negativa. As telas mostram
  cada saldo com o sinal da sua classe (o *normal balance* do TigerBeetle e do Modern
  Treasury). O Ellerman mostra que sinal e débito/crédito são representações equivalentes:
  não há campo débito/crédito.
- Comece com duas pernas (Fowler) na prática: quase toda transação é a conta acompanhada
  contra uma categoria. O modelo aceita mais pernas desde o início.

### 2. Conta, com cinco classes
Uma só entidade `Account`, com classe e tipo:

| Classe | Tipos | Exemplos | Na tela |
|---|---|---|---|
| **Ativo** | corrente, poupança, conta de pagamento, investimento, dinheiro, **conta própria não acompanhada** | Santander | Conta |
| **Passivo** | cartão de crédito, empréstimo | (futuro) | Conta |
| **Despesa** | categoria de gasto | Mercado, Lazer › Futebol | **Categoria** |
| **Receita** | categoria de receita | Salário, Rendimentos | **Categoria** |
| **Patrimônio** | saldo de abertura, ajustes | Saldo inicial | (interno) |

- **Categoria é uma conta de despesa ou de receita.** É o que mais muda: o agregado
  `Category` deixa de existir separado. Hierarquia (dois níveis, ADR-0003), ordem,
  arquivamento e nomes únicos passam a ser da conta, e valem para todas as classes. **Na
  interface, contas de despesa e receita continuam se chamando "categorias"**; a palavra
  "conta" fica para ativo e passivo.
- O que é de cada tipo (agência e número, instituição, limite e fechamento do cartão) fica
  num valor de detalhes por tipo, não em colunas soltas de todas as contas.
- Contas têm abertura e encerramento; conta encerrada ou categoria arquivada continuam no
  histórico.
- **Contas de sistema:** "A classificar" (suspense, ver item 4), "Saldo inicial" (patrimônio)
  e "Contas próprias não acompanhadas" (ativo, item 7).
- O "conta como gasto" (`counts_as_spending`) desaparece: gasto é a classe despesa.

### 3. Fato e decisão dentro da transação
O ADR-0010 separou fatos de decisões na mesma linha. Na partida dobrada essa separação vira
estrutura:

- **Lançamento de fato:** o lançamento numa conta **acompanhada** (ativo ou passivo) que veio
  de uma fonte. Data, valor, status, meio, descrição, contraparte como a fonte informou. Só
  muda por revisão vinda da fonte (item 8).
- **Lançamento de contrapartida:** o que o usuário ou o app decidiu sobre para onde o dinheiro
  foi ou de onde veio: uma categoria, outra conta sua, o saldo inicial.
- **Decisões da transação:** nome, anotação, extraordinário, a origem da classificação
  (`AUTO` / `RULE` / `MANUAL`, ADR-0002) e a resolução gravada (ADR-0012, item 9).

Classificar uma transação é **trocar a conta do lançamento de contrapartida**. Dividir (mercado:
comida + limpeza) é ter dois lançamentos de contrapartida. A interface mantém uma categoria
por transação até que dividir seja uma feature.

### 4. Pendente de classificação = contrapartida em "A classificar"
Uma transação nova nasce com o lançamento de fato e a contrapartida na conta de sistema
"A classificar". A transação está sempre equilibrada; "pendente" (ADR-0002) é ter
lançamento nessa conta. A revisão, o "A fazer" e a reaplicação das regras olham para ela.

### 5. A natureza da operação é derivada das contas
Não há campo de natureza nem tipo da transação: ele sai das classes das contas envolvidas
(como no Firefly III).

| Lançamentos | Natureza | No Mês |
|---|---|---|
| ativo/passivo → **despesa** | gasto | gasto da categoria |
| **receita** → ativo | receita | entradas |
| ativo → ativo | transferência | fora |
| ativo → **passivo** | pagamento de fatura ou de dívida | fora |
| despesa → ativo (entrada numa categoria de gasto) | reembolso | abate o gasto da categoria (já é assim hoje) |
| só a mesma conta, somando zero | estorno | fora |
| patrimônio ↔ ativo | saldo inicial ou ajuste | fora |
| algo ↔ "A classificar" | pendente | "Sem categoria" |

Com isso, **"Não é gasto" deixa de existir**. Os casos de hoje:

| Hoje em "Não é gasto" | Vira |
|---|---|
| rendimentos, TED/Pix recebidos (`AUTO`) | contrapartida numa **conta de receita** (`AUTO`) |
| Pix devolvido + Pix original (`AUTO`) | **estorno**: as duas pernas na corrente, numa transação só (item 6) |
| saída para "sou eu" (`RULE`) | **transferência** para a conta do "sou eu" (item 7) |

O `TransactionKind` se divide: a **direção** sai do sinal; o **meio** (Pix, TED, boleto, débito,
crédito, tarifa, rendimento…) é fato do lançamento, traduzido pela fonte, com o código original
guardado; a **natureza** é a tabela acima.

### 6. Juntar transações
As fontes entregam cada conta separada: a transferência entre duas contas suas chega como duas
transações (cada uma contra "A classificar"); o Pix devolvido chega separado do Pix original.
**Juntar** é uma decisão que funde duas transações numa só, descartando as contrapartidas em
"A classificar":

- transferência: `corrente −500 / poupança +500`;
- estorno: `corrente −22,57 / corrente +22,57` (cada lançamento com a sua data);
- pagamento de fatura (futuro): `corrente −300 / cartão +300`.

Juntar é sugerido pela conciliação (valores opostos, datas próximas, contraparte que é você ou
uma conta sua) ou automático quando é certo (o estorno pareado de hoje, `AUTO`), fica no
histórico e se desfaz. "Não é a mesma coisa" fica lembrado, como o "Não sugerir" das regras e o
"não é recorrente".

### 7. Favorecido com conta padrão; "sou eu" vira transferência
- A **categoria padrão** do favorecido (ADR-0008) passa a ser a **conta padrão**: normalmente
  uma categoria, mas pode ser uma conta de ativo.
- **"Sou eu" é um favorecido cuja conta padrão é uma conta sua.** Sem conta específica, é a de
  sistema "Contas próprias não acompanhadas". A saída para ele vira transferência, sem
  categoria e fora do Mês.
- O favorecido ganha **identificadores** além dos nomes: CPF/CNPJ e conta (banco/agência/
  número), quando a fonte informa. A resolução procura por documento, depois por conta, depois
  por nome. Com o documento do usuário cadastrado, o "sou eu" pode ser deduzido.
- O lançamento de fato guarda a contraparte como a fonte informou; o favorecido continua
  resolvido e gravado na resolução (ADR-0012, item 9).

### 8. Fontes separadas do domínio
A ingestão vira um contexto próprio, com uma camada de tradução por fonte (o *anticorruption
layer* do DDD; o que o ADR-0001 quis com o parser em `infra` e não completou):

- **Conexão**: uma fonte configurada (o Pluggy, com o seu item; o PDF do Santander) e o mapa
  das contas dela para as contas do Livro.
- **Registro de origem**: o dado bruto como chegou (a linha do PDF, o JSON do Pluggy),
  imutável, com o id externo. Vinculado ao **lançamento de fato** que gerou. Um lançamento
  pode ter vários registros (o mesmo fato visto pelo PDF e pelo Pluggy; o pendente e o
  efetivado).
- **Conciliação**: para cada registro, decide se é lançamento novo, revisão de um existente ou
  remoção. A revisão muda o fato e mantém as decisões, e vai para o histórico de fatos
  (`transaction_fact_change` generalizado). Lançamento que some da fonte é marcado como
  removido, não apagado, porque o Pluggy avisa que ele pode reaparecer.
- **Âncoras de saldo**: "nesta data o saldo desta conta era X", segundo uma fonte (o saldo atual
  do Pluggy; o início e o fim do extrato em PDF). O saldo da conta é sempre **calculado** pelos
  lançamentos; a âncora confere. A conferência do extrato (ADR-0001, item 3) e o encadeamento
  dos meses viram casos particulares.
- **Saldo de abertura**: a primeira âncora de uma conta gera a transação contra "Saldo inicial"
  (o `pad` do Beancount), para a conta ter saldo absoluto mesmo começando no meio da vida.
- O domínio não conhece PDF, linha, extrato, item do Pluggy nem `operationType`.

### 9. O PDF deixa de ser fonte ativa
Escolha do usuário. O Pluggy traz o histórico que o Open Finance libera, que cobre o único mês
importado. Agosto/2026 é conciliado uma vez (os registros do Pluggy casam com os lançamentos do
PDF e as decisões ficam); o PDF fica guardado como registro de origem. O leitor do Santander só
continua se for útil para conferência; não é mais o caminho de entrada.

### 10. Status do lançamento: pendente, efetivado, removido
Escolha do usuário: **pendentes aparecem no Mês e na revisão**, marcados. O mês corrente passa a
existir antes de fechar. A classificação feita no pendente sobrevive quando ele é efetivado,
mesmo com outro id ou alguns centavos de diferença (a conciliação casa os registros). O saldo
efetivado conta só os efetivados; o saldo com pendentes, todos.

### 11. Datas e o mês
- A transação tem a **data da operação** (a da compra); cada lançamento tem a sua **data na
  conta** (o lançamento no extrato, a entrada na fatura). Fowler: as pernas de uma transferência
  podem ter datas diferentes.
- **O Mês, as Tendências e os Recorrentes usam a data da operação; o saldo e a curva da Conta
  usam a data de cada lançamento.** Para débito e Pix, as duas coincidem (como hoje).
- O mês é visão de calendário, não documento. "Os meses que existem" e o "A fazer" passam a
  sair da **cobertura** de cada conta (de quando a quando ela tem lançamentos conferidos), e não
  dos extratos importados (ADR-0013 e ADR-0007 mantêm a regra de mês sem dados fora das médias).

### 12. Receitas com categoria, mínima por enquanto
Escolha do usuário: receitas ganham contas de receita, sem detalhamento agora. Começa com
**Rendimentos** (para onde vai o rendimento da conta, `AUTO`) e **Receitas** (o resto das
entradas, `AUTO`); o usuário cria outras (Salário…) e subcategorias quando quiser, com as
mesmas telas das categorias de gasto.

### 13. O que fica de fora por enquanto
- **Cartão de crédito:** o usuário tem, mas não usa. A classe passivo e o pagamento de fatura
  (item 6) deixam o caminho pronto; fatura, parcelas e a escolha "parcelado no mês da compra ou
  por parcela" ficam para quando ele for conectado.
- **Aplicação automática como conta:** não. O rendimento é pequeno e o dinheiro é, na prática, a
  conta corrente. O rendimento continua lançado na corrente, contra Rendimentos.
- **Conta própria não acompanhada:** existe como conta de sistema (item 7), mas é rara.
- Investimentos com cotas, multimoeda, orçamento e compromissos futuros (parcelas, faturas a
  vencer) como entidade.

## Modelo

```mermaid
classDiagram
    direction LR
    class Account {
        Long id
        AccountClass klass  "ATIVO | PASSIVO | DESPESA | RECEITA | PATRIMONIO"
        AccountType type  "CORRENTE, CARTAO, CATEGORIA, SISTEMA..."
        String name
        Long parentId  "dois níveis"
        int position
        boolean archived
        String systemCode  "A_CLASSIFICAR, SALDO_INICIAL, PROPRIAS_EXTERNAS"
        AccountDetails details  "por tipo"
        LocalDate openedOn
        LocalDate closedOn
    }
    class Transaction {
        Long id
        LocalDate date  "data da operação"
        Classification source  "AUTO | RULE | MANUAL"
        boolean extraordinary
        String title
        String note
        Resolution resolution
    }
    class Entry {
        Long id
        long accountId
        BigDecimal amount  "com sinal"
        LocalDate postedOn  "data na conta"
        EntryStatus status  "PENDENTE | EFETIVADO | REMOVIDO"
        Channel channel  "só no lançamento de fato"
        Counterparty counterparty  "como a fonte informou"
        String description
    }
    class BalanceAssertion {
        long accountId
        LocalDate date
        BigDecimal balance
        long sourceRecordId
    }
    class SourceRecord {
        long connectionId
        String externalId
        String payload  "bruto"
        Instant receivedAt
        Long entryId
    }
    class Payee {
        Set identifiers  "documento, conta, nomes"
        String nickname
        Long defaultAccountId  "categoria ou conta sua"
    }
    Transaction "1" *-- "2..*" Entry : somam zero
    Entry "*" --> "1" Account
    Account "0..1" <-- "*" Account : parentId
    Account "1" -- "*" BalanceAssertion
    SourceRecord "*" --> "0..1" Entry : vínculo
    Payee --> Account : conta padrão
```

## Os casos reais

| Caso | Lançamentos | Natureza |
|---|---|---|
| Débito no mercado | Corrente −87,40 / Mercado +87,40 | gasto |
| Futebol | Corrente −55,00 / Esporte › Futebol +55,00 (`RULE`) | gasto |
| Salário | Corrente +4.100 / Receitas −4.100 (`AUTO`) | receita |
| Rendimento | Corrente +0,57 / Rendimentos −0,57 (`AUTO`) | receita |
| Pix devolvido | Corrente −22,57 (dia 5) / Corrente +22,57 (dia 7), juntadas (`AUTO`) | estorno |
| Pix para "sou eu" | Corrente −500 / Contas próprias não acompanhadas +500 | transferência |
| Pix recebido sem regra | Corrente +40 / A classificar −40 → classificado como Receitas ou como reembolso numa categoria de gasto | receita ou reembolso |
| Bateria (extraordinária) | Corrente −3.200 / Hobbies › Música +3.200, extraordinário | gasto (fora do dia a dia) |
| Saldo de abertura | Corrente +1.234,56 / Saldo inicial −1.234,56 | ajuste |
| Compra no cartão (futuro) | Cartão −120 / Restaurantes +120 | gasto, na data da compra |
| Pagamento da fatura (futuro) | Corrente −300 / Cartão +300, juntadas | pagamento de fatura |

## O que continua igual
- O motor de regras (ADR-0012): condições sobre o lançamento de fato (contraparte, descrição,
  meio no lugar do tipo, direção, valor, dia; novas: conta e documento) e ações (nome,
  **conta de contrapartida** no lugar de categoria, extraordinário). Prioridade, prévia,
  sugestões, reaplicação e resolução gravada valem como hoje.
- `MANUAL` nunca é sobrescrito; `AUTO` e `RULE` são reaplicados.
- O histórico (ADR-0010): toda decisão num lote, com antes e depois, e desfazer. Juntar e separar
  transações também são decisões. Revisão de fato vinda da fonte vai para o histórico de fatos.
- Revisão, sidebar, nome, anotação, extraordinário, recorrentes, tendências e a tela Conta como
  comportamento; muda só de onde leem.
- Pacotes por agregado (ADR-0001), agora com `account` absorvendo `category`, e com a ingestão
  num contexto próprio.

## Consequências
- O Cofre passa a ter **balanço** (ativo − passivo, por conta) e **resultado** (receitas −
  despesas, por categoria) como visões da mesma base. O "Sobrou" do Mês é o resultado.
- Cartão, investimentos e dividir transação deixam de exigir mudança de modelo.
- **Toda escrita precisa equilibrar**: importar, classificar, juntar e desfazer produzem
  transações que somam zero. É um invariante a mais em cada caso de uso, e o principal risco da
  refatoração.
- Categorias e contas compartilham a mesma tabela e as mesmas regras de nome único, ordem e
  arquivamento. Uma categoria não pode ter o nome de uma conta.
- A refatoração é grande: muda `Transaction`, `Category`, `Payee`, `Rule`, o `Classifier`, o
  histórico e todas as leituras. Como os dados não restringem o desenho, o risco está no
  código, não na migração.
- `docs/dominio.md` só muda quando a implementação mudar (ele descreve o que existe).

## Referências
- Estudo completo em `docs/estudos/redesign/` (inventário, acoplamento, referências, trade-offs, esboço).
- W. E. McCarthy, *The REA Accounting Model* (1982); G. Geerts e W. E. McCarthy, *Extended-REA*
  (2002).
- D. Ellerman, *On Double-Entry Bookkeeping: The Mathematical Treatment* (2014).
- M. Fowler, *Accounting Patterns* (source × processing data, two-legged e multi-legged
  transactions, posting rules).
- Beancount (contas em cinco classes, asserção de saldo, `pad`), GnuCash, Firefly III (natureza
  pela classe das contas), Actual Budget e Maybe (transferência como junção, âncoras de saldo).
- TigerBeetle e Modern Treasury (pendente como estado, *normal balance*).
- Open Finance Brasil (especificação de contas e cartões) e Pluggy (contas, transações, faturas).
- E. Evans, *Domain-Driven Design* (bounded context, anticorruption layer).
