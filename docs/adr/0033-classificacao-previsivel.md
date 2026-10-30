---
status: substituido-em-parte
substituido-por: [36]
---

# ADR-0033: Classificação previsível: o Lembrar só lembra a categoria, e o já classificado não muda sozinho

## Status
Aceito (2026-10-24; substituído em parte pelo [ADR-0036](0036-regras-por-especificidade.md), ver o fim desta seção), com todos os itens aplicados; proposto em 2026-10-23. Decidido na conversa que levou às issues #257, #259 e #262; aplica-se pelas
etapas do plano [Revisão e classificação previsível](../plan/revisao.md). Cada etapa que aplicar um item
atualiza o status dos ADRs que ele muda: o [ADR-0002](0002-categorizacao-e-regras.md) e o
[ADR-0008](0008-favorecidos-e-nomes.md) (favorecido genérico e o nome digitado que vira apelido, itens 1
e 2), o [ADR-0012](0012-motor-de-regras.md) e o [ADR-0017](0017-classificacao-no-livro.md) (a
reaplicação, item 3). Quando todos estiverem aplicados, este passa a aceito.

Item 1 aplicado em 2026-10-23 (#257): o ADR-0002, o ADR-0008 e o ADR-0012 (a regra só pelo favorecido
genérico) passaram a substituídos em parte.

