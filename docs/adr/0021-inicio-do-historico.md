---
status: aceito
---

# ADR-0021: Início do histórico escolhido pelo usuário

## Status
Aceito (2026-10-10). Muda o ADR-0018 (a primeira sincronização lia sempre 12 meses) e detalha o
ADR-0019 (item 1, de onde a cobertura começa).
O `pluggy.properties` agora também se grava pela seção Configuração da tela Sistema ([ADR-0044](0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md)); o arquivo continua sendo a fonte e a decisão não muda.

## Contexto
A primeira sincronização pede ao Pluggy os 12 meses que o Open Finance libera. O usuário quer o Cofre
só a partir de 01/01/2026: os meses de 2025 não interessam e pesariam na revisão e nas médias.

Pedir menos ao Pluggy não basta. O saldo de abertura era datado no primeiro lançamento, e a cobertura
começa nele: com o primeiro lançamento em 02/01 (01/01 é feriado), janeiro ficaria parcial e fora das
médias, e o saldo de 01/01 sairia zero.

## Decisões
1. **O início do histórico é uma configuração local:** `since=yyyy-MM-dd` no
   `~/.financas/pluggy.properties` (escolha do usuário), ou a propriedade `cofre.pluggy.since`. Sem
   ela, vale o de antes (12 meses).
2. **A primeira sincronização lê desde o início**, se ele estiver dentro dos 12 meses que a fonte
   libera (`SyncWindow.first`). O que chega datado antes dele fica de fora, sem lançamento nem
   registro: o Pluggy filtra o `dateFrom` em UTC, e o fim do dia anterior em São Paulo vem junto.
3. **A conta acompanhada guarda desde quando o Cofre tem os lançamentos dela:** o `openedOn` da conta
   criada pela sincronização é o começo da janela lida (só com o início configurado). O saldo de
   abertura é datado no `openedOn` quando ele vem antes do primeiro lançamento; assim o saldo do
   primeiro dia está certo e a cobertura começa no início escolhido.
4. Mudar o início depois da primeira sincronização não apaga o que já entrou (o Livro guarda os fatos
   e os registros só por inclusão): para recomeçar, recria-se o `cofre.db`.

## Consequências
- O banco real foi recriado do zero com `since=2026-01-01` (os dados de out/2025 a dez/2025 saíram).
- O `openedOn` de uma conta acompanhada passa a ter efeito no saldo de abertura. As contas criadas à
  mão pela API com uma abertura antiga e lançamentos muito depois terão a abertura recuada até ela.
