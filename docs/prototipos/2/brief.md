# Brief 2 para o Claude Design: de "pipeline" para app de gastos

Cole o texto abaixo (a partir do `---`) no **mesmo projeto "Financas"** do Claude Design e
anexe os 4 prints das telas.

Os prints que iam anexados (do app real, com dados de agosto/2026) saíram do repositório por
mostrarem dados reais (#47); as citações "print N" abaixo ficam como registro do que foi enviado.
Prints novos virão da demonstração (#31).

---

Na primeira rodada criamos o protótipo "Para onde foi" (Importar → Revisar → Mês). Ele
virou um app de verdade e funciona bem: anexei prints das telas atuais. O problema é que a
casca ficou com **cara de pipeline, não de app de controle de gastos**. Quero uma nova
rodada focada em **arquitetura da informação e tela inicial**, mantendo a identidade
visual (fundo off-white #f5f4ef, verde #4c7a68, Hanken Grotesk + Instrument Serif para os
números grandes).

## Quem usa e como

- Uma pessoa só, no computador (desktop). Não lança gasto por gasto.
- **Uma vez por mês**, quando o mês fecha, importa o PDF do extrato do banco. O app confere
  os saldos, categoriza sozinho o que já conhece e manda o resto para uma fila de revisão.
- **Várias vezes no mês**, abre o app só para ver *para onde o dinheiro está indo*.
- O objetivo é esse: **saber para onde foi**. Não há orçamento nem metas por enquanto.

## O que está errado hoje (ver prints)

1. A navegação é o processo: a barra lateral diz "Fechamento do mês: 1 Importar, 2 Revisar,
   3 Mês", e cada tela diz "Passo X de 3". Importar, uma tarefa mensal, tem o mesmo peso
   que o Mês, que é o produto.
2. O app abre em **Importar**, e não na resposta.
3. No Mês, as **Entradas** listam 11 linhas de "Rendimento da aplicação" de centavos, que
   são ruído. O card de gasto tem um vazio grande ao lado do número.
4. O seletor de mês oferece meses que não existem (setembro ainda não fechou).
5. Pendências ("14 para revisar") aparecem como uma faixa amarela, e não como algo que
   convida a resolver.

## O que eu quero

- **Início = o mês**: a tela que abre é "para onde foi" o mês mais recente com dados.
  O número principal é o **gasto do dia a dia** (sem extraordinários), com o total com
  extraordinários como secundário.
- **Tarefas viram avisos/ações, não passos de menu:**
  - "14 para revisar": caixa de entrada com contador, que leva à revisão e some quando zera.
  - "Setembro fechou: importe o extrato": lembrete com ação. Importar vira um botão ou
    painel/modal, não uma página fixa no menu.
- **Navegação de app:** Mês (início) · Transações (lista com busca e filtro por
  categoria) · Categorias (ajustes). Reserve espaço para **Recorrentes** (futuro).
- **A revisão continua como está** (print 2): um item por vez, categoria em um clique ou
  atalho (1–9, 0, -), "Lembrar para X" (L), "Extraordinário" (E), desfazer (Z), fila
  embaixo. Ela funciona bem; só mude como se chega a ela e a casca em volta.

## O que o app já faz (o design precisa comportar)

- **Categorias com subcategorias opcionais**, dois níveis: Transporte › Combustível,
  Estacionamento, Aplicativo; Lazer › Cinema, Futebol; Hobbies/Música › Aulas,
  Equipamentos. Uma transação fica em **um lugar só**, e o total da categoria é a soma das
  subcategorias mais o "geral". No Mês, clicar numa categoria mostra as subcategorias com
  os totais e depois as transações.
- **Extraordinário**: gasto grande e pontual (ex.: compra de uma bateria de R$ 3.200) que
  fica fora do "dia a dia". Alternância "Dia a dia / Com extraordinários".
- **Entradas** separadas do gasto (salário, rendimento). Rendimentos devem ser agrupados
  numa linha.
- **"Não é gasto"**: salário, rendimento e estorno pareado com o Pix original não entram
  no total.
- **Correção de categoria** clicando na transação, com dois escopos: "só esta" ou "sempre
  para este favorecido" (corrige a regra aprendida).
- **Conferência de saldos no import**: o extrato só entra se saldo inicial +
  movimentações = saldo final. Há avisos de "falta o extrato de julho".
- **Categorias**: criar, renomear, reordenar (a ordem define os atalhos), arquivar
  (sai das opções, mas fica no histórico) e subcategorias.

## Próximas funções (reservar lugar, não precisa detalhar)

- **Anotações rápidas**: no import, colar notas do mês ("390 aula de bateria") que o app
  associa às transações pelo valor, porque o extrato não traz a mensagem do Pix.
- **Recorrentes**: o app detecta sozinho o que se repete todo mês (mensalidade do
  futebol, assinaturas) e mostra "quanto do mês já está comprometido". É uma visão à
  parte, que não soma de novo no total.

## Dados de agosto/2026 (reais, anonimizados)

- Gasto dia a dia **R$ 2.812,18**; com extraordinários R$ 6.012,18 (1 extraordinário:
  bateria, R$ 3.200).
- Entradas R$ 5.306,24 (2 salários: 3.500,00 e 1.800,00; rendimentos: 6,24 no mês).
- Por categoria (dia a dia): Sem categoria 983,12 (14 pendentes) · Compras 576,84 ·
  Hobbies/Música 522,44 (Aulas 390, Equipamentos 132,44) · Transporte 356,80
  (Combustível 315,22, Estacionamento 33, Aplicativo 8,58) · Restaurantes e lanches
  309,08 · Lazer 54 (Cinema 30, Futebol 24) · Mercado 9,90.

## Entregáveis

1. Tela inicial (Mês) com a nova navegação, os avisos de pendências/import e as
   subcategorias abertas numa categoria.
2. Como se chega à revisão e como se volta (a revisão em si pode ser a atual).
3. Import como ação (botão/painel), com o resultado da conferência de saldos.
4. Tela Transações (lista, busca, filtro).
5. Estados: mês sem dados, tudo revisado, mês com muitos pendentes.