Item 2 aplicado em 2026-10-23 (#262, etapa 4): na revisão, o nome digitado é desta transação e "Sempre para"
grava só a categoria padrão; o escopo pelo valor saiu da API. O ADR-0008 (item 5) cita este.

Item 3 aplicado no modelo em 2026-10-24 (#259, etapa 5; a tela é a etapa 6): o fechamento do lote reaplica
só nas pendentes, o "aplicar também" é o `adopt` da correção, a prévia lista à parte as já classificadas, e
regra e favorecido guardam as datas. Decidido na etapa: o favorecido que muda de identidade ("sou eu", nome
separado ou juntado) leva o cadastro às transações que passaram a ser de outro favorecido, inclusive as já classificadas; o nome
dado por regra continua derivado (só a conta e o fora da rotina, gravados na transação, ficam); o desfazer
só restaura as fotografias. O ADR-0012 e o ADR-0017 passaram a substituídos em parte.

Item 4 aplicado em 2026-10-24 (#262, etapa 8): a marca mora numa tabela da Classificação (`review_mark`), um
agregado rastreado próprio, e não na transação do Livro. Ela guarda a transação **escolhida** na decisão, e não o
id do lote: o lote só ganha id depois de gravado, e a marca entra nele para o desfazer levá-la. A escolhida
aponta para si mesma e as que saíram junto, para ela; é o que as agrupa. Ela guarda também se a decisão foi
"Sempre para" (o fora da rotina deixa a escolhida manual mesmo assim, então a origem não basta para dizer o
como). A transação que volta para a fila perde a marca. A marca não tem chave estrangeira: juntar apaga uma
transação por fora da Classificação, e o desfazer da junção a recria com o mesmo id.

Item 5 aplicado em 2026-10-24 (#262, etapa 9): "o mesmo lote de revisão" é o grupo da marca (a mesma
escolhida). Com "Sempre para", vão junto as do grupo que seguem o cadastro e que a conta padrão decide (a que
uma regra pega fica), e as pendentes que a conta padrão nova alcança; a revisada mudada passa a ser a escolhida,
e o grupo inteiro aponta para ela (a decisão continua uma só). A revisada que uma regra pega só muda com "Só
esta". Com "Só esta", o favorecido perde a conta padrão se ela ainda é a desta transação (a dada depois por
outra decisão fica; o "sou eu" também, porque a conta dele não é uma categoria padrão), e as do grupo ficam
onde estão, com a marca que tinham. O fora da rotina da revisada fica (o cartão não o mostra); o nome e o resto
se corrigem na sidebar.

A última etapa do plano (#262, etapa 10) pôs o palpite na revisão: até 3 categorias com o motivo, só com o
que o Cofre já tem (para onde foram as do favorecido; favorecidos de nome parecido), calculadas na leitura da
fila. Com ela, este ADR passou a aceito.

**A regra nasce no diálogo (2026-10-30, #376):** decidido com o usuário na ideia #373 (modelo D) e no preparar da
#376; aplica-se pelas etapas 3 a 5 do plano [A regra nasce no diálogo](../plan/regra-no-dialogo.md). Na revisão,
escolher grava só esta, e a regra se cria no diálogo de regra ([ADR-0038](0038-card-de-regra.md)): o Lembrar sai da
pendente e da revisada (itens 2 e 5), e o efeito de uma regra aparece só na prévia do diálogo (item 6). Os itens
foram reescritos abaixo; o texto anterior está no histórico do Git.

**Regras por especificidade (2026-10-25):** Substituído em parte pelo [ADR-0036](0036-regras-por-especificidade.md): a exceção da identidade no item 3 (o "sou eu" reescrever o passado sem pedir) acaba, porque ele vira uma regra como as outras, e no item 5 o "Só esta" deixa de tirar a conta padrão do favorecido (a regra fica como está). O resto vale.

## Contexto
A revisão e a sidebar decidem a categoria de uma transação e, com "Lembrar" ou "Sempre para", ensinam o
Cofre. Hoje uma palavra só aciona mecanismos de alcance muito diferente, e a tela não diz quanto cada um
muda:

- "Lembrar para o favorecido" grava a categoria padrão **e** transforma o nome digitado no apelido do
  favorecido, apagando o nome da transação. Duas compras diferentes na mesma farmácia passam a ter o mesmo
  nome, o último que se digitou.
- "Lembrar quando for R$ X" cria uma regra no topo da lista global, onde pode esconder outra.
- Toda mudança no cadastro reaplica tudo, no histórico inteiro: o que veio de regra ou de categoria padrão
  muda junto, em qualquer mês. Um mês já revisado muda por uma decisão tomada depois.
- O "favorecido genérico" (uma lista fixa de intermediários de pagamento) recusa a categoria padrão, e é
  justamente por esses intermediários que passam compras online e ingressos.
- A transação não guarda que passou pela revisão: "entrou sozinha por regra" e "saiu da revisão junto com
  outra" ficam iguais, e não dá para mostrar o que já foi revisado nem mudar uma decisão da revisão.

## Decisão
1. **Sem favorecido genérico.** O conceito sai do domínio, da aplicação, do front e do vocabulário:
   qualquer favorecido pode ter categoria padrão, e uma regra pode usar só o nome dele. Quem quiser separar
   as compras de um intermediário usa uma regra com condição (descrição, valor). As outras heurísticas do
   código são mapeadas e revistas à parte (#258).
2. **Na revisão, escolher grava só esta; a regra nasce no diálogo** (era "o Lembrar só lembra a categoria"; mudado
   na #376). Escolher a categoria (o palpite, as alternativas, a busca) grava só esta transação; o aviso diz "Só
   esta" e o Z desfaz. Sem "Lembrar a categoria" e sem "Sempre para". A regra se cria no diálogo de regra: pela
   sugestão do Cofre ("Criar regra", R, uma por vez, com "Não sugerir"), que abre o diálogo já preenchido, ou, sem
   sugestão, pelo link "Criar regra…" (R), que abre o diálogo a partir da transação com o favorecido e o sentido
   dela (sem valor e sem meio). O diálogo se chama "Criar regra" (editar continua "Regra de …"). O nome digitado
   é sempre o **nome desta transação** (o título); o apelido do favorecido muda em O que o Cofre aprendeu. Fora da
   rotina também vale só para esta transação.
3. **Mudar o cadastro não reclassifica o que já está classificado.** Criar, editar, desligar ou apagar uma
   regra ou uma categoria padrão alcança:
   - as **pendentes**, de qualquer data (inclusive as que chegam atrasadas da fonte), que vão direto;
   - as **já classificadas só a pedido**: a prévia lista as que mudariam, com "Aplicar também a estas N" e
     a opção de desmarcar uma a uma (o "adotar" que hoje vale para as manuais passa a valer para elas).

   A transação continua dizendo qual regra a classificou, mas a mudança da regra não a puxa junto. Apagar
   ou desligar uma regra deixa as transações onde estão (hoje voltam para a fila). Quem decide o alcance é o
   estado da transação (pendente ou não), não uma data; a regra e o favorecido passam a guardar quando foram
   criados e mudados, só para mostrar e conferir.
4. **Marca de revisão.** Cada transação que sai da fila guarda a decisão da revisão que a tirou (a
   transação escolhida nela), a mesma em todas as que saíram juntas. A marca é rastreada pelo histórico e
   mora numa tabela da Classificação (decidido na etapa 8, ver o Status). Com ela, a revisão mostra o mês inteiro ("A revisar" e "Revisadas") e diz
   como cada revisada ficou: manual é "só esta", categoria padrão é "sempre para …", mesmo lote de outra é
   "saiu junto com a de …". O desfazer apaga a marca junto com a fotografia da transação (ADR-0016).
   A regra criada pelo diálogo de regra da revisão (#374) decide pela revisão como o "Sempre para": marca a
   escolhida e as que saem junto, e a escolhida é "por uma regra".
5. **Mudar uma decisão da revisão na própria revisão.** Um pedido próprio recebe a revisada e a categoria nova,
   e aplica num lote novo só nesta transação, que passa a manual; as do mesmo lote de revisão ficam onde estão, e a
   regra do favorecido fica como está (mudado na #376: sem o Lembrar, não há mais "Sempre para" na mudança). As
   outras já classificadas não mudam (item 3). A tela mostra o efeito antes de salvar a partir de uma prévia do
   back.
6. **O efeito de uma regra aparece antes de criá-la, na prévia do diálogo** (era a caixa "Ao escolher" da
   revisão; mudado na #376). A prévia do diálogo de regra diz as pendentes que saem da fila, de qualquer mês, e as
   escolhidas à mão que a regra casa, com os números do back. Escolher a categoria na revisão só muda esta, e o
   aviso diz isso.

## Alternativas consideradas
- **Manter o nome digitado como apelido, com uma caixa "usar este nome em todas":** mais um controle na
  tela, para um caso raro (dar o mesmo nome a todas de um favorecido), que a regra com nome já cobre.
- **Uma data "vale a partir de" na regra:** deixaria de fora a pendente antiga que chega atrasada da fonte,
  justamente o caso que a regra deveria pegar. O estado da transação separa melhor o que pode mudar.
- **Deduzir quem passou pela revisão pelo histórico de lotes:** sem migração, mas caro e frágil com o
  desfazer; a marca é uma linha e se desfaz com o lote.
- **Unificar categoria padrão e regra num motor só, por especificidade:** resolve os vazamentos entre os
  dois mecanismos, mas é uma migração grande. Com o Lembrar gravando só a categoria padrão e as regras só
  na sidebar, os dois ficam separados na tela, e a unificação pode esperar.

## Consequências
- A revisão vira um mecanismo simples de classificação; regra com condição fica num lugar só, a sidebar.
- O passado só muda por pedido explícito, com a lista na frente. Em troca, uma regra corrigida não conserta
  sozinha o que ela classificou errado: é preciso marcar "aplicar também".
- Os invariantes de desfazer e idempotência (jqwik) mudam de enunciado com o item 3.
- Migrações novas: a marca de revisão na transação e as datas da regra e do favorecido.
- O vocabulário do Cofre — Fundamentos perde "Nome genérico" e ganha "Lembrar a categoria"; na #376, perde
  "Lembrar a categoria" e "Definir uma regra" e fica com "Criar regra".
