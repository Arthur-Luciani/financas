---
status: substituido-em-parte
substituido-por: [33]
---

# ADR-0017: A classificação no Livro

## Status
Aceito (2026-10-09). Implementado na R3. Detalha o ADR-0014 (itens 4 a 7 e 12) e o ADR-0012
(motor de regras) para o Livro em partida dobrada, e usa o histórico do ADR-0016.

**O já classificado não muda sozinho (2026-10-24):** Substituído em parte pelo
[ADR-0033](0033-classificacao-previsivel.md), item 3, só no item 1: a mudança no cadastro reaplica só nas
pendentes (as `RULE` e `AUTO` ficam, salvo o "aplicar também" da correção); o favorecido que muda de
identidade ("sou eu", nome separado ou juntado) leva o cadastro às transações dos nomes dele; e o desfazer
não reaplica nada, só restaura as fotografias (a regra que ele apaga deixa onde está o que ela classificou
depois). A demonstração e a migração do app antigo, cujo cadastro nasce inteiro depois das transações,
reaplicam em tudo (#259).

## Contexto
Na R3 o motor do v0 (favorecidos, regras, `Classifier`, reaplicação, revisão, prévia, sugestões)
passou a escolher a **conta de contrapartida** de transações do Livro. Algumas questões não estavam
decididas nos ADRs anteriores: quem dispara a classificação quando uma transação nova chega (o
lançar à mão agora, a sincronização da R4 depois) sem que o Livro e as fontes dependam da
Classificação; onde fica a resolução gravada; como o automático acha Receitas e Rendimentos; como
reconhecer uma devolução sem o `TransactionKind` do v0; e como juntar o que o app já classificou.

## Decisões

### 1. A classificação roda ao fim de cada lote
- O histórico define o port `BatchClosing`; o `ChangeRecorder` o chama antes de gravar o lote de
  fora, e o que ele gravar entra no mesmo lote (desfazer o lote desfaz também o derivado).
- A Classificação implementa (`ClassifyOnBatchClose`):
  1. se o lote mexeu no cadastro (favorecido, regra; de uma conta, só arquivar, restaurar e
     encerrar), reaplica tudo, inclusive no desfazer: a regra que o desfazer apaga leva junto o que
     ela classificou em lotes posteriores (o conflito pelo estado só olha a regra);
  2. fora do desfazer, classifica as pendentes com **lançamento de fato novo** (um id de fato que
     não estava em nenhum "antes" do lote). Lançar à mão e sincronizar criam fatos; separar e
     desfazer não, então o que o usuário separou não é reclassificado sozinho;
  3. sempre, refaz a resolução gravada das transações tocadas (todas, se o cadastro mudou).
- Fora a reaplicação do cadastro, o desfazer só restaura fotografias: o que a classificação derivou
  no lote original está nelas, e as transações que chegaram não são reclassificadas.
- Consequência: a R4 só cria transações pendentes; a classificação vem sem a R4 depender dela.

### 2. A resolução gravada fica na Classificação
- O ADR-0014 punha a `Resolution` na `Transaction`. Ela fica numa tabela da Classificação
  (`transaction_resolution`, FK com `ON DELETE CASCADE` para `ledger_transaction`): o Livro não
  conhece favorecido nem regra (ADR-0015, item 4).
- É derivada (ADR-0012, item 9): fora do histórico, refeita ao fim de cada lote e preenchida na
  subida para quem não tem. Quem lê e não acha calcula na hora.

### 3. Receitas e Rendimentos são contas de sistema
- `SystemAccount.INCOME` ("Receitas") e `YIELD` ("Rendimentos"), categorias de receita criadas pela
  V4. Como as outras de sistema: nome fixo, não arquivam, sem subcategorias. Salário e outras são
  categorias de receita do usuário, ao lado (escolha do usuário).

### 4. A cascata da contrapartida
`MANUAL` fica → estorno pareado (juntar, `AUTO`) → 1ª regra ligada que dá uma conta que serve
(`RULE`) → saída para "sou eu" → a conta dele ou "Contas próprias não acompanhadas" (`AUTO`) →
conta padrão do favorecido (`RULE`) → entrada numa conta de ativo, que não é de "sou eu" nem
devolução → Rendimentos (meio rendimento) ou Receitas (`AUTO`) → pendente.
- Só transações com **um** lançamento de fato seguem o cadastro; as juntadas são decisão de juntar.
- O saldo de abertura (`AUTO`, contrapartida em "Saldo inicial") nunca é tocado.
- Conta que não serve (encerrada antes da data, "A classificar", a do próprio fato) é pulada e a
  próxima vale. A **arquivada** só é pulada para o que ainda não está nela: arquivar tira a categoria
  das opções, mas o que já foi classificado nela continua no histórico.
- **Entrada de "sou eu" sem regra fica pendente** (escolha do usuário): não é entrada externa, e ir
  para Receitas inflaria o Mês com dinheiro que só mudou de conta.
- Reaplicar mexe em pendentes, `RULE` e `AUTO`; a que perde o motivo volta a pendente
  (`Transaction.unclassify`). `MANUAL` nunca.

### 5. Devolução marcada pela fonte
- Novo meio `Channel.REVERSAL` (devolução ou estorno), que a tradução da fonte preenche (R4).
- O estorno pareado é automático só com essa marca (escolha do usuário): a devolução junta com a
  saída de mesma conta, valor e contraparte, a mais recente até a data e ainda sem par, que não seja
  manual. Fica o id da devolução (a que acabou de chegar); a original é absorvida.
- Sem a marca, o par de mesmo valor e contraparte vira **sugestão de junção**. Devolução sem par
  fica pendente (não vai para Receitas).

### 6. Juntar o que o app classificou
- A classificação do app (`RULE`, `AUTO`) **cede à junção**, como "A classificar": a entrada que o
  automático pôs em Receitas junta com a saída que a transferiu. A manual fica.
- Um fato substitui a contrapartida de mesma conta e valor (é o mesmo movimento visto pelo outro
  lado): a saída classificada à mão como transferência para a poupança junta com o lado da poupança
  que chegou depois. Se o resto não fecha (o outro lado foi classificado à mão como outra coisa), a
  junção é recusada, em vez de contar a poupança em dobro.
- "Sou eu" com conta acompanhada: a saída vira transferência para essa conta; quando o lado dela
  chega, o app **sugere** a junção (`ARRIVED`) e o usuário confirma (escolha do usuário).

### 7. O usuário devolve a classificação ao app
- `Transaction.release`: volta a pendente inclusive a manual. É decisão do usuário (passar a seguir
  uma regra, adotar manuais na prévia); `unclassify` é do app e recusa a manual.

### 8. Favorecidos com identificadores
- Documento (só dígitos), conta (banco|agência|número) e nomes normalizados, cada um em no máximo
  um favorecido (o domínio recusa e o banco tem a chave). A resolução procura nessa ordem.
- Desfazer uma junção de favorecidos recria o absorvido antes de devolver os identificadores do que
  ficou: o `TrackedPayees` tira o identificador de quem o tem agora (o conflito pelo estado já
  garantiu que o lote inteiro volta), como os lançamentos de fato mudam de transação.

### 9. Sugestões dispensadas ficam fora do histórico
"Não sugerir de novo" e "não é a mesma coisa" são preferências de tela, guardadas pela assinatura
(a da junção usa os ids dos lançamentos de fato, que não mudam).

## Consequências
- Toda transação nova é classificada no mesmo lote em que nasce; a resposta do lançar à mão já
  vem classificada.
- Reaplicar tudo a cada mudança de cadastro e reler as transações ao fim de cada lote é barato no
  volume de um usuário; a R5 mede quando as leituras crescerem.
- A R4 precisa traduzir devoluções para `REVERSAL` e não precisa chamar a Classificação.
- O favorecido sem apelido aparece pelo nome normalizado (`PRIMOR`); a tela pode mostrar o nome
  informado da transação.

## Referências
- ADR-0002, ADR-0008, ADR-0012 (classificação, favorecidos e regras do v0), ADR-0014, ADR-0015,
  ADR-0016.
- `docs/plan/reescrita/R3-classificacao.md` (handoff, com o contrato da API).
