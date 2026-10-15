---
status: substituido-em-parte
substituido-por: [19]
---

# ADR-0013: Tendências — o gasto entre meses

## Status
Aceito (2026-10-05).

**Depois do corte (v1.0.0, 2026-10-12):** Continua valendo; a média e a variação passaram para o back e usam só os meses cobertos (ADR-0019, itens 2 e 3).

## Contexto
O objetivo do Cofre é "saber para onde o dinheiro vai", e até aqui ele responde isso **um
mês por vez**. A Conta atravessa os meses, mas mostra o saldo, não o gasto. Não há como
ver se o mercado está subindo, se o delivery virou hábito ou se agosto foi um mês normal.

Desde o ADR-0012 (item 9), nome, favorecido e regras ficam gravados em cada transação, e
a categoria já ficava. Somar vários meses virou leitura: não precisa reaplicar nada.

## Decisões

### 1. Uma tela própria, no menu principal
`/tendencias` (e `/tendencias/:period`), logo depois do Mês: "Conta · Mês · Tendências ·
Transações · Recorrentes". O período da rota é o **último mês da janela**. Sem ele, a
janela termina no último mês importado. O seletor de mês anda com a janela.

### 2. A janela e a visão
- **6 meses** por padrão, com "6 meses | 12 meses" (`app-segmented soft`).
- **"Dia a dia | Com extraordinários"**, como no Mês, e abre em dia a dia: a bateria de
  agosto (R$ 3.200) não pode puxar a média.
- **As mesmas contas do Mês.** Cada mês da janela é o `GetMonthSummaryUseCase` daquele
  mês: o número de agosto nas Tendências é o mesmo do Mês, sempre.

### 3. Os meses, lado a lado
No topo, um livro-caixa com uma coluna por mês e três linhas: **Gasto** (da visão
escolhida), **Entradas** e **Sobrou**. Em cima de cada coluna fica a barra do gasto, com o
último mês em vinho e os outros em tinta clara. Clicar numa coluna abre aquele Mês.
- Mês **sem extrato** dentro da janela: coluna hachurada, "sem extrato", fora das médias.
- Mês **com pendentes**: a coluna marca "14 sem categoria". O número está incompleto, e
  a tela diz isso em vez de esconder.
- Meses antes do primeiro extrato não entram: a janela começa no primeiro mês importado,
  e "12 meses" com 3 importados mostra 3.

### 4. Por categoria
Uma linha por categoria de topo, ordenada pelo gasto na janela (na visão escolhida):
- **mini-barras**, uma por mês, na mesma escala da linha (o formato importa mais que o
  tamanho absoluto); o último mês em vinho;
- **o último mês**, **a média** e **a variação**.
- **A média** é a dos meses anteriores ao último, dentro da janela e com extrato. Mês com
  extrato e sem gasto na categoria conta como zero: não gastar também é dado.
- **A variação** compara o último mês com a média. Ela ganha cor quando é relevante:
  pelo menos 20% **e** pelo menos R$ 50 de diferença. Subiu: vinho, em negrito
  ("↑ 40%"); caiu: verde ("↓ 25%"). Abaixo disso, o percentual aparece em texto
  discreto. (Etiqueta `warn` sumia no fundo da linha aberta.)
- Sem mês anterior para comparar, média e variação mostram "—". Categoria que só aparece
  no último mês: "nova".
- "Sem categoria" entra como linha (hachurada, como no Mês), por último.
- Categorias arquivadas continuam aparecendo: o passado não muda por arquivar.

### 5. Abrir uma categoria
A linha abre, como no Mês, e mostra:
- **as subcategorias**, no mesmo formato (mini-barras, último, média, variação), com
  "Geral" para o que está só na categoria de topo;
- **quem mais pesa**: os 5 favorecidos com mais gasto na janela, com o total, a média por
  mês com extrato e em quantos meses apareceram. Agrupa pelo favorecido gravado (o
  cadastro, senão o nome do extrato), então "Aurora" junta as variações do nome.

### 6. Pouco histórico
Com um mês só, a tela mostra os valores daquele mês e uma dica: "a comparação começa no
segundo mês importado". Sem nada importado, o estado vazio de sempre com "Importar
extrato".

### 7. Destaques no Mês (entrega 2)
O Mês ganha, abaixo dos cartões, até 3 linhas com o que fugiu do normal **naquele mês**:
"Mercado: R$ 1.240, 40% acima da média de 5 meses". Usa a mesma conta e o mesmo limite
de relevância do item 4, e leva às Tendências. Sem nada relevante, ou sem mês anterior,
a seção não aparece.

## API

| Método | Rota | O que faz |
|---|---|---|
| `GET` | `/api/trends?to=2026-08&months=6` | Os meses da janela (gasto, gasto do dia a dia, entradas, pendentes, se tem extrato) e, por categoria de topo, o gasto de cada mês, as subcategorias e os favorecidos que mais pesam |

Sem `to`, a janela termina no último mês importado. `months` vai de 1 a 12. Os valores
vêm **por mês, com e sem extraordinários**, e as contas (média, variação, relevância)
ficam no front, em funções puras com testes (`trend/trends.ts`). Assim, trocar a visão
não chama o backend, e o Mês (entrega 2) usa as mesmas funções.

## Entregas
1. **Tela Tendências:** `GET /api/trends`, a tela, o item no menu, o catálogo (se surgir
   componente novo) e os testes.
2. **Destaques no Mês.**

Cada entrega atualiza `docs/dominio.md` e o README.

Feitas as duas (2026-10-05). Diferenças do desenho:
- o orçamento de aviso do bundle inicial passou de 500 kB para 550 kB: a `main` já estava
  em 499 kB. A tela é carregada sob demanda, como a de Regras;
- os destaques do Mês usam sempre o dia a dia ("Fora do normal no dia a dia"): o
  extraordinário já tem linha própria no cartão do gasto;
- no celular, os meses rolam dentro do cartão e a coluna Média some.

## Consequências
- Uma pergunta nova respondida ("isso é normal?") sem tabela nova: tudo sai do que já
  está gravado.
- As tendências só ficam boas com meses revisados. A tela marca o mês incompleto em vez
  de esconder, e a média de uma categoria pode mudar depois de revisar.
- Regra nova reescreve a categoria das transações `RULE` dos meses passados (ADR-0012),
  então as tendências do passado acompanham as correções. É o que dá coerência entre os
  meses, mas o passado não fica congelado.
- Orçamento e limites por categoria ficam para depois. A média é a base natural para
  sugerir um limite.
