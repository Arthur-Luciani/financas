# Heurísticas do Cofre

Onde o código decide por adivinhação em vez de por um dado explícito (da fonte ou escolhido pela
pessoa). O mapa nasceu na [#258](https://github.com/Arthur-Luciani/financas/issues/258). Cada
heurística tem a decisão tomada: **manter** (documentada aqui), **trocar** por dado explícito ou
**tirar**. O que a pessoa vê vem sempre junto, porque uma regra escondida muda o comportamento sem
ela saber.

Este arquivo descreve o código de hoje: muda junto com ele. Heurística nova entra aqui, na mesma PR
que a cria.

## Mapa

| Heurística | Onde | O que decide | O que a pessoa vê | Dado explícito que a substitui | Decisão |
|---|---|---|---|---|---|
| "Parece pessoa" (2 a 6 palavras só de letras, sem `COMPANY_MARKERS` nem "S A") | `CounterpartyNames.looksLikePerson` e `isPerson` | Só quando a fonte não diz o tipo (CPF ou CNPJ). Pessoa: a sugestão de correção repetida exige o mesmo valor e vira regra de valor; o "nome parecido" ignora nomes de pessoa. | Quais sugestões de regra aparecem na revisão. | `PersonType` da fonte (já tem prioridade); para o resto, nada. | **Tirar** a lista. Sem tipo, tratar como desconhecido e ficar no comportamento conservador (pessoa: só sugere com o mesmo valor). Fica numa issue própria. |
| Sugestão por correção repetida | `RuleSuggestions.repeated`, `MIN_REPEATED = 2` | 2 ou mais classificações à mão iguais, da mesma contraparte na mesma conta, sugerem a conta padrão do favorecido. | Um cartão de sugestão que a pessoa aceita ou dispensa. | — | **Manter.** É sugestão: nada muda sem a pessoa, e dispensar fica lembrado. |
| Sugestão por nome parecido | `RuleSuggestions.similar`, `MIN_SIMILAR = 5` | O nome começa igual ao de um favorecido com conta padrão (5 letras em comum ou mais) e vira "nome começa com". | Idem. | — | **Manter**, pelo mesmo motivo. |
| Sugestão de junção | `JoinSuggestions`, `TRANSFER_DAYS = 5`, `REVERSAL_DAYS = 30` | Saída e entrada de mesmo valor: transferência entre contas suas (até 5 dias) ou estorno na mesma conta e com a mesma identidade (até 30 dias). | Sugestão de juntar; cada transação entra em uma só. | — | **Manter.** A pessoa confirma e "não é a mesma coisa" fica lembrado. |
| Estorno pareado | `RefundPairs` | Junta sozinho a devolução marcada pela fonte (`Channel.REVERSAL`) com a saída de mesmo valor, conta e identidade, a mais recente até a data da devolução. | A transação já aparece juntada. | A marca de devolução da fonte (já é usada). | **Manter.** É o único que age sem confirmação, mas só com a marca explícita da fonte. |
| Entrada automática | `Classifier.decide` (entrada numa conta ativo que não é devolução) | Vira Rendimentos se o meio é `YIELD`, senão Receitas, com origem `AUTO`. | A entrada já chega classificada, marcada como automática. | O meio (`YIELD`) vem da fonte; "toda entrada é receita" é suposição. | **A decidir**: manter ou deixar pendente. Fica numa issue própria. |
| Recorrentes | `RecurringDetector` e `RecurringCandidate` | Um grupo é recorrente se aparece em 2 ou mais meses e em 60% dos meses desde a primeira vez, com até 2 lançamentos por mês, valor dentro de ±20% da mediana e a primeira ocorrência a até 7 dias do dia típico (a cobrança por Pix, TED ou boleto não exige o dia). "Provável" com 2 meses, certo a partir de 3. O grupo é a regra que dá nome, o favorecido ou o nome informado. | A lista de recorrentes, com a marca de provável. | — | **Manter.** É leitura: não altera nada, e os limites estão no código com nome. |
| Nome em maiúsculas vira caixa de título | `DisplayNames` | Só a escrita: primeira letra maiúscula, conectivos minúsculos, siglas sem vogal e sufixos societários preservados. Um nome que já tem minúscula fica como veio. | Como o nome aparece. A chave de comparação não muda. | — | **Manter.** Decidida no [ADR-0030](adr/0030-nomes-do-banco-em-caixa-normal.md). |

## Notas

- A issue cita o "Lembrar" da revisão (`ReviewUseCase.remembersByDefault`) como usuário de
  `looksLikePerson`. Hoje ele não usa mais: só exige um lançamento de fato e um nome utilizável.
- Constantes de limite (`MIN_REPEATED`, `TRANSFER_DAYS`, `TOLERANCE_PERCENT` etc.) são parte da
  heurística: mudar uma é mudar o comportamento, e o mapa acima deve mudar junto.
