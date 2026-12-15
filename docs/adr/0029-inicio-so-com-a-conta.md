---
status: aceito
---

# ADR-0029: O Início mostra só a conta

## Status
Aceito (2026-10-20). Substitui em parte o [ADR-0027](0027-navegacao-historia-e-vocabulario.md): o item 3
(o Início abre com o ciclo). Os outros itens e o item 1 (a história do Cofre) continuam valendo para as
demais telas. Não muda o domínio. Origem: #142. Em 2026-12-15 (#646), a tela passou a se chamar **Contas**
(`/contas`; `/inicio` redireciona); a decisão daqui não muda.

## Contexto
O Início abria com o ciclo da última sincronização (chegou, classifiquei, você confere, aprendi). Na
prática os quatro números quase sempre diziam "0 / — / 0 / N": ocupavam a metade de cima da tela e não
ajudavam a decidir nada, antes de chegar no que importa, que é quanto há e como a conta anda.

## Decisão
O Início mostra só a conta: "Você tem hoje", as abas das contas, o saldo da conta com as conferências, o
mês, o saldo dia a dia e o mês a mês. O lead é "Quanto você tem e como a conta anda.". Saem o bloco do
ciclo e o título "5 · Para onde foi".

- O que o ciclo avisava continua tendo lugar: o que falta conferir está no "A fazer" da barra lateral (com
  o número, e no celular a barra empilha em cima) e o que o Cofre aprendeu, em "O que o Cofre aprendeu".
- A leitura do ciclo sai junto, para não sobrar código morto: `GET /api/cycle` e, no back,
  `insights/*/cycle` (`GetCycleUseCase`, `Cycle`, `Learning`, `Learned`, `CycleController`) e
  `boot/infra/cycle/ConnectionsLastSync`. A regra de ArchUnit não muda: ela fala de contextos, não de
  pacotes.
- O estado vazio (a primeira vez, que conta a história inteira) continua como está.
- A história dos cinco capítulos (ADR-0027, item 1) continua guiando as outras telas: o aviso da sidebar
  depois de salvar, a Revisar e o estado vazio.

## Alternativas consideradas
- **Deixar o ciclo recolhido ou só quando há pendência:** ainda custa o código e a tela para um aviso que
  o "A fazer" já dá.

## Consequências
- O Início abre direto no saldo.
- Quem quiser ver "o que chegou na última sincronização" vê pelo Histórico, em Sistema.
