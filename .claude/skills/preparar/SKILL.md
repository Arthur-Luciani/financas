---
name: preparar
description: Prepara uma issue para o Piloto (ADR-0037 e ADR-0049, #299 e #514): resolve o "Em aberto" com o usuário, escreve o plano com um contrato por etapa (ou confere que o corpo da issue pequena já é um contrato) e, no fim, diz ao usuário para comentar `/piloto iniciar` na issue. Sessão interativa. Use quando o pedido for "preparar a issue N" ou "siga a skill preparar".
---

# Preparar uma issue para o Piloto

É o primeiro dos três momentos do usuário (preparar, destravar, revisar a entrega). A sessão é **interativa**: as
decisões são do usuário, e o resultado é um contrato que uma sessão autônoma (a skill `etapa`) segue sem perguntar
nada. O formato do contrato e a entrega estão no `docs/plan/processo.md`, item 4; a decisão, no
[ADR-0037](../../../docs/adr/0037-fluxo-autonomo.md) e no [ADR-0049](../../../docs/adr/0049-piloto-legivel.md). Uso: `/preparar <número da issue>` ou "preparar a #N".

**Nunca**: mandar a issue para o Piloto com algo "Em aberto", escrever contrato que deixa decisão para a sessão, tirar do
usuário o `Revisar` e o `Parar se`, preparar uma `ideia` (ela termina numa decisão, não numa implementação), preparar
o que toca `deploy/` ou `installer/` (a nuvem não tem Windows nem PowerShell: fica no PC).

## 1. Ler

A issue **com os comentários** (um comentário pode mudar o corpo), os ADRs que ela cita, o `CLAUDE.md` e o código que
ela toca. A issue é uma foto de quando foi escrita: confira se arquivos, funções e ADRs citados ainda existem e se o
problema ainda acontece. Cheque o estado: o checklist (etapas já feitas à mão), PRs abertos que a citam, planos em
`docs/plan/` que já falam dela.

## 2. Resolver o "Em aberto"

Cada item "Em aberto" (e pergunta sem resposta nos comentários) é decisão do usuário: pergunte, uma de cada vez, com
as opções e a sua recomendação. A resposta vira **comentário na issue** e o corpo é atualizado. Com algo em aberto,
a issue não vai para o Piloto.

## 3. Escrever o plano (issue de mais de uma etapa)

`docs/plan/<nome>.md`, o `<nome>` curto e em minúsculas com hífens (vira `entrega/<N>-<nome>`). Começa com o título e
a linha `Issue: [#N](https://github.com/Arthur-Luciani/financas/issues/N)`; depois, a visão geral (o que muda, fora
do escopo) e uma seção `## k. <etapa>` por item do checklist "Etapas" da issue, **na mesma ordem e numeração** (etapa
já feita fica com seção só se ainda importa; o número segue o checklist). Cada seção, no formato do `processo.md`:

- `**Revisar:** sim|não` como primeira linha, com o porquê. Decida **com o usuário**: `sim` para migração de dados,
  mudança de comportamento que ele precisa sentir, decisão que o contrato só pôde fechar pela metade.
- `### Objetivo`, `### Onde mexe` (arquivos, classes, telas, **conferidos no código de hoje**), `### Comportamentos`
  (o que os testes afirmam: domínio em TDD, fluxos via HTTP, specs, jornadas), `### Decidido` (cada escolha com o
  porquê; na etapa de tela, o desenho, com os artboards da prancheta que ela segue e o viewport), `### Parar se`,
  `### Pronto quando` (comandos e o que conferir; na etapa de tela, os prints do `comprovar-pr`) e `### Handoff`
  vazio. Não há `### Desenho` (#517): o verificador o aponta.

**O teste do contrato**, etapa por etapa: *um agente faria isto sem perguntar nada?* Se falta decisão, pergunte ao
usuário agora; se a decisão não pode ser fechada agora, ela vira um `### Parar se` explícito, não um buraco. Lembre
que o `conferir-contrato` compara o diff com o texto: "Onde mexe" e "Comportamentos" precisam ser verificáveis no diff.

## 4. Verificar e abrir o PR

1. `node tools/verificar.mjs` verde (a regra `plano/contrato` cobra a linha `Issue:`, os campos e a numeração) e
   `node --test tools/*.test.mjs`.
2. Branch `docs/<N>-<nome>`, PR `docs:` com **`Refs #<N>`** (nunca `Closes`; a issue fecha no PR final da entrega),
   título em Conventional Commits em português e o corpo pelo `.github/pull_request_template.md`.
3. Diga ao usuário para comentar **`/piloto iniciar`** na issue (é ele quem comenta: o comando só vale do dono do
   repositório, e a sessão não fala na issue pelo Piloto). Pode ser já, antes do merge do plano: a issue grande sem o
   plano na `main` fica em `aguardando_plano` (o painel do App diz isso), e o **merge do plano** (que é do usuário)
   é o que começa a primeira etapa.
4. Diga ao usuário o que acontece depois: a sessão da etapa 1 abre sozinha no merge do plano (ou em até uma hora), o
   painel na issue mostra em que pé está, e ele só volta quando a sessão parar (responde com `/seguir <letra>`) ou no
   PR final.

## 5. Issue de uma etapa só

Sem plano e sem entrega: o contrato é o **corpo da issue**. Confira que ele tem o "Pronto quando" verificável (com os
testes e comandos), nada "Em aberto" (nem nos comentários), exatamente um rótulo de tipo (`bug`, `melhoria` ou
`manutenção`), um `## Etapas` (ou `### Etapas`) com **um** item sem `[x]` (o `iniciar` confere o corpo antes de disparar: sem `## Etapas`,
sem "Pronto quando", com "Em aberto" pendente ou sem um rótulo de tipo, a issue não entra, e o App comenta o que falta) e que
não toca `deploy/` nem `installer/` (isto a máquina não confere). Falta algo → escreva com o usuário, no corpo. Depois diga ao usuário
para comentar **`/piloto iniciar`** na issue: a sessão é disparada na hora, e o PR dela vai direto para a `main`, com
merge do usuário.

## 6. Resumo na sessão

Termine dizendo o que ficou pronto (o plano e o PR, ou a issue pronta para o Piloto), as decisões que o usuário tomou, e o
que ainda falta para a issue andar (o `/piloto iniciar` na issue, o merge do plano).
