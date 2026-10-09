# 4. Conceitos e trade-offs

As decisões de modelagem que o redesenho exige, cada uma com alternativas, o que custam e
uma inclinação. A inclinação **não é decisão**: é o ponto de partida para a conversa.

| # | Decisão | Inclinação |
|---|---|---|
| D1 | Onde fica a fronteira entre domínio e fonte | Contexto de **ingestão** separado, com tradutor por fonte |
| D2 | O que é uma conta, e como modelar os tipos | Entidade com **classe** (ativo/passivo) e **tipo**, detalhes por tipo |
| D3 | Transação: quantas pernas? | **Lançamento por conta + operação que agrupa** (híbrido) |
| D4 | Meio, direção e natureza | **Três coisas separadas**; natureza é resolvida como a categoria |
| D5 | Contraparte | **Identificadores** (documento, conta, nomes) em vez de só nome |
| D6 | Fonte e proveniência | **Registro de origem** imutável, vinculado ao lançamento |
| D7 | Saldo | **Calculado** dos lançamentos, conferido contra **âncoras** |
| D8 | Tempo: qual data define o mês | **Data da operação** (competência) para gasto; data de lançamento para saldo |
| D9 | Status e ciclo de vida | **Pendente / efetivado / cancelado** no lançamento |
| D10 | Compromissos (o futuro) | Deixar espaço, não construir agora |
| D11 | A que a categoria se prende | À **operação**, com espaço para dividir |
| D12 | O mês | **Visão de calendário** sobre a cobertura das contas |

---

## D1. A fronteira: Livro × Fontes

**Pergunta:** o que o domínio sabe sobre de onde vieram os dados?

| | Alternativa | Custo |
|---|---|---|
| a | **Um contexto só** (hoje): o domínio recebe `StatementLine` e conhece `Statement` | Cada fonte nova estica o domínio; o PDF e o Pluggy competem pelo mesmo modelo |
| b | **Contexto de ingestão separado**: fontes, registros de origem, tradutores, conciliação. Entrega ao domínio só lançamentos normalizados e âncoras de saldo | Um contexto a mais e uma tradução explícita. É o que o ADR-0001 quis e não completou |
| c | **Event sourcing completo**: tudo é evento, estado é projeção | Já descartado no ADR-0010 por desproporcional; nada mudou |

**Inclinação: (b).** Quatro contextos:

```mermaid
flowchart LR
    subgraph fontes["Fontes (ingestão)"]
        PDF[Extrato PDF<br/>Santander]
        PLG[Pluggy<br/>webhooks]
        MAN[Digitação]
        REG[(Registros<br/>de origem)]
        CON[Conciliação<br/>dedupe, pendente→efetivado]
    end
    subgraph livro["Livro"]
        ACC[Contas]
        ENT[Lançamentos]
        OPR[Operações]
        ANC[Âncoras de saldo]
    end
    subgraph classif["Classificação"]
        CAT[Categorias]
        PAY[Contrapartes / Favorecidos]
        RUL[Regras]
        RES[Resolução, revisão, histórico]
    end
    subgraph analise["Análise"]
        MES[Mês] --- TEN[Tendências] --- REC[Recorrentes] --- PAT[Patrimônio / Conta]
    end
    PDF & PLG & MAN --> REG --> CON -->|"lançamentos normalizados,<br/>âncoras, revisões de fato"| livro
    livro --> classif
    livro & classif --> analise
```

- **Fontes** fala a língua de cada fonte e termina numa tradução. Aqui ficam: formato pelo
  conteúdo (ADR-0005), PDF guardado, conferência do documento, casamento por posição, o id
  do Pluggy, o webhook, a remoção idempotente, o "reaparece no próximo sync".
- **Livro** é o domínio financeiro: contas, lançamentos, operações, saldos. Não sabe o que é
  PDF.
- **Classificação** é o que o Cofre tem de melhor hoje (ADR-0002, 0003, 0008, 0012) e muda
  pouco: passa a classificar **operações** em vez de linhas.
- **Análise** são as leituras (Mês, Tendências, Recorrentes, Conta), que passam a depender de
  contas e cobertura, não de extratos.

Pacotes por agregado (ADR-0001) continuam valendo dentro de cada contexto.

---

## D2. Conta

**Pergunta:** o que é uma conta e como representar "mais de um tipo"?

**O que uma conta precisa ter** (consenso das referências):

