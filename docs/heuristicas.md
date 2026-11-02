# Heurísticas do Cofre

Onde o código decide por adivinhação em vez de por um dado explícito (da fonte ou escolhido pela
pessoa). O mapa nasceu na [#258](https://github.com/Arthur-Luciani/financas/issues/258). Cada
heurística tem a decisão tomada: **manter** (documentada aqui), **trocar** por dado explícito ou
**tirar**. O que a pessoa vê vem sempre junto, porque uma regra escondida muda o comportamento sem
ela saber.

Este arquivo descreve o código de hoje: muda junto com ele. Heurística nova só com ADR
([ADR-0035](adr/0035-heuristica-nova-so-com-adr.md)): entra aqui, na mesma PR que a cria, e a classe
que decide avisa no Javadoc (`Heurística: … (docs/heuristicas.md)`). O `tools/verificar.mjs` reprova
a classe que se diz heurística e não está neste mapa.

## Mapa

| Heurística | Onde | O que decide | O que a pessoa vê | Dado explícito que a substitui | Decisão |
|---|---|---|---|---|---|
| ~~"Parece pessoa"~~ (nome de 2 a 6 palavras sem marcador de empresa) | `CounterpartyNames` (`looksLikePerson` e `COMPANY_MARKERS` saíram) | Adivinhava o tipo quando a fonte não dizia. | — | `PersonType` da fonte. | **Tirada** ([#287](https://github.com/Arthur-Luciani/financas/issues/287)). `CounterpartyNames.isPerson` usa só o tipo da fonte; sem tipo, a contraparte conta como pessoa (conservador): a correção repetida só sugere com o mesmo valor, e o nome parecido não vale. O favorecido cadastrado é "pessoa" se alguma transação dele vem de pessoa. |
| Sugestão por correção repetida | `RuleSuggestions`, `repeated`, `MIN_BASE = 3` | 3 ou mais classificações à mão anteriores da mesma contraparte na mesma conta, e nenhuma em outra, sugerem a conta padrão do favorecido (para pessoa, só as do mesmo valor, e vira regra de valor; não sai se a transação segue uma regra) (ADR-0040). | Um cartão de sugestão que a pessoa aceita ou dispensa. | — | **Manter.** É sugestão: nada muda sem a pessoa, e dispensar fica lembrado. |
| ~~Sugestão por nome parecido~~ | `RuleSuggestions` (`similar` e `MIN_SIMILAR` saíram) | Propunha "nome começa com" a partir do começo comum com outro favorecido, sem nenhuma escolha à mão. | — | — | **Tirada** ([#379](https://github.com/Arthur-Luciani/financas/issues/379), ADR-0040). O palpite de categoria por nome parecido continua. |
| Favorecido que pede regra | `RuleHints`, `WINDOW_DAYS = 90`, `MIN_MANUAL = 3`; usado em `RuleSuggestions` e `ListPayeesUseCase` | Nos últimos 90 dias, 3 ou mais classificadas à mão do favorecido e um sinal: categorias diferentes, mesmo valor repetido entre valores diferentes, ou trocas à mão da categoria da regra (ADR-0039). A regra proposta é a faixa de um grupo de 3 ou mais escolhas à mão da mesma conta, sem a transação analisada e sem escolha de outra conta dentro da faixa; sem essa base, não há sugestão (ADR-0040). | Um cartão de sugestão na revisão e a etiqueta "Regra sugerida" em O que o Cofre aprendeu, com o motivo. | — | **Manter.** É sugestão: a regra é desenhada com a pessoa no diálogo, e "Não sugerir" fica lembrado. |
| Sugestão de junção | `JoinSuggestions`, `TRANSFER_DAYS = 5`, `REVERSAL_DAYS = 30` | Saída e entrada de mesmo valor: transferência entre contas suas (até 5 dias) ou estorno na mesma conta e com a mesma identidade (até 30 dias). | Sugestão de juntar; cada transação entra em uma só. | — | **Manter.** A pessoa confirma e "não é a mesma coisa" fica lembrado. |
| Estorno pareado | `RefundPairs` | Junta sozinho a devolução marcada pela fonte (`Channel.REVERSAL`) com a saída de mesmo valor, conta e identidade, a mais recente até a data da devolução. | A transação já aparece juntada. | A marca de devolução da fonte (já é usada). | **Manter.** É o único que age sem confirmação, mas só com a marca explícita da fonte. |
| Entrada automática | `Classifier.decide` (entrada numa conta ativo que não é devolução) | Vira Rendimentos se o meio é `YIELD`, senão Receitas, com origem `AUTO`. | A entrada já chega classificada, marcada como automática. | O meio (`YIELD`) vem da fonte; "toda entrada é receita" é suposição. | **Manter** ([#288](https://github.com/Arthur-Luciani/financas/issues/288)). Está marcada como automática e se corrige e desfaz; deixar pendente encheria a revisão de salário e rendimento. Reembolso ou empréstimo devolvido entra como receita até a pessoa corrigir; quem quiser evitar usa favorecido ou regra. |
| Palpite de categoria da revisão | `CategoryGuesses`, `MIN_SIMILAR = 5` | Até 3 categorias para uma pendente: as mais usadas pelo mesmo favorecido; as dos outros favorecidos do mesmo ramo (a classe do CNAE principal, 5 dígitos, do CNPJ consultado; [ADR-0041](adr/0041-consulta-de-cnpj.md)); e, por nome parecido (começo igual com 5 letras ou mais), as dos outros favorecidos. Pessoa e regras para conta sua (pela classe da conta) não votam. | Os palpites com o motivo ("de 4 do favorecido", "do mesmo ramo: …", "nomes parecidos: …"). | — | **Manter.** Só aponta; a pessoa escolhe, e cada palpite mostra o motivo. |
| Favorecidos que parecem o mesmo | `CounterpartyNames.truncationOf`, `MIN_TRUNCATION = 20`; usado em `ListPayeesUseCase` | O nome que é começo de outro, com 20 letras ou mais, "provavelmente é o mesmo" (o Pix corta o nome em 25); e o mesmo CNPJ base (8 dígitos, `PayeeIdentifier.companyBase`), que é dado e vale mais, motivo "mesma empresa" ([ADR-0041](adr/0041-consulta-de-cnpj.md)). | Sugestão de juntar favorecidos. | — | **Manter.** É sugestão que a pessoa confirma. |
| Recorrentes | `RecurringDetector` e `RecurringCandidate` | Um grupo é recorrente se aparece em 2 ou mais meses e em 60% dos meses desde a primeira vez, com até 2 lançamentos por mês, valor dentro de ±20% da mediana e a primeira ocorrência a até 7 dias do dia típico (a cobrança por Pix, TED ou boleto não exige o dia). "Provável" com 2 meses, certo a partir de 3. O grupo é a regra que dá nome, o favorecido ou o nome informado. | A lista de recorrentes, com a marca de provável. | — | **Manter.** É leitura: não altera nada, e os limites estão no código com nome. |
| Pedido do email casado por valor e data | `OrderMatching`, `ReadOrder`; janela em `SearchOrdersUseCase` (`DAYS_BEFORE = 5`, `DAYS_AFTER = 1`) | O email de um gasto é o que cita o valor na janela de datas e que o tradutor leu com o total (ou a parcela) igual ao valor; dois pedidos válidos são ambíguos; o mesmo pedido disputado por duas transações fica com a de data mais perto, e à mesma distância as duas ficam ambíguas (ADR-0042). | Por ora nada (só o resultado guardado e a cobertura); o nome da transação vem da etapa seguinte, num lote que se desfaz. | — | **Manter.** Só vale com o total lido igual ao valor do gasto; na dúvida (ambíguo), nada é dado. |
| Nome em maiúsculas vira caixa de título | `DisplayNames` | Só a escrita: primeira letra maiúscula, conectivos minúsculos, siglas sem vogal e sufixos societários preservados. Um nome que já tem minúscula fica como veio. | Como o nome aparece. A chave de comparação não muda. | — | **Manter.** Decidida no [ADR-0030](adr/0030-nomes-do-banco-em-caixa-normal.md). |

## Notas

- O mapa começou com sete itens da issue; o palpite da revisão e os favorecidos parecidos foram achados
  na leitura do código.
- A issue cita o "Lembrar" da revisão (`ReviewUseCase.remembersByDefault`) como usuário de
  `looksLikePerson`. Hoje ele não usa mais: só exige um lançamento de fato e um nome utilizável.
- Constantes de limite (`MIN_REPEATED`, `TRANSFER_DAYS`, `TOLERANCE_PERCENT` etc.) são parte da
  heurística: mudar uma é mudar o comportamento, e o mapa acima deve mudar junto.
