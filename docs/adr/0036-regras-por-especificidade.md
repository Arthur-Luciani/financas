---
status: aceito
---

# ADR-0036: Regras por especificidade: a categoria padrão do favorecido e o "sou eu" viram regras

## Status
Aceito (2026-10-25). Origem: a ideia #292 e a issue #293, que aplica este ADR em etapas (a 1ª é este
texto). Substitui em parte o [ADR-0012](0012-motor-de-regras.md) (item 2, a cascata de categoria, e a
ordem só por prioridade), o [ADR-0014](0014-livro-em-partida-dobrada.md) (item 7, a conta padrão e o "sou
eu" no favorecido) e o [ADR-0033](0033-classificacao-previsivel.md) (a exceção da identidade no item 3 e o
"Só esta" no item 5). O ADR-0033 já citava esta unificação em "Alternativas consideradas".

**Complemento (2026-10-27, preparação da etapa 4 da #293):** o "sou eu" deixa de ser um conceito. Nada no código
o reconhece: uma regra do favorecido para uma conta sua já é uma transferência, pela classe da conta (ADR-0014).
O "Sempre para" aceita categoria ou conta sua e edita a regra do favorecido que decide a transação (ou cria uma
sem direção). A caixinha "Sou eu" e o campo `self` da API saem. Os filtros do item 3 passam a olhar a classe da
conta da regra. As duas regras de direção que a migração criou ficam como estão. O contrato está em
[`regras-por-especificidade.md`](../plan/regras-por-especificidade.md), etapa 4.

## Contexto
O Cofre decide a conta de contrapartida de uma transação por três mecanismos que fazem o mesmo trabalho
(QUANDO … ENTÃO conta), cada um com modelo, tela, alcance e exceções próprios:

- as **regras**: uma lista global ordenada, a primeira que casa vence;
- o **"sou eu"**: uma marca no favorecido que vira transferência, com um degrau próprio no
  `Classifier.decide`, filtros à mão em `CategoryGuesses`, `RuleSuggestions` e `JoinSuggestions` e a única
  mudança de cadastro que reescreve o passado sem pedir (`Payee.identityChange`, exceção ao item 3 do
  ADR-0033);
- a **categoria padrão do favorecido**: sempre abaixo de todas as regras, com tela e prévia próprias
  (`reachedByDefault`) e um ramo só para ela na sidebar e na revisão.

Além disso, `payee.default_account_id` tem dois sentidos: a categoria padrão e, com `self = 1`, a conta
sua de destino do "sou eu". O resultado é que o card de regra não pode ser um só (#292) e cada caso novo
(#291) vira mais um caminho.

## Decisão
O modelo caminha em dois pilares: **um motor de classificação com regras sólidas**, e **contas em partida
dobrada sem casos especiais**. Este ADR trata do primeiro.

1. **Ordem por especificidade, com desempate manual.** Vence a regra com mais condições. A especificidade é
   a **contagem simples** das condições da regra, sem pesos por tipo: quem usa prevê a ordem sozinho. Entre
   regras de mesma especificidade, vale a `priority` (a ordem manual de hoje, `RuleOrder`). "Regra nova
   entra no topo" passa a valer só dentro da mesma especificidade. Continua a resolução por campo do
   ADR-0012 (nome, categoria e extraordinário, cada um pela primeira regra que o define). A troca da ordem
   manual pela especificidade é uma **mudança deliberada** do comportamento: uma regra solta com mais
   condições passa a vencer uma com menos, mesmo que estivesse abaixo dela. A migração não renumera as
   regras do usuário.
2. **A categoria padrão do favorecido vira regra** "favorecido é X → categoria Y": uma condição, portanto a
   mais baixa por especificidade. O código para de ler `payee.default_account_id` para classificar.
3. **O "sou eu" vira regra**: "favorecido é X, saída → conta Y", com "Contas próprias não acompanhadas"
   como contrapartida quando ele não tem conta. A **entrada** vinda dele é uma **segunda regra**
   "favorecido é X, entrada → conta Y" (transferência dos dois lados), visível na lista de regras, em vez de
   o passo automático pular o favorecido. Saem o degrau do `Classifier.decide`, `Payee.identityChange` e
   `sameIdentity` e os filtros de `self` (a contrapartida de ativo já não é categoria). A exceção ao item 3
   do ADR-0033 acaba: criar a regra do "sou eu" passa pela prévia e pelo "aplicar também" como qualquer
   outra.
4. **"Sempre para" cria ou edita essa regra**, na revisão e na sidebar. A prévia e o alcance
   (`reachedByDefault`) viram o caso geral da prévia de regra. A API da correção (`Correction`) não muda de
   forma: o back traduz "Sempre para" em regra. A mudança de tela é da #295.
5. **"Só esta" na revisão não mexe na regra.** A transação vira manual e a regra do favorecido fica como
   está: nada é desligado nem apagado sem a pessoa pedir, e a próxima pendente do favorecido ainda segue a
   regra (para parar, a pessoa edita ou desliga a regra). Substitui a parte do item 5 do ADR-0033 em que o
   favorecido perdia a conta padrão. Vale também para o "sou eu".
6. **Fica no favorecido**: identificadores e apelido. Apelido como ação de regra é outro assunto.
7. **Esta mudança não apaga colunas.** Uma migração de dados cria as regras (com as datas do favorecido),
   todas com prioridade **abaixo** das que já existem, para o desempate repetir o "sempre abaixo das regras"
   de hoje; ela não reclassifica nada (o que o "sou eu" antigo já levou ao passado fica onde está). O código
   para de ler `payee.default_account_id` e `payee.self`; recriar a tabela `payee` é a #294.
8. **Cascata:** manual → regras (por especificidade) → entrada automática (Receitas/Rendimentos) →
   pendente. O estorno pareado (`RefundPairs`) continua à parte.
9. **Racha.** A ação da regra (`Actions`) é desenhada sem fechar a porta para "contrapartidas = lista de
   contas" (`Allocation` já existe no Livro).
10. **Mesmo resultado antes e depois da migração.** A classificação de todas as transações do banco-modelo
    é idêntica antes e depois de criar as regras, com a ordem antiga das regras (teste jqwik); a diferença
    que só vem da especificidade (item 1) é medida à parte no banco-modelo e listada na etapa. Os invariantes de desfazer e idempotência mudam de
    enunciado: o desfazer só restaura fotografias (ADR-0033, item 3).

Heurística nova: nenhuma. A especificidade é uma contagem de condições, regra explícita e previsível, e não
um palpite; "Contas próprias não acompanhadas" já é a contrapartida do "sou eu" sem conta. Vai para
`docs/dominio.md`.

## Alternativas consideradas
- **Camadas fixas** (manual, regras, "sou eu", categoria padrão): é o que existe e é o que vaza de um
  mecanismo para o outro; cada exceção pede código e tela próprios.
- **Especificidade com pesos por tipo de condição** (favorecido vale mais que valor, por exemplo): ordena
  melhor em teoria, mas a pessoa não prevê o resultado; a contagem simples e o desempate manual bastam.
- **Pular o "sou eu" na entrada automática** em vez de uma segunda regra: esconde a transferência de
  entrada fora da lista de regras, onde a pessoa não vê nem desliga.
- **"Só esta" desligando a regra que só aquela transação sustentava:** apaga sem pedir e depende de
  contar quem sustenta a regra; ficou o previsível.

## Consequências
- Um mecanismo só para decidir a conta; a sidebar, a revisão e a prévia perdem o ramo da categoria padrão.
- O card único de regra (#295) e a limpeza das colunas (#294) ficam possíveis; a #291 ganha um modelo só.
- Quem tinha categoria padrão ou "sou eu" passa a ver essas regras na lista de regras.
- Etapas: este ADR; a ordem por especificidade no domínio (TDD); a migração de dados e o `Classifier` sem
  os dois degraus; "Sempre para" criando a regra, com a prévia unificada; a atualização de
  `docs/dominio.md` e `docs/heuristicas.md`.
