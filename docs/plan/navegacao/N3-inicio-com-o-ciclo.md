---
fase: N3
issue: 86
status: em-andamento
depende: [N2]
---

# N3 — O Início conta o ciclo

## Objetivo
Contar a história do Cofre (ADR-0027, itens 1 e 3): a tela Conta vira o **Início**, que abre com o
ciclo da última sincronização (chegou, classifiquei, você confere, aprendi) e depois mostra "Para onde
foi". O aviso depois de salvar passa a dizer o que o Cofre aprendeu, e o primeiro uso conta a história
uma vez.

## Antes de começar
- Prancheta "Início" do **Cofre — App**, com os três estados no Tweaks (com pendência, em dia, nada
  novo), e a seção **A história do Cofre** do Fundamentos, com os textos de cada situação.
- Como saber o que aconteceu numa sincronização: o lote `SYNC` grava num lote só o que chegou e a
  classificação que o fim do lote faz (`ChangeCause.SYNC`, ADR-0016); as decisões da pessoa vêm em
  lotes `REVIEW`, `TRANSACTION`, `RULES` e `PAYEES`. Decidir na sessão, e registrar no handoff, como ler
  isso. **Recomendado:** uma leitura em `insights` que lê o último lote `SYNC` com novidade (as
  transações criadas nele e, entre elas, as que saíram classificadas) e a situação atual dessas
  transações, sem schema novo. Alternativa: a sincronização gravar as contagens no lote (precisa de
  coluna nova e migração).

## Escopo
- **Leitura do ciclo** (back, `insights`): `GET /api/cycle` (ou o nome que a sessão escolher) com:
  - quando foi a última sincronização com novidade e quantas transações chegaram;
  - quantas o Cofre classificou sozinho e quantas ficaram para a pessoa;
  - quantas ainda faltam agora, entre as que ficaram;
  - o que o Cofre aprendeu nos últimos 7 dias: as regras criadas ou editadas, os favorecidos que
    ganharam categoria padrão e os nomes juntados, em frases curtas, no máximo 3, com o total;
  - "nada novo" quando a última sincronização não trouxe nada, com a hora da última novidade.
  A identidade que fecha é **chegaram = classifiquei sozinho + ficaram para você**; o bloco mostra
  "faltam", que chega a zero quando a pessoa confere tudo (o estado "em dia").
- **Início** (front): a rota `/inicio`, com `/conta` e `/conta/:accountId` redirecionando (o "A fazer"
  e os links internos passam a usar `/inicio`), e o item "Início" no menu.
  - topo: a frase do ciclo em serif e a faixa com os capítulos 1 a 4; o 3 destacado, com "Revisar
    agora", quando faltar algo;
  - "O que eu aprendi nesta semana", com as frases da leitura e o link para os Cadastros;
  - "Para onde foi": o que a Conta já mostra (quanto você tem, o último mês, o saldo dia a dia, o mês a
    mês), sem mudar o cálculo.
- **Aviso depois de salvar** (sidebar e Revisar): "Aprendi: as próximas da Pessoa A de R$ 55,00 são
  Futebol. Mudei também 3 que já estavam aqui." quando a resposta cria ou edita uma regra ou a categoria
  padrão; "Feito. Só desta vez: na próxima eu pergunto de novo." quando não; e, para nome genérico, o
  porquê.
- **Primeiro uso**: o estado vazio do Início conta os cinco capítulos em poucas linhas e leva à conexão
  com o banco (`/sistema#conexao`).

**Testes**
- Fluxo (`FlowTest` com o `FakePluggy`): uma sincronização com transações que o Cofre classifica e
  outras que ficam pendentes → a leitura devolve chegaram, classifiquei, ficaram e faltam, e a soma
  fecha; depois de revisar uma, "faltam" diminui e o resto não muda; uma sincronização sem novidade →
  "nada novo"; uma regra criada → aparece no aprendido da semana.
- Vitest: o Início nos três estados e no primeiro uso; os redirecionamentos de `/conta`; o texto do
  aviso para regra, categoria padrão, "só desta vez" e nome genérico.

## Fora do escopo
Mudar como a sincronização ou o classificador funcionam; notificação fora do app; o ciclo de vários
dias (só a última sincronização com novidade).

## Checklist
- [x] forma de ler o ciclo decidida e registrada
- [x] leitura do ciclo + testes de fluxo
- [x] `/inicio`, redirecionamentos de `/conta` e o item do menu
- [x] bloco do ciclo e o aprendido da semana
- [x] "Para onde foi" com o conteúdo da Conta
- [x] aviso com "Aprendi" ou "Só desta vez"
- [x] estado vazio do primeiro uso
- [x] `README.md` (API) e `docs/dominio.md` com a leitura nova
- [x] testes do front
- [ ] capturas em 1280×800 e 412×915

## Critério de pronto
- Depois de uma sincronização real, o Início diz quantas chegaram, quantas o Cofre classificou e
  quantas faltam, e os números batem com a Revisar e o Histórico.
- Revisar tudo leva o Início ao estado "em dia"; sem novidade, ele diz "nada novo".
- Salvar uma resposta mostra o que o Cofre aprendeu.
- `npm test`, `mvn clean install` e CI verdes.

## Handoff

**Feito**
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Pendências descobertas**
- 