| Atributo | Por quê |
|---|---|
| id próprio | Hoje é um texto |
| nome dado pelo usuário | "Santander", "Nubank roxinho" |
| instituição | banco/emissor (código COMPE/ISPB quando houver) |
| identificação na instituição | agência/número; no cartão, os 4 últimos dígitos |
| **classe**: ativo ou passivo | define o sinal do saldo e como entra no patrimônio |
| **tipo** | corrente, poupança, pré-paga, cartão de crédito, investimento, dinheiro… |
| moeda | BRL; deixar o campo evita retrabalho |
| abertura / encerramento | conta encerrada continua no histórico |
| **participa do dia a dia?** | o "on/off budget" do Actual: a aplicação automática é sua, mas não é "gasto" movê-la |
| ligação com a fonte | vive no contexto de Fontes (conta do Pluggy ↔ conta do Livro), não aqui |

**Tipos que fazem sentido para o Cofre:**

| Tipo | Classe | Exemplo | Detalhes próprios |
|---|---|---|---|
| Conta corrente | ativo | Santander | cheque especial (limite) |
| Poupança | ativo | | |
| Conta de pagamento | ativo | carteira digital | |
| Investimento | ativo | aplicação automática, CDB, caixinha | saldo bruto × líquido; fora do dia a dia |
| Dinheiro | ativo | carteira física | sem fonte; só digitação e âncoras |
| Cartão de crédito | **passivo** | | limite, dia de fechamento, dia de vencimento, faturas |
| Empréstimo / financiamento | passivo | | (futuro) |

**Alternativas para os tipos:**

| | Alternativa | Custo |
|---|---|---|
| a | **Enum de tipo + campos opcionais** na mesma entidade | Simples; campos de cartão nulos na corrente |
| b | **Tipo delegado**: `Account` comum + um valor de detalhes por tipo (`CreditCardTerms`, `OverdraftTerms`) | Uma indireção; cada tipo só tem o que é dele. É o `delegated_type` do Maybe |
| c | **Hierarquia de contas** à la Beancount (`Assets:Santander:Corrente`) | Expressiva para relatórios, mas nome vira estrutura |
| d | **Herança** (`CreditCardAccount extends Account`) | Prende o comportamento comum ao tipo; difícil de persistir no Spring Data JDBC |

**Inclinação: (b), começando como (a).** A classe (ativo/passivo) deriva do tipo. O cartão
é o único tipo com comportamento próprio relevante agora (fatura, fechamento).

**Questão a decidir:** a **aplicação automática** do Santander vira conta? Hoje ela é
invisível (ADR-0011: "o usuário não mexe nela") e o rendimento aparece como entrada. O
Pluggy informa o saldo aplicado (`automaticallyInvestedBalance`). Com conta, o patrimônio
fica certo e as aplicações/resgates viram transferências; sem conta, ela continua fora.

---

## D3. Transação: quantas pernas?

**Pergunta central do redesenho.** Como representar uma movimentação financeira para que
gasto, receita, transferência, pagamento de fatura, aplicação e estorno sejam todos
naturais?

### Alternativa A: lançamento por conta + vínculos (o atual, generalizado)

Cada conta tem os seus lançamentos com sinal. A transação **é** o lançamento. Transferência
é um **vínculo** entre dois lançamentos de contas diferentes (Actual, Maybe).

```mermaid
classDiagram
    direction LR
    Conta "1" -- "*" Transacao
    Transacao "0..1" -- "0..1" Transferencia : saída
    Transacao "0..1" -- "0..1" Transferencia : entrada
    class Transacao {
        conta
        data
        valor com sinal
        categoria
        nome
    }
```

| A favor | Contra |
|---|---|
| Menor distância do código atual | A "operação" fica implícita: o pagamento da fatura são duas transações e um vínculo, e a classificação precisa saber que, quando há vínculo, não há categoria |
| As fontes entregam exatamente isso (por conta) | Estorno, dividir e aplicação/resgate viram cada um um vínculo diferente |
| Somar é trivial | O invariante (as duas pontas somam zero) mora no vínculo, não na operação |

### Alternativa B: partida dobrada completa

Uma **transação** tem 2 ou mais **pernas** (postings) que somam zero. Contrapartes e
categorias são **contas** de receita/despesa (Beancount, GnuCash, Firefly).

```mermaid
classDiagram
    direction LR
    Transacao "1" *-- "2..*" Perna
    Perna "*" --> "1" Conta
    class Conta {
        tipo  "ATIVO | PASSIVO | RECEITA | DESPESA | PATRIMONIO"
    }
    class Perna {
        valor com sinal
    }
```

