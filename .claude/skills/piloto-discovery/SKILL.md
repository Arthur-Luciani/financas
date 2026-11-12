---
name: piloto-discovery
description: O discovery de uma issue para o Piloto (ADR-0037, ADR-0049 e ADR-0051; era a skill preparar): ensina a área antes de decidir (o mapa, a reexplicação e a prova do piloto-simulator, obrigatórios na área quente), resolve o "Em aberto" com o usuário, fatia as etapas por conceito, escreve o plano com um contrato por etapa (ou confere que o corpo da issue pequena já é um contrato) e, no fim, diz ao usuário para comentar `/piloto iniciar` na issue. Numa `ideia`, termina em ADR e issues, sem contrato. Sessão interativa. Use quando o pedido for "discovery da #N", "/piloto-discovery N", "preparar a issue N" ou "siga a skill preparar".
---

# O discovery de uma issue para o Piloto

É o primeiro dos três momentos do usuário (o discovery, destravar, revisar a entrega). A sessão é **interativa**: as
decisões são do usuário, e o resultado é um contrato que uma sessão autônoma (a skill `etapa`) segue sem perguntar
nada. O formato do contrato e a entrega estão no `docs/plan/processo.md`, item 4; a decisão, no
[ADR-0037](../../../docs/adr/0037-fluxo-autonomo.md), no [ADR-0049](../../../docs/adr/0049-piloto-legivel.md) e, para
o "Entender", no [ADR-0051](../../../docs/adr/0051-entender-antes-de-decidir.md). Uso: `/piloto-discovery <número da
issue>` ou "discovery da #N".

O retrabalho vem de **decidir antes de entender** (ADR-0051): por isso o "Entender" vem antes do "Em aberto".

**Nunca**: mandar a issue para o Piloto com algo "Em aberto", escrever contrato que deixa decisão para a sessão, tirar do
usuário o `Revisar` e o `Parar se`, pular o "Entender" na área quente, decidir pelo usuário que a área é (ou não é)
quente, mandar uma `ideia` para o Piloto (ela termina numa decisão, não numa implementação), preparar o que toca
`deploy/` ou `installer/` (a nuvem não tem Windows nem PowerShell: fica no PC).

## 1. Ler

A issue **com os comentários** (um comentário pode mudar o corpo), os ADRs que ela cita, o `CLAUDE.md` e o código que
ela toca. A issue é uma foto de quando foi escrita: confira se arquivos, funções e ADRs citados ainda existem e se o
problema ainda acontece. Cheque o estado: o checklist (etapas já feitas à mão), PRs abertos que a citam, planos em
`docs/plan/` que já falam dela.

## 2. Entender

1. **A área.** Diga qual área do código a issue toca: o contexto do back e o pacote (`classification`,
   `classification/rule`) ou a pasta do front (`front/rule`), como o `area-quente` conta. Para o `piloto-simulator`,
   a área do front é o caminho da pasta (`front/src/app/rule`), e no nome dos arquivos dele a `/` vira `-`
   (`mapa-classification-rule.html`).
2. **O número.** Rode `node tools/area-quente.mjs` (`--json` se for ler; `--dias <n>` muda a janela de 30 dias) e
   mostre ao usuário a linha da área: as issues e os bugs dela na janela, e se o script a sugere como quente (3 bugs
   ou mais). O contexto soma os pacotes dele: mostre a linha do pacote e a do contexto. Sem o `gh`, o script diz que
   não viu os tipos; diga isso também. Se ele avisar que o clone raso cortou a janela, rode o `git fetch` que ele
   sugere e rode de novo.
3. **A pergunta.** Pergunte ao usuário se a área é quente. **A decisão é dele**; o número só ajuda.
4. **Na área quente, os três, nesta ordem, antes do "Em aberto":**
   - o mapa: `piloto-simulator map <área>` (a skill `piloto-simulator`), publicado e com o link na conversa;
   - a reexplicação: peça ao usuário que explique a área com as próprias palavras, sem olhar o mapa; aponte, citando
     o mapa, cada ponto em que a explicação diverge do código (uma palavra trocada, um caminho que não existe, uma
     garantia que nenhum teste afirma);
   - a prova: a do fim do mapa (ou `piloto-simulator quiz <área>`, se o mapa saiu antes). Quando o usuário disser que
     respondeu, leia as respostas (`piloto-simulator`, "Ler as respostas") e **transcreva o resultado na conversa**:
     cada questão numa linha, com a resposta, a certeza e, na errada, a certa, o "por quê" e o destino; "sei e errou"
     em destaque. Cada `nao_sabia` ganha a explicação; cada `estranho` é candidato a uma `ideia`, que o usuário decide
     abrir (template do tipo, um rótulo, fora do Piloto). O envio do resultado pelo evento `prova` chega na etapa 3 do
     plano `docs/plan/piloto-ensina.md`; até lá, a conversa é o registro.
