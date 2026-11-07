---
status: proposto
---

# ADR-0046: Um nome mostrado por dado: o favorecido e a transação, cada um uma vez

## Status
Proposto (2026-11-07). Decidido com o usuário no preparar da [#408](https://github.com/Arthur-Luciani/financas/issues/408).
Plano: [`nomes.md`](../plan/nomes.md). Vira aceito na etapa 1, que também marca como substituídos em parte o
[ADR-0030](0030-nomes-do-banco-em-caixa-normal.md) (item 2: o "Padronizar nomes" deixa de propor o nome do CNPJ) e o
[ADR-0041](0041-consulta-de-cnpj.md) (item 3: o nome do CNPJ entra no nome do favorecido). A etapa 3 marca o
[ADR-0038](0038-card-de-regra.md) (item 2: a tabela de contêineres) como substituído em parte. Desenho: o artifact
[Cofre — App](https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz), seção "Painel do favorecido (#408)", alternativa
**B · Ficha da empresa**, escolhida pelo usuário entre três.

## Contexto
O Cofre guarda vários nomes para a mesma coisa, e isso é bom: o texto do banco, o nome que a fonte informa, o apelido
dado pela pessoa, o nome do CNPJ (ADR-0041), o nome da regra e o que foi comprado, vindo do email (ADR-0042). O problema
é mostrar. Na Revisão, uma transação de cafeteria mostrava o nome em cinco lugares: o texto do banco na linha de cima,
o nome da transação, "No CNPJ: …", "Favorecido …" e os textos do palpite e do aviso de regra. E o painel do favorecido
(O que o Cofre aprendeu) juntava numa seção só ("Como aparece no banco") o nome do CNPJ, o documento sem máscara, os
nomes do banco, as sugestões de juntar e os avisos de regra, com "Juntar" e "Separar" sem dizer o quê.

Os apps de finanças resolvem do mesmo jeito: guardam o texto original num campo próprio (o "imported payee" do Actual,
o "As YNAB imported it" do YNAB, o "Original statement" do Monarch), fazem as regras casarem por ele e mostram **um**
nome, o do favorecido, com o original num detalhe. A queixa mais comum (Monarch) é a regra casar pelo nome bonito em
vez do original; o Cofre já casa pela chave do banco. A Plaid separa ainda o comerciante do intermediário de pagamento
(`counterparties`); no Cofre, o favorecido de um gateway é o intermediário (ADR-0041, item 6), e o email dá o nome do que
foi comprado. Separar os dois papéis mexeria em regras, palpites e recorrentes para um ganho só nos intermediários.

## Decisão

### 1. Dois dados, dois nomes
- **O favorecido** tem um nome mostrado só. O texto do banco, o nome que a fonte informa, o nome do CNPJ e o apelido são
  o mesmo dado: nas telas aparece um deles, pela ordem do item 2.
- **A transação** tem nome próprio quando a pessoa deu um (o título), quando o email deu um (o título gravado pela
  #404) ou quando uma regra dá um. Esse nome é outro dado, mesmo quando o texto coincide com o do favorecido.
- Sem nome próprio, a transação é chamada pelo nome do favorecido (como hoje), mas isso **não** é um segundo nome: as
  telas não o mostram duas vezes. Quem decide se a transação tem nome próprio é a origem do nome (`NameSource`
  `MANUAL` ou `RULE`), nunca a comparação do texto.

### 2. A precedência, calculada num lugar só
- **Nome do favorecido:** o apelido > o nome do CNPJ (o fantasia, senão a razão social, escrito pelo `DisplayNames`) >
  o nome que a fonte informa (formatado pelo `DisplayNames`) > a descrição do lançamento. O CNPJ vale pelo identificador
  `DOCUMENT` do favorecido cadastrado ou, sem cadastro, pelo documento da contraparte informada.
- **Nome da transação:** o título (seu ou do email) > o nome da regra > o nome do favorecido. O email fica acima da
  regra, como hoje: ele diz o que foi comprado nesta compra, e a regra é geral.
- As duas ordens moram no domínio de `classification`, numa classe só (`PayeeNames`, ao lado do `DisplayNames`), que o
  `Classifier.resolve` e toda tela que mostra o nome de um favorecido usam; a origem de cada nome vai junto
  (`PayeeNameSource`: apelido, CNPJ, banco). O `Payee.label()` deixa de ser nome de tela.

### 3. O nome do CNPJ é calculado, não gravado
O apelido continua sendo só o que a pessoa escreveu. O nome do CNPJ entra na hora de resolver, sem lote: a resposta
da consulta é fato externo (ADR-0041, item 1) e a resolução gravada não é decisão (ADR-0030, item 3). Quando chega uma
resposta, as resoluções das transações com aquele CNPJ são refeitas. O "Padronizar nomes" deixa de propor o nome do CNPJ
como apelido: ele já vale sem gravar. Alternativa descartada: copiar o nome para o apelido, o que apagaria a diferença
entre o nome dado pela pessoa e o do cadastro de empresas.

### 4. Telas de processo: cada dado uma vez
Revisão, Transações, Mês e A fazer:
- **A descrição do banco nunca aparece.** Ela fica no detalhe da transação (o registro da fonte, na sidebar e no diálogo
  de regra, onde a condição de descrição depende dela) e no cadastro.
- **O favorecido aparece uma vez** onde a tela o mostra; sem a linha "No CNPJ".
- **O nome próprio da transação aparece quando existe** (item 1), ao lado do favorecido.
- Os textos que falam do favorecido na tela dele (o motivo do palpite, o aviso e a sugestão de regra) dizem "deste
  favorecido" em vez de repetir o nome.

### 5. Telas de cadastro: as origens, organizadas
O painel do favorecido (desenho B) mostra:
- no cabeçalho, o nome mostrado e uma ficha da **empresa** (razão social, ramo e CNPJ com máscara), quando há resposta;
- o campo **Nome no Cofre**, com o nome mostrado como placeholder e a origem dele ("Hoje: o nome fantasia do CNPJ");
- **Como chega do banco**: cada nome e documento com quantas transações chegaram por ele, e um menu ⋯ com "Não é este
  favorecido…", que confirma dizendo o efeito: as próximas com aquele identificador deixam de seguir as regras daqui, e
  as de hoje ficam como estão;
- **Regras** como frases; clicar abre o diálogo de regra;
- **Pode ser o mesmo**: a sugestão de juntar compara este e o outro (nome, CNPJ, transações, período) e oferece
  "Juntar os dois" e "São diferentes", que não sugere de novo.

O ramo é a descrição do CNAE principal, guardada com a resposta da consulta (`cnae_fiscal_descricao` da BrasilAPI); as
respostas já guardadas sem ela são consultadas de novo uma vez.

### 6. A regra se edita no diálogo, em todo lugar
Criar e editar regra abre o diálogo de regra também na página Regras e em O que o Cofre aprendeu (as regras gerais e as
do favorecido), no modo autônomo do componente (ADR-0038, item 2). As listas mostram a regra como frase, com
contagem, ligar/desligar e a ordem; nada expande dentro da lista ou do painel. Substitui a primeira linha da tabela de
contêineres do ADR-0038.

## Alternativas consideradas
- **O CNPJ só como sugestão** (como hoje): o nome cru do banco continuaria valendo para quem não roda o Padronizar.
- **O CNPJ copiado para o apelido**: item 3.
- **A regra acima do email**: pediria guardar o nome do email à parte do título e mudar a #404; o nome do que foi
  comprado é mais específico que o da regra.
- **A descrição do banco quando diz algo novo** (pela chave) ou **sempre**: o usuário preferiu nunca nas telas de
  processo; ela raramente é importante e já está no detalhe.
- **Esconder o favorecido quando a transação tem nome próprio**: são dados diferentes e ambos importam.
- **Separar comerciante de favorecido** (os `counterparties` da Plaid): fora; se os intermediários incomodarem, vira
  outra ideia.
- **Painel em seções (A) ou em abas (C)**: o usuário escolheu a ficha da empresa (B).
- **Diálogo só no painel do favorecido**: o usuário quis o diálogo em todo lugar, para haver um contêiner só de regra.

## Consequências
- Uma classe só decide o nome do favorecido; a resolução gravada ganha a origem dele (migração), e a chegada de uma
  resposta do CNPJ refaz resoluções.
- O nome mostrado de muitos favorecidos muda de uma vez: os que têm CNPJ consultado e não têm apelido.
- A tabela `company` ganha a descrição do CNAE, e as sugestões de juntar ganham "não sugerir de novo" (migração).
- O contrato da API muda (a origem do nome, a ficha da empresa, as contagens por identificador, a sugestão de juntar
  detalhada; sai o `registryName`): `contrato/openapi.json` e `schema.d.ts` acompanham.
- O `app-rule-list` deixa de abrir o editor dentro da linha; o `RuleDialogStore` passa a abrir regra sem transação.