| A favor | Contra |
|---|---|
| Conservação garantida: toda transação soma zero | **Categoria vira conta**: hierarquia, arquivar, "conta como gasto", regras e resolução precisam ser reescritas sobre contas de despesa |
| Transferência, fatura, aplicação, dividir: tudo é a mesma forma | Toda importação precisa produzir a **outra perna** já na entrada, antes de classificar. Sem categoria, ela vai para uma conta de "a classificar" (suspense), e classificar vira **mover a perna** |
| Balanço e resultado são visões da mesma base | A fonte entrega as duas pontas de uma transferência separadas e em momentos diferentes: o casamento continua necessário |
| Literatura e ferramentas maduras | Modelo mental mais pesado para um app de um usuário |

### Alternativa C: lançamento (fato) + operação (interpretação), o híbrido

Separar o que a **fonte diz** do que **o usuário/app entende**, que é a distinção que o
ADR-0010 já fez entre fatos e decisões, levada para o nível das entidades:

- **Lançamento** (`Entry`): um fato numa conta. Imutável a não ser por revisão vinda da
  fonte. Data, valor com sinal **na perspectiva da conta**, status, meio, descrição,
  contraparte informada. É o que o Fowler chama de *source data*.
- **Operação** (`Operation`): o evento econômico (REA). Agrupa **1 ou mais lançamentos** e
  carrega as decisões: **natureza**, categoria, nome, anotação, extraordinário.

| Operação | Lançamentos | Natureza | Categoria |
|---|---|---|---|
| Compra no débito | 1 (corrente, −) | gasto | Mercado |
| Pix para o Beltrano | 1 (corrente, −) | gasto | Futebol |
| Salário | 1 (corrente, +) | receita | (receita: Salário) |
| Compra no cartão | 1 (cartão, + dívida) | gasto | Restaurantes |
| Pagamento da fatura | 2 (corrente −, cartão − dívida) | pagamento de fatura | — |
| Transferência para outra conta sua | 2 (uma −, outra +) ou 1 se a outra não é acompanhada | transferência | — |
| Estorno | 2 (a compra e a devolução) | estorno | herda da compra; somam zero |
| Rendimento | 1 (+) | receita (rendimento) | — |

**Invariantes:**
- Toda operação tem pelo menos um lançamento; todo lançamento pertence a exatamente uma
  operação (no início, cada lançamento nasce com a sua operação de um lançamento só).
- Operação **interna** (transferência, pagamento de fatura, aplicação/resgate): os
  lançamentos somam zero (na mesma moeda) e as contas são todas suas. É o invariante de
  conservação da partida dobrada, **só onde ele importa**.
- Operação **externa** (gasto, receita): o valor que sai ou entra no conjunto das suas
  contas é a soma dos lançamentos. A "outra perna" é implícita: é a categoria (ou a
  contraparte). É o "partida dobrada com uma perna implícita" que o ADR-0009 já descreve.

| A favor | Contra |
|---|---|
| Preserva Category, Rule, Classifier, Resolution, revisão: classificam **operações** | Duas entidades onde hoje há uma; quase todas as operações terão um lançamento só |
| Natureza da operação deixa de ser categoria (fim do "Não é gasto" como muleta) | Agrupar lançamentos em operações (casar a fatura, a transferência, o estorno) é um algoritmo novo, com sugestão e confirmação |
| O lançamento é o ponto de encontro com as fontes; a operação nunca vê PDF ou JSON | Pendente que muda de id, lançamento que some: a operação precisa sobreviver (ver D9) |
| Pode evoluir para B depois (as operações viram transações com pernas explícitas) | |

**Inclinação: (C).** Ela é a leitura literal de três referências ao mesmo tempo: Fowler
(*source* × *processing data*; começar com duas pernas), REA (o evento econômico como
unidade, agrupando os movimentos) e o próprio ADR-0010 (fatos × decisões).

**Variante a considerar (C′):** guardar só o lançamento e tratar a operação como **vínculo
opcional** (quando há 2+ lançamentos). Fica mais perto de A; o custo é que as decisões
moram no lançamento quando ele está sozinho e na operação quando está agrupado, que é
justamente a ambiguidade que se quer evitar.

---

## D4. Meio, direção e natureza

**Pergunta:** como substituir o `TransactionKind`?