5. **Fora da área quente**, ofereça os três; o usuário escolhe quais quer (ou nenhum).
6. **Proposta vaga** (o usuário não consegue dizer o comportamento esperado): antes do contrato, um protótipo
   descartável sobre a demonstração (`docs/desenvolvimento.md`), **fora do repositório** (no diretório de rascunho da
   sessão ou num artifact), até o comportamento ficar dizível (ADR-0051, item 2). O que se decidiu nele vai para o
   comentário das decisões; o protótipo não.

## 3. Resolver o "Em aberto"

Cada item "Em aberto" (e pergunta sem resposta nos comentários) é decisão do usuário: pergunte, uma de cada vez, com
as opções e a sua recomendação. O que o "Entender" mostrou (uma divergência do mapa, uma questão errada) entra na
pergunta quando muda a decisão. A resposta vira **comentário na issue** e o corpo é atualizado. Com algo em aberto, a
issue não vai para o Piloto.

## 4. Fatiar

- **Uma ideia nova do modelo por etapa**: cada etapa muda um conceito (uma palavra do mapa, uma relação, uma
  garantia), não um pedaço de cada camada. Etapa que muda dois conceitos vira duas; o checklist "Etapas" da issue é
  atualizado com o usuário.
- **Outras issues no mesmo conceito**: procure as issues abertas que citam as palavras do mapa da área e as classes de
  "Onde mexe" (`gh api -X GET search/issues -f q='repo:{owner}/{repo} is:issue is:open <termo>'`, um termo por vez) e
  **avise o usuário de cada uma**, com o número e o porquê da suspeita. O que fazer com ela (juntar, esperar, seguir)
  é decisão dele, e vai para o comentário das decisões.

## 5. Escrever o plano (issue de mais de uma etapa)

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

## 6. Verificar e abrir o PR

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

## 7. Issue de uma etapa só

Sem plano e sem entrega: o contrato é o **corpo da issue**. Confira que ele tem o "Pronto quando" verificável (com os
testes e comandos), nada "Em aberto" (nem nos comentários), exatamente um rótulo de tipo (`bug`, `melhoria` ou
`manutenção`), um `## Etapas` (ou `### Etapas`) com **um** item sem `[x]` (o `iniciar` confere o corpo antes de disparar: sem `## Etapas`,
sem "Pronto quando", com "Em aberto" pendente ou sem um rótulo de tipo, a issue não entra, e o App comenta o que falta) e que
não toca `deploy/` nem `installer/` (isto a máquina não confere). Falta algo → escreva com o usuário, no corpo. Depois diga ao usuário
para comentar **`/piloto iniciar`** na issue: a sessão é disparada na hora, e o PR dela vai direto para a `main`, com
merge do usuário. O "Entender" (passo 2) vale igual: a issue pequena na área quente também passa pelo mapa e pela prova.

## 8. Ideia

A `ideia` não vai para o Piloto: não tem contrato, plano nem `/piloto iniciar`. O discovery dela faz os passos 1 a 4
(o "Entender" e as decisões) e termina em:

- um **ADR** em `docs/adr/` quando há decisão de arquitetura (num PR `docs:` com `Refs #<N>`);
- as **issues** que aplicam a decisão, `melhoria` (ou o tipo que couber, um rótulo, pelo template), cada uma com o
  "Pronto quando" e sem nada "Em aberto", **listadas no corpo da ideia** antes de fechá-la (processo, item 2). Cada
  uma passa depois pelo próprio discovery.

## 9. Resumo na sessão

Termine dizendo o que ficou pronto (o plano e o PR, a issue pronta para o Piloto, ou o ADR e as issues da ideia), o que
o "Entender" mostrou (a área, se ela é quente na decisão do usuário, o link do mapa e o resultado da prova), as
decisões que o usuário tomou, e o que ainda falta para a issue andar (o `/piloto iniciar` na issue, o merge do plano).