| Conceito | Pertence a | Valores | De onde vem |
|---|---|---|---|
| **Direção** | Lançamento | entrada / saída | **Derivada do sinal**; não precisa ser guardada |
| **Meio** | Lançamento | Pix, TED, DOC, boleto, débito, crédito, tarifa, saque, depósito, rendimento, outro | **Fato** da fonte, traduzido; guardar também o código original |
| **Natureza** | Operação | gasto, receita, transferência, pagamento de fatura, aplicação, resgate, estorno, ajuste | **Decisão**, resolvida como a categoria: `AUTO` / `RULE` / `MANUAL` |

O que cada comportamento atual passa a usar:

| Hoje | Depois |
|---|---|
| `INCOME = {TRANSFER_RECEIVED, PIX_RECEIVED, INVESTMENT_YIELD}` → "Não é gasto" | entrada **externa** → natureza receita (`AUTO`); o meio "rendimento" → receita/rendimento |
| `PIX_RETURNED` + `PIX_SENT` → estorno | operação **estorno** agrupando os dois lançamentos (vale para qualquer meio, inclusive `ESTORNO` do cartão) |
| saída para "sou eu" → "Não é gasto" | natureza **transferência** (para conta sua acompanhada ou não) |
| "Rendimento da aplicação" como nome | nome derivado da natureza/meio |
| condição "tipo" nas regras | condições "meio" e "natureza" |
| rendimentos somados no front | agrupar por natureza "rendimento" vinda do backend |
| `accepts(amount)` | coerência meio × sinal continua no tradutor da fonte (é verificação de leitura) |

**Alternativa ao enum de meio:** um código em níveis como o ISO 20022 (domínio / família /
subfamília). Para o Cofre, um enum curto mais o código original da fonte (`PIX ENVIADO OPEN
FINANCE`, `operationType = PIX`) basta.

**Questão a decidir:** a **natureza "receita"** e a **categoria** convivem? Hoje entradas vão
para "Não é gasto" e não têm categoria. Com natureza, a receita poderia ganhar categoria
própria (Salário, Rendimentos, Reembolsos), como no Firefly (contas de receita) e no
Beancount (`Income:…`). Isso abre o "reembolso como entrada que abate uma categoria de
gasto" que o ADR-0008 deixou para depois.

---

## D5. Contraparte

**Pergunta:** como identificar quem está do outro lado?

Hoje: o nome normalizado é a chave (`payee_alias.counterparty_key`), e o favorecido junta
nomes. O Open Finance traz mais:

| Identificador | Fonte | Força |
|---|---|---|
| CPF/CNPJ | Open Finance (`partieCnpjCpf`), Pluggy (`paymentData.*.documentNumber`, `merchant.cnpj`) | **forte** |
| Conta (banco/agência/número) | Open Finance, Pluggy | forte, e diz se é **conta sua** |
| Tipo de pessoa | Open Finance (`partiePersonType`) | substitui `looksLikePerson` |
| Merchant (nome fantasia, CNAE, MCC) | Pluggy, cartão (`payeeMCC`) | bom para sugerir categoria |
| Nome | todas | fraco (cortado, varia) |

**Inclinação:** o `Payee` passa a ter **identificadores** de vários tipos (documento, conta,
nome normalizado), e o lançamento guarda a contraparte **como a fonte informou** (um valor,
não uma referência). A resolução "qual favorecido é este lançamento" continua sendo
calculada e gravada (como hoje na `Resolution`), com a ordem: documento → conta → nome.

**"Sou eu" deixa de ser cadastro e vira dedução:** contraparte com o seu CPF, ou conta de
destino que é uma das suas contas → a natureza é transferência. O cadastro manual continua
para quando a fonte não traz documento (o PDF).

**Intermediários** (PIX Marketplace, Mercado Pago, PagSeguro): continuam sendo um caso
(`GENERIC`), mas o Pluggy às vezes informa o `merchant` real por trás. O modelo deveria
distinguir **contraparte informada** (o intermediário) de **contraparte real** (quando se
sabe).

---

## D6. Fonte e proveniência

**Pergunta:** como guardar o que cada fonte disse sem que o domínio dependa disso?

Conceitos do contexto de Fontes:

| Conceito | O que é | Hoje |
|---|---|---|
| **Fonte** | um tipo de origem: PDF Santander, Pluggy, digitação | o `StatementFormat` |
| **Conexão** | uma instância: "Pluggy item X", "PDFs do Santander conta Y". Mapeia contas da fonte para contas do Livro | não existe |
| **Documento de origem** | um arquivo recebido (PDF), com hash | `statement_file` |
| **Registro de origem** | um fato bruto: uma linha do PDF, um JSON de transação do Pluggy. Imutável; nova versão = novo registro | `raw_text` |
| **Vínculo** | registro de origem → lançamento. Um lançamento pode ter **vários** registros (o PDF e o Pluggy viram o mesmo; o pendente e o efetivado) | implícito (`statement_id` + `line_number`) |
| **Conciliação** | decidir, para cada registro novo, se é lançamento novo, revisão de um existente, ou remoção | `StatementMatcher`, import |

**Política de revisão de fatos** (generaliza ADR-0010, item 4):
- registro novo sem par → lançamento novo, operação nova pendente de classificação;
- registro que casa com um lançamento → os **fatos** do lançamento podem mudar (valor,
  data, status); as **decisões** da operação ficam; a mudança vai para o histórico de fatos;
- registro que some da fonte → o lançamento fica **marcado como removido pela fonte** (não
  apagado na hora: o Pluggy avisa que pode reaparecer), e some das análises.

**Questão a decidir:** os **PDFs já importados** viram registros de origem de uma fonte
"PDF Santander" e continuam valendo? E quando o Pluggy trouxer os mesmos meses (histórico
de até 12 meses), a conciliação casa os dois e o lançamento fica com dois registros. Isso
preserva o histórico de decisões e o texto original.

---

## D7. Saldo

**Pergunta:** o saldo é guardado ou calculado?

| Saldo | O que é | Fonte |
|---|---|---|
| **Calculado** | soma dos lançamentos efetivados da conta até a data | Livro |
| **Informado** (âncora) | "em tal data o saldo era X", segundo uma fonte | PDF (início/fim do mês, fim de cada dia), Pluggy (saldo atual; às vezes o saldo depois de cada transação) |
| **Com pendentes** | calculado + pendentes | Livro (Modern Treasury: *pending balance*) |
| **Disponível** | o que dá para gastar (inclui limite, cheque especial) | Pluggy (`bankData`, `creditData`) |

**Inclinação:** o saldo é sempre **calculado**; as âncoras são **asserções** (Beancount
`balance`) que conferem o calculado. A conferência do extrato vira caso particular:

| Hoje | Depois |
|---|---|
| saldo inicial + linhas = saldo final, senão recusa | âncoras do documento conferem os lançamentos do intervalo; se não batem, a **ingestão** recusa (política do PDF) |
| `continuesFrom`: o fim de um mês é o início do seguinte | **cobertura contínua**: entre duas âncoras consecutivas, calculado = informado |
| saldo atual = fim do último extrato | saldo atual = calculado; a âncora mais recente diz até quando ele está conferido |

**Saldo inicial da conta:** a primeira âncora (ou um lançamento de abertura, como o
`opening_anchor` do Maybe e o `pad` do Beancount). Sem isso, uma conta que começa no meio da
vida não tem saldo absoluto.

**Cartão de crédito:** o saldo é a dívida (passivo). Ele se decompõe em **faturas** (fechada
a pagar, aberta, futuras com parcelas). Fatura é um agrupamento de lançamentos do cartão por
ciclo, com vencimento; pode ser modelada como entidade do Livro ou só como visão.

---

## D8. Tempo: qual data define o mês?

**As datas de um fato:**

| Data | Exemplo | Quem informa |
|---|---|---|
| da **operação** | dia da compra | PDF (`purchaseDate` no débito), cartão (`transactionDate`, `purchaseDate` nas parcelas) |
| de **lançamento** | dia em que a conta foi movimentada | todas (`date`) |
| de **fatura** | dia em que entrou na fatura | cartão (`billPostDate`) |
| de **vencimento/pagamento** | dia de pagar a fatura | fatura (`dueDate`) |
| de **registro** | quando o Cofre soube | o próprio Cofre |

**Pergunta:** um gasto no cartão em 28/08, que entra na fatura de setembro e é pago em
10/10, é gasto de qual mês?

| | Alternativa | Leitura |
|---|---|---|
| a | **Competência** (data da operação): agosto | "Para onde foi o meu dinheiro" no mês em que decidi gastar. YNAB, Beancount, Maybe |
| b | **Fatura**: setembro | "Quanto custou a fatura de setembro". É como o banco mostra |
| c | **Caixa** (pagamento): outubro | "Quanto saiu da conta corrente". É o que o Cofre faz hoje com uma conta só, porque débito e Pix são caixa e competência ao mesmo tempo |

**Inclinação: (a) para o gasto, com a fatura como visão.** Para o saldo e a curva da Conta,
vale a data de lançamento de cada conta.

**Parcelado (3× de R$ 100 numa compra de R$ 300):**

| | Alternativa | Custo |
|---|---|---|
| i | Gasto de R$ 300 no mês da compra; parcelas são a dívida sendo paga | Fiel à competência; o mês da compra pesa, os seguintes não |
| ii | Gasto de R$ 100 em cada mês de fatura | Como o banco e o Open Finance entregam (cada parcela é uma transação com `chargeIdentificator`); suaviza |

Essa escolha é do usuário. O modelo comporta as duas se a **compra** for uma operação e as
**parcelas** forem lançamentos (ou compromissos, D10) ligados a ela.

---

## D9. Status e ciclo de vida

| Estado | Significado | Fonte |
|---|---|---|
| **pendente** | autorizado, ainda não efetivado (compra no cartão em aberto, Pix agendado, lançamento futuro) | Pluggy `PENDING`, Open Finance `LANCAMENTO_FUTURO` |
| **efetivado** | lançado na conta | todas |
| **cancelado / removido pela fonte** | sumiu da fonte ou foi anulado | Pluggy (remoção), Modern Treasury `archived` |

**Perguntas de domínio que o status levanta:**
- Pendente entra no Mês? (Inclinação: sim, marcado; o mês corrente passa a existir.)
- Pendente entra na revisão? (Inclinação: sim; a decisão sobrevive à efetivação.)
- Quando o pendente vira efetivado com **outro id** e outro valor: a conciliação (D6) casa
  os registros, o lançamento é o mesmo, os fatos mudam, as decisões ficam. Se não casar
  sozinho, o usuário confirma (como a transferência do Maybe).

---

## D10. Compromissos: o futuro

O REA estendido chama de *commitment* o evento prometido: parcelas futuras, fatura a vencer,
assinatura mensal, recorrentes. O Cofre hoje detecta recorrentes olhando para trás
(ADR-0007). Com compromissos, daria para responder "quanto do mês que vem já está
comprometido".

**Inclinação:** **não construir agora**, mas não fechar a porta: lançamento pendente e
compromisso são parentes, e o recorrente detectado pode, um dia, virar compromisso
confirmado.

---

## D11. A que a categoria se prende

| | Alternativa | Custo |
|---|---|---|
| a | Ao **lançamento** (hoje) | Numa operação de duas pernas, qual das duas tem a categoria? |
| b | À **operação**, uma categoria só | Simples; resolve a maioria dos casos |
| c | À operação, com **alocações** (categoria + valor), somando o total | "Dividir transação" (mercado: comida + limpeza). É a partida múltipla do Fowler aplicada à classificação |

**Inclinação: (b) no comportamento, (c) no modelo.** A operação tem uma lista de alocações
que hoje tem sempre um item. Regras, resolução e histórico continuam iguais; dividir vira
uma feature possível sem mudar o modelo.

---

## D12. O mês

Hoje o mês é o documento (A4). Depois:

- **O mês é uma visão de calendário** sobre as operações (pela data de D8).
- **Cobertura** por conta: de quando a quando a conta tem lançamentos conhecidos e
  conferidos. Mês "completo" = todas as contas acompanhadas cobrem o mês inteiro.
- O "A fazer" troca "importar agosto" por "conta X sem dados desde tal dia" (PDF atrasado ou
  conexão com erro) e mantém "revisar".
- Tendências e Recorrentes usam a cobertura no lugar dos meses importados; mês sem cobertura
  continua nulo, fora das médias (ADR-0013).

---

## Questões que são do usuário

Decisões que mudam o modelo e que não têm resposta técnica certa:

1. **Partida dobrada completa (B) ou híbrido (C)?** Muda o que é categoria.
2. **Cartão: competência, fatura ou caixa?** E o **parcelado**: tudo na compra ou por parcela?
3. **A aplicação automática vira conta?** E investimentos em geral entram agora ou depois?
4. **Receita ganha categoria?** (Salário, Rendimentos, Reembolsos.) E "Não é gasto" deixa de
   existir ou fica como natureza?
5. **Pendentes aparecem no Mês e na revisão?**
6. **Os PDFs continuam como fonte** depois do Pluggy (para meses antigos, ou como
   conferência), ou viram só arquivo histórico?
7. **Conta não acompanhada:** Pix para uma conta sua em outro banco que não está no Cofre é
   transferência (sai do patrimônio acompanhado) ou "Não é gasto"?
