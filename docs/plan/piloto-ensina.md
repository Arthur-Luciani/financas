# O Piloto ensina antes de decidir

Issue: [#537](https://github.com/Arthur-Luciani/financas/issues/537). Decisões:
[ADR-0051](../adr/0051-entender-antes-de-decidir.md), que complementa o [ADR-0037](../adr/0037-fluxo-autonomo.md) e o
[ADR-0049](../adr/0049-piloto-legivel.md). Processo: [`processo.md`](processo.md), itens 4 e 7. As decisões da ideia
estão na [#531](https://github.com/Arthur-Luciani/financas/issues/531#issuecomment-6809896312).

O Piloto ganha três pontos de contato que ensinam o modelo antes de decidir e depois de entregar:

- a skill **`piloto-simulator`**, com `map`, `quiz` e `debrief`, num caderno creme publicado como artifact;
- o **`piloto-discovery`** no lugar do `preparar`, com o passo "Entender" (obrigatório na área quente) e as ideias;
- o Piloto que **fala dos artefatos**: os eventos `artefato` e `prova`, a seção "Artefatos" no painel, o
  `/piloto prova` e a `ideia` aberta pelo App;
- o **debrief** que nasce ao final da entrega e a prova depois de um bug no `curta`;
- a **lista das invariantes**, tirada dos testes, que a `etapa` e o `conferir-contrato` leem.

**Fora do escopo:**
- o `docs/dominio.md` que encolhe para o vocabulário (a #511, no PR [#540](https://github.com/Arthur-Luciani/financas/pull/540));
- as invariantes da classificação no jqwik e o Javadoc dos testes da classificação (são da #512, ADR-0051, item 9);
- o ensaio (a simulação interativa de uma área com cálculo; opcional no ADR, item 1);
- um portão novo no `piloto.yml` para a área quente (ADR-0051, item 3: quem cobra é a skill);
- transformar o Piloto em plugin e renomear a `etapa` (ADR-0051, item 10);
- `deploy/` e `installer/`.

## Como usar

Esta issue anda **no próprio Piloto**, como a #514. Funciona porque nada do que ela muda vale antes do PR final:

- as etapas entram na `entrega/537-piloto-ensina`, e a `main` só recebe tudo no PR final, com o merge do usuário;
- o `piloto.yml` sempre roda o `tools/piloto.mjs` da `main`, e a sessão de cada etapa segue a skill `etapa` e o
  `conferir-contrato` da `main`: o Piloto que conduz esta entrega é o de hoje, e as etapas mexem no novo só nas
  branches delas.

**Todas as etapas estão com `Revisar: não`** (decidido com o usuário: o desenho já foi refinado na #531). A revisão é
o PR final. O merge pelo portão vem do `workflow_run` e do `issue_comment`, que rodam o `piloto.yml` da `main`.

O App já tem permissão de escrita em issues (ele comenta e edita o painel), que é a mesma de abrir a `ideia` da etapa 3:
nada muda na configuração dele.

**A virada é o merge do PR final.** O que só se confere usando de verdade fica para depois dele, com o usuário, e o
que falhar vira `bug`:
- a #512 passa pelo `piloto-discovery`, com mapa e prova, e o resultado da prova chega à issue pelo App;
- uma entrega de teste termina com o debrief no PR final e no painel, e o `/piloto prova` posta o resultado;
- uma resposta "o sistema está estranho" abre uma `ideia`.

A própria #537 termina pelo caminho de hoje (o PR final sem debrief): o debrief só existe depois do merge.

| # | Etapa | Depende de |
|---|---|---|
| 1 | [O simulator com map e quiz](#1-o-simulator-com-map-e-quiz) | — |
| 2 | [O discovery no lugar do preparar](#2-o-discovery-no-lugar-do-preparar) | 1 |
| 3 | [O Piloto fala dos artefatos](#3-o-piloto-fala-dos-artefatos) | 1 |
| 4 | [O debrief e a prova depois de um bug](#4-o-debrief-e-a-prova-depois-de-um-bug) | 1, 3 |
| 5 | [A lista das invariantes](#5-a-lista-das-invariantes) | — |

## Vocabulário fixo

Os nomes abaixo valem para todas as etapas. A etapa que precisar mudar um deles muda aqui também, no mesmo PR.

| Coisa | Nome |
|---|---|
| Skill do simulator | `.claude/skills/piloto-simulator/SKILL.md`, comandos `map <área>`, `quiz <área>`, `debrief <issue>` |
| Modelos do caderno | `.claude/skills/piloto-simulator/modelos/mapa.html` e `modelos/debrief.html` |
| Montar e medir o caderno | `tools/caderno.mjs` (`montar`, `medir`), testado em `tools/caderno.test.mjs` |
| Skill do discovery | `.claude/skills/piloto-discovery/SKILL.md` (a pasta `preparar` sai), uso `/piloto-discovery <N>` |
| Área quente | `tools/area-quente.mjs`, testado em `tools/area-quente.test.mjs` |
| Invariantes | `tools/invariantes.mjs`, testado em `tools/invariantes.test.mjs` |
| Eventos novos da sessão | `artefato` e `prova` (o `repository_dispatch` de hoje, `event_type: piloto`) |
| Comando novo | `/piloto prova` (comentário de `OWNER`, primeira linha) |
| Estados novos | `discovery` (a issue tem artefato, mas ainda não pediu o `/piloto iniciar`) e `debrief` (a última etapa entrou na entrega e o debrief foi pedido) |
| Campos novos do estado | `artefatos` (`[{ tipo, url, em }]`, `tipo` em `mapa`, `prova`, `debrief`) e `provaDoDebrief` (`null`, `pendente`, `pedida` ou `respondida`) |
| Tipos de prova | `origem` em `discovery`, `bug`, `debrief`, `avulsa` |
| Certeza | `chute`, `acho`, `sei` |
| Destino de uma resposta errada | `nao_sabia` ("eu não sabia") e `estranho` ("o sistema está estranho") |
| Marcadores novos | `<!-- piloto:prova id=<id> -->` (o comentário da prova) e `<!-- piloto:ideia prova=<id> questao=<q> -->` (o corpo da ideia aberta pelo App) |
| Documento das respostas no artifact | `prova/<id da questão>` no banco do artifact (capacidade `db`), como na amostra |

### A prova, de ponta a ponta

A página traz a prova num `<script type="application/json" id="prova">`, que o script fixo do modelo desenha:

```json
{
  "id": "537-mapa-classificacao-1",
  "area": "classificação",
  "commit": "b517bb2",
  "questoes": [
    {
      "id": "regra-muda",
      "resumo": "Editar a regra muda o nome das já classificadas?",
      "enunciado": "A regra da padaria manda para Doces…",
      "opcoes": [{ "id": "a", "texto": "…" }, { "id": "b", "texto": "…" }],
      "certa": "c",
      "explicacao": "<p>A conta fica em Doces…</p>",
      "fontes": ["Classifier.java:237", "ClassificationPropertyTest.java:143"]
    }
  ]
}
```

A resposta de cada questão fica no banco do artifact, em `prova/<id da questão>`:
`{ escolha, certeza, porque, entregueEm, destino }`. A sessão que lê as respostas (a do discovery, a do `curta`, a do
`/piloto prova`) monta o resultado e o manda no evento `prova`:

```json
{ "event_type": "piloto", "client_payload": { "issue": 512, "evento": "prova", "dados": {
  "id": "537-mapa-classificacao-1", "origem": "discovery", "area": "classificação",
  "artefato": "https://claude.ai/artifact/…",
  "questoes": [ { "id": "regra-muda", "resumo": "…", "resposta": "…", "certeza": "sei", "acertou": false,
                  "certa": "…", "porque": "…", "destino": "estranho" } ] } } }
```

## A máquina de estados: o que muda

As linhas abaixo **se somam** à tabela do [plano do Piloto legível](piloto-legivel.md#a-máquina-de-estados); as que
não aparecem continuam como estão. A etapa 3 faz as que não falam do debrief; a etapa 4, as do debrief.

| De | Evento | Condição | Para | Efeitos | Etapa |
|---|---|---|---|---|---|
| sem estado | `artefato` | — | `discovery` | `painel` (guarda o artefato) | 3 |
| qualquer outro | `artefato` | — | (igual) | `painel` (guarda o artefato; a mesma URL não se repete) | 3 |
| qualquer, inclusive sem estado | `prova` | — | (igual; sem estado, continua sem) | `ideias` (as `estranho`), `comentar: prova`; com estado, `painel` | 3 |
| qualquer | `prova` | `origem: debrief` | (igual) | os de cima, e `provaDoDebrief` vira `respondida` | 3 |
| `entrega_aberta`, `concluida` | `prova` (o comando) | há artefato `debrief` e `provaDoDebrief` não é `respondida` | (igual) | `reagir: entendi`, `disparar`, `painel` (`provaDoDebrief` vira `pedida`) | 3 |
| `discovery` | `iniciar` | as quatro linhas do `iniciar` de hoje | as de hoje | as de hoje (guardam `artefatos`) | 3 |
| `discovery` | `pausar` | — | (inválido) | `reagir: confuso` | 3 |
| `em_revisao` | `mergeada` | era a última | `debrief` | `marcar`, `disparar`, `painel` | 4 |
| `debrief` | `artefato` | `tipo: debrief` | `entrega_aberta` | `pr_final` (com o link), `comentar: entrega`, `painel` (`provaDoDebrief` vira `pendente`) | 4 |
| `debrief` | `relogio` | há mais de `SEM_SINAL_HORAS` | `entrega_aberta` | `pr_final` (sem o link), `comentar: entrega`, `painel` | 4 |
| `entrega_aberta` | `artefato` | `tipo: debrief` (chegou depois do prazo) | (igual) | `painel`, o link entra no corpo do PR final | 4 |

- O vigia ignora `discovery` (como `aguardando_plano` sem plano): não há sessão a esperar.
- O evento de mesmo nome que o comando (`prova`) se distingue pela origem: o comando vem do `issue_comment`, o
  evento, do `repository_dispatch`.

---

## 1. O simulator com map e quiz

**Revisar:** não — o visual foi aprovado nas amostras da #531; a revisão é o PR final.

### Objetivo
A sessão gera, de uma área do código, o mapa e a prova num caderno creme publicado como artifact privado: o mapa
tirado do código de hoje, com `arquivo:linha`, e a prova com as respostas guardadas no artifact. O visual é fixo; a
sessão só preenche o conteúdo.

### Onde mexe
- `.claude/skills/piloto-simulator/SKILL.md` (novo): os comandos `map <área>` e `quiz <área>`; o `debrief` fica
  anunciado como "etapa 4" e sem passo.
- `.claude/skills/piloto-simulator/modelos/mapa.html` e `modelos/debrief.html` (novos): o esqueleto, o CSS, o
  script da prova e o script de encaixe, tirados das amostras ([mapa](https://claude.ai/artifact/SarsrNiDosSqdgMcMLDYUw)
  e [debrief da #379](https://claude.ai/artifact/Nk8VjqgofsT7hjjdhakK8x)), lidas com a ferramenta `Artifact`
  (`action: read`).
- `tools/caderno.mjs` e `tools/caderno.test.mjs` (novos): `montar <modelo> <conteudo.html> <prova.json>` escreve a
  página no stdout; `medir <pagina.html> [--fotos <pasta>]` abre a página no Chromium do Playwright (o de `tools/`)
  em 1440×900 e em 390×844, devolve as linhas fora da pauta e, com `--fotos`, salva um print de cada viewport e o
  `legendas.json` no formato do `comprovar-pr`, que os publica com `publicar <PR> --saida <pasta>`.
- `docs/plan/processo.md`, item 7 (uma linha sobre o simulator) e `docs/operacao.md`, "O Piloto" (o que é, onde
  ficam os modelos, o artifact privado e só com dados da demonstração).

### Comportamentos
- `montar` troca só os pontos de encaixe do modelo (`<!-- conteudo -->` e o JSON da prova); o CSS e os scripts
  saem iguais ao modelo (o teste compara).
- `montar` recusa o JSON da prova sem `id`, sem `questoes`, com mais de 5 questões, questão sem `certa` entre as
  `opcoes` ou sem `fontes`.
- A função pura de medida (recebe as caixas de cada linha de texto e a altura da pauta) acusa a linha cujo pé não
  cai na pauta, com tolerância de 1 px, e ignora o que não é texto (caixa, post-it, desenho).
- `medir` sobre as duas amostras montadas pelos modelos devolve zero linha fora da pauta nos dois viewports (teste
  que pula, com o motivo, se o Chromium não estiver instalado, como o `comprovar-pr`).
- O script da prova no modelo grava `prova/<id da questão>` com `{ escolha, certeza, porque, entregueEm, destino }`
  e, sem `window.claude`, mostra "Resposta vista só nesta tela" (como a amostra).

### Decidido
- **O visual é o das amostras**, sem reinventar: papel creme, pauta azul de 30 px, margem vermelha, Atkinson
  Hyperlegible no texto, Caveat só nos títulos, nas notas e na correção, JetBrains Mono nas fontes do código; tema
  claro sempre (ADR-0051, item 5).
- **O mapa** tem as seções do ADR, item 1, nesta ordem: as palavras, o caminho da entrada à tela, o que os testes
  garantem e o que nenhum teste afirma, as heurísticas e os ADRs da área, onde é contraintuitivo (o post-it, marcado
  "leitura minha"). Toda afirmação cita `arquivo:linha` no commit que está no cabeçalho.
- **A prova** tem de 3 a 5 questões de previsão ("o que acontece se…"), cada uma com a certa conferida num teste ou
  no código, o "por quê" com as palavras do usuário e a certeza.
- **A área** é um contexto do back (`classification`), um pacote dele (`classification/rule`) ou uma pasta do front
  (`front/src/app/rule`); a skill lê o código dela, os testes, `docs/heuristicas.md` e os ADRs que a citam.
- **Publicar** é com a ferramenta `Artifact`, capacidade `db`, um artifact por entrega (ADR-0051, item 5). Antes de
  publicar, `node tools/caderno.mjs medir`: linha fora da pauta se corrige no conteúdo (texto que quebra o encaixe),
  nunca no CSS.
- **Dados**: só código e dados da demonstração, nunca dado real (CLAUDE.md, "Dados pessoais").
- O envio do resultado (o evento `prova`) **não entra nesta etapa**: a skill descreve como ler as respostas e montar
  o JSON de "A prova, de ponta a ponta", e a etapa 3 acrescenta o envio.

### Parar se
- A ferramenta `Artifact` não existir na sessão, ou as amostras não puderem ser lidas: sem elas os modelos seriam
  inventados.
- O encaixe na pauta não fechar nos dois viewports com o CSS das amostras (pediria mudar o visual aprovado).

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- `node tools/caderno.mjs medir` sobre as duas amostras montadas dá zero linha fora da pauta em 1440×900 e 390×844,
  com a saída no Handoff.
- O Handoff traz o link de um mapa e uma prova da área `classification` gerados pela skill (artifact privado, com o
  usuário como dono) e os prints do caderno nos dois viewports, do `medir --fotos`, publicados no PR com
  `node tools/comprovar-pr.mjs publicar <PR> --saida <pasta>`.

### Handoff

**Feito.**
- `.claude/skills/piloto-simulator/SKILL.md`: `map <área>` e `quiz <área>` (a área, o conteúdo do mapa na ordem do
  ADR, a prova, montar, medir e publicar, ler as respostas); o `debrief` anunciado como etapa 4, sem passo.
- `modelos/mapa.html` e `modelos/debrief.html`: o CSS das amostras sem mudança, o script da prova e o do encaixe. O
  script da prova agora lê as questões do `<script type="application/json" id="prova">` (as amostras as tinham no
  código), grava `prova/<id da questão>` com `{ escolha, certeza, porque, entregueEm, destino }` e usa os destinos
  `nao_sabia` e `estranho` do vocabulário (a amostra dizia `lacuna` e `contraintuitivo`). Os dois modelos terminam
  na prova, no resultado (placar, tabela e o aviso de "sei e errou", do debrief da #379) e num rodapé com o commit.
- `exemplos/mapa/` e `exemplos/debrief/`: o conteúdo e a prova das duas amostras da #531, que os testes montam e
  medem e que a skill dá como exemplo das classes.
- `tools/caderno.mjs` (`montar`, `medir`) e `tools/caderno.test.mjs` (18 testes; os do navegador pulam, com o motivo,
  sem o Chromium: a medida das amostras, o parágrafo torto que tem de ser acusado e o script da prova gravando com
  um banco falso).
- `docs/plan/processo.md`, item 7, e `docs/operacao.md`, "O Piloto": o simulator.

**A medida** (`node tools/caderno.mjs medir`, as duas amostras montadas pelos modelos, Chromium do Playwright, fontes
do Google carregadas):

```
mapa     1440×900: 0 linha(s) fora da pauta, de 56    390×844: 0 linha(s) fora da pauta, de 73
debrief  1440×900: 0 linha(s) fora da pauta, de 136   390×844: 0 linha(s) fora da pauta, de 176
```

**O mapa da `classification`**: [Mapa da classificação](https://claude.ai/artifact/1YsYwF55qjECRnErpiGWoo)
(artifact privado, do usuário, capacidade `db`), lido no commit `aac35a8`: as palavras, o caminho da edição de uma
regra à tela, os testes (e a lacuna do nome), as heurísticas e os ADRs, o post-it, e uma prova de 4 questões (a regra
que muda, a regra com mais condições, a entrada sem regra, a categoria arquivada). `medir`: 0 linha fora da pauta em
1440×900 (125 linhas) e em 390×844 (175). O banco respondeu ao `list` da coleção `prova` (vazio). Os prints dos dois
viewports estão no comentário do `comprovar-pr` no PR.

**Decisões.**
- **O `<title>` vem no conteúdo**, como primeira linha: o modelo só tem os dois pontos de encaixe, e o nome do artifact
  muda a cada página. O `montar` recusa o conteúdo sem ele, e também com `<script>`, `<style>`, `<link>`, `<img>`,
  `<iframe>`, atributo `on…` ou `javascript:` (o visual e a prova são do modelo).
- **A explicação da questão** entra na página como HTML, então só aceita `p`, `b`, `strong`, `em`, `mark`, `code` e
  `br`, sem atributos; as opções de uma questão não repetem o `id`.
- **A gravação da resposta** (achados do `/code-review`): uma escrita por vez em cada `prova/<id>`, sempre com o estado
  de agora; a resposta entregue antes de o banco responder é gravada quando ele chega; a tela diz "Guardando",
  "Resposta guardada" ou "Não consegui guardar" pelo resultado da escrita.
- **O `montar` recusa ainda** a prova sem `commit` (vai no rodapé) e com `id` de questão fora de minúsculas e hífens
  (é a chave no banco). O mínimo de 3 questões fica na skill, não no `montar`: a amostra do mapa tem uma só.
- **O pé da linha** é medido pelo texto na fonte do bloco (o centro do texto mais meia entrelinha), não pela caixa de
  linha: o "Pergunta 1" em letra de mão aumenta a caixa de linha 4,4 px para baixo sem tirar o texto da pauta (o
  print confere). A linha só com texto de outra fonte mede pela grade do bloco. Caixa, post-it, desenho, tabela e
  controle ficam de fora.
- **O `medir` usa o proxy do ambiente** (`HTTPS_PROXY`, com usuário e senha à parte, e o `NO_PROXY`) para baixar as
  fontes e diz quais não carregaram (pelas faces carregadas, não pelo `document.fonts.check`, que diz sim para a
  fonte que nem existe). A medida é sempre em escala 1; o print, em escala 2, numa aba à parte.

**Pegadinhas.**
- O comentário de cabeçalho do modelo não pode citar `<!-- conteudo -->`: o `-->` fecha o comentário e o resto vira
  texto na página.
- A pasta dos exemplos chama `exemplos/`, não `amostras/`: `amostras/` está no `.gitignore` (as respostas gravadas
  do Pluggy), em qualquer nível.
- No CI (o job das docs roda `node --test tools/*.test.mjs` sem o `npm ci --prefix tools`) os testes do navegador
  pulam; eles rodam onde o `comprovar-pr` roda, e o `medir` é passo da skill antes de publicar.

**Pendências descobertas.** Nenhuma.

## 2. O discovery no lugar do preparar

**Revisar:** não — a revisão é o PR final.

### Objetivo
O `preparar` vira `piloto-discovery` e ensina antes de decidir: mostra o mapa, pede que o usuário reexplique a área e
aplica a prova antes do "Em aberto" (obrigatório na área quente, oferecido fora dela); aceita `ideia`, que termina em
ADR e issues; fatia as etapas por conceito e avisa quando outra issue aberta mexe no mesmo conceito.

### Onde mexe
- `.claude/skills/preparar/` → `.claude/skills/piloto-discovery/` (`git mv`), com o `SKILL.md` reescrito.
- `tools/area-quente.mjs` e `tools/area-quente.test.mjs` (novos).
- O nome `preparar` (a skill, não o `tools/nuvem/preparar.sh`) em: `CLAUDE.md` (a linha do Piloto), `docs/plan/processo.md`
  (itens 4 e 7), `docs/operacao.md` ("O Piloto"), `docs/plan/prompt-de-sessao.md`, `.github/ISSUE_TEMPLATE/bug.yml`,
  `melhoria.yml` e `manutencao.yml` (a descrição das "Etapas") e o comentário de `tools/diagramas/o-piloto.svg`
  (e as cópias geradas em `.github/readme/`, pelo `node tools/diagramas.mjs`).
- Não mexe nos planos antigos nem nos ADRs que citam o `preparar` (são registro).

### Comportamentos
- `area-quente` lê o `git log` da `origin/main` (padrão 30 dias, `--dias <n>`), pega de cada commit as issues
  citadas (`Closes`, `Fixes`, `Resolves`, `Refs #N` no corpo) e os arquivos mudados, e conta as issues distintas por
  área: o contexto do back e o pacote abaixo da camada (`back/src/main/java/dev/financas/classification/domain/rule/…`
  → `classification` e `classification/rule`) e a pasta de primeiro nível de `front/src/app/` (`front/rule`).
  Testes e recursos do back contam para o contexto do caminho; o resto (docs, tools, CI) não é área.
- Com o tipo das issues (pelos rótulos, lidos por `gh api`; `--sem-github` pula), conta também os bugs, e **sugere
  como quente** a área com 3 bugs ou mais na janela; sem nenhuma, a de mais issues. Sem GitHub, sugere pela contagem
  de issues e diz que não viu os tipos.
- A saída é uma tabela em Markdown (área, issues, bugs, as issues) e a linha da sugestão; `--json` para a skill.
- Os testes usam um repositório Git de mentira (criado no teste) e um dublê do `gh`, como os do `comprovar-pr`.

### Decidido
- **Os passos do discovery**, nesta ordem: 1. Ler (como hoje); 2. **Entender**: rodar `node tools/area-quente.mjs`,
  mostrar o número da área que a issue toca e perguntar ao usuário se ela é quente (a decisão é dele); na quente,
  `piloto-simulator map`, a reexplicação pelas palavras do usuário (a sessão aponta o que divergir do mapa) e
  `piloto-simulator quiz`, **antes** do "Em aberto"; fora dela, oferecer os três; 3. Resolver o "Em aberto";
  4. Fatiar (uma ideia de modelo por etapa) e procurar issues abertas no mesmo conceito (as palavras do mapa e as
  classes de "Onde mexe", por `gh api search/issues`), avisando o usuário de cada uma; 5. Escrever o plano; 6.
  Verificar e abrir o PR (como hoje); 7. Resumo.
- **Proposta vaga** (o usuário não consegue dizer o comportamento esperado) ganha um protótipo descartável na
  demonstração antes do contrato, fora do repositório (ADR-0051, item 2).
- **`ideia`**: o discovery a aceita e termina em ADR (quando há decisão de arquitetura) e issues `melhoria`, listadas
  no corpo da ideia antes de fechá-la (processo, item 2); não há contrato nem `/piloto iniciar`.
- **O resultado da prova** do discovery: até a etapa 3 chegar à `main`, a skill transcreve na conversa; a etapa 3 põe
  o envio pelo evento `prova` nos dois skills.
- Uso: `/piloto-discovery <N>` ou "discovery da #N"; a descrição da skill cita "preparar" para o pedido antigo
  achar a nova.

### Parar se
- O renome pedir mudar um plano antigo ou um ADR aceito (são registro: o texto antigo fica).
- O `git log` da `origin/main` não trouxer as issues no corpo dos commits de squash (a contagem ficaria vazia).

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- `grep -rn "skill \`preparar\`\|/preparar\|skills/preparar"` fora dos planos antigos, dos ADRs e do `preparar.sh` não
  acha nada.
- `node tools/area-quente.mjs` rodado na entrega, com a saída no Handoff.
- O uso real (a #512 pelo discovery) é depois do merge do PR final (veja "Como usar").

### Handoff

**Feito.**
- `.claude/skills/preparar/` → `.claude/skills/piloto-discovery/` (`git mv`), com o `SKILL.md` reescrito nos passos do
  "Decidido": 1. Ler; 2. **Entender** (a área, o número do `area-quente`, a pergunta ao usuário; na quente, o mapa, a
  reexplicação e a prova, antes do "Em aberto"; fora dela, oferecidos; a proposta vaga com o protótipo descartável fora
  do repositório); 3. Resolver o "Em aberto"; 4. Fatiar (uma ideia do modelo por etapa e as issues abertas no mesmo
  conceito, por `gh api -X GET search/issues`); 5. Escrever o plano; 6. Verificar e abrir o PR; 7. Issue de uma etapa;
  8. **Ideia** (termina em ADR e issues listadas no corpo dela, sem contrato); 9. Resumo. A descrição cita "preparar"
  para o pedido antigo achar a nova. O resultado da prova é transcrito na conversa até a etapa 3.
- `tools/area-quente.mjs` e `tools/area-quente.test.mjs` (19 testes: as issues do corpo, as áreas de um arquivo, a
  contagem, a sugestão com e sem GitHub, a janela e o clone raso num repositório Git de verdade criado no teste e um
  dublê do `gh`).
- O nome `preparar` (a skill) trocado em: `CLAUDE.md` (a linha do Piloto), `docs/plan/processo.md` (itens 4 e 7, com
  um item "O discovery" no 7), `docs/operacao.md` ("O Piloto": um parágrafo "O discovery" e a linha do script no
  apêndice), `docs/plan/prompt-de-sessao.md`, os três templates de issue e o comentário de `tools/diagramas/o-piloto.svg`
  (as cópias em `.github/readme/` regeneradas pelo `node tools/diagramas.mjs`).

**O `area-quente` na entrega** (`node tools/area-quente.mjs`, `origin/main` em `aac35a8`, com o `gh`; as 8 primeiras
linhas de 63 e a sugestão, como o script imprime):

```
Área quente: origin/main, últimos 30 dias.

| Área | Issues | Bugs | As issues |
|---|---|---|---|
| `front/transaction` | 39 | 12 | #38, #84, #85, #86, #92, #100, #176, #232, #235, #257, #259, #261, #262, #264, #266, #280, #291, #294, #295, #343, #344, #345, #376, #392, #393, #397, #398, #408, #421, #451, #458, #472, #475, #476, #483, #488, #493, #502, #513 |
| `classification` | 43 | 9 | #33, #35, #60, #63, #85, #92, #95, #171, #173, #219, #224, #235, #245, #246, #252, #254, #257, #258, #259, #261, #262, #264, #266, #287, #291, #293, #294, #295, #369, #374, #376, #379, #404, #406, #408, #417, #421, #422, #431, #464, #476, #483, #513 |
| `front/review` | 24 | 5 | #85, #86, #92, #95, #176, #257, #261, #262, #264, #266, #280, #291, #294, #295, #374, #376, #392, #393, #397, #408, #475, #476, #479, #513 |
| `classification/correction` | 23 | 5 | #63, #85, #95, #171, #173, #219, #235, #254, #257, #259, #261, #262, #264, #266, #293, #294, #295, #374, #376, #408, #476, #483, #513 |
| `front/rule` | 25 | 4 | #41, #85, #176, #245, #246, #257, #259, #262, #295, #345, #374, #375, #376, #392, #393, #394, #397, #398, #408, #471, #475, #476, #479, #483, #513 |
| `front/shared` | 24 | 4 | #36, #57, #85, #92, #176, #257, #259, #262, #293, #392, #393, #394, #397, #398, #408, #458, #472, #475, #476, #479, #483, #488, #492, #513 |
| `ledger` | 22 | 4 | #24, #34, #35, #77, #85, #125, #173, #175, #219, #224, #235, #252, #254, #259, #262, #293, #311, #376, #408, #421, #483, #513 |
| `ledger/transaction` | 16 | 4 | #24, #34, #35, #77, #85, #125, #173, #175, #219, #224, #235, #254, #408, #421, #483, #513 |
…
Sugestão: `front/transaction` é quente (12 bugs na janela, e o limiar é 3). Também: `classification`, `front/review`, `classification/correction`, `front/rule`, `front/shared`, `ledger`, `ledger/transaction`, `boot`, `front/learned`, `history`.
A decisão de a área ser quente é do usuário.
```

**Decisões.**
- **Os bugs vêm de uma consulta só** (`gh api …/issues?state=all&labels=bug --paginate`), não de uma por issue
  (achado do `/code-review`): na primeira versão, mais de 100 chamadas, e a #41 e a #60 (apagadas, HTTP 410) faziam a
  leitura inteira cair para "sem os tipos". O `gh` que falha dá a contagem sem os tipos, com um aviso.
- **Todas as áreas com 3 bugs ou mais saem como quentes** (`quentes` no `--json`, "Também:" no Markdown); a sugestão é
  a primeira, a de mais bugs. O contexto e o pacote contam os dois, como o contrato pede, e o contexto soma os pacotes
  dele: a skill manda mostrar as duas linhas (achado do `/code-review`, que via o contexto "quente demais").
- **O `front/src/app/api/` não é área**: é o `schema.d.ts` gerado do contrato, que muda em toda issue que mexe numa
  view do back (ADR-0032), e ninguém o edita à mão.
- **O arquivo direto na camada** (`classification/domain/Stamp.java`) conta só para o contexto; o direto em
  `front/src/app/` (`app.ts`) não é área. Os recursos do back (`db/cofre`, as fixtures do Pluggy) não têm o contexto
  no caminho e não são área.
- **`--ref <ref>`** (padrão `origin/main`) além do `--dias`: é o que deixa o teste rodar num repositório sem remote. O
  `git log` leva `--end-of-options` antes da ref e `--` depois (a ref que parece opção não vira opção) e
  `core.quotePath=false` (o caminho com acento sai sem escape).
- **Merges ficam de fora** (`--no-merges`): os da `main` são squash; o merge da `main` numa entrega contaria a mesma
  issue de novo.
- **Clone raso**: o aviso sai só quando um commit da borda do clone (`.git/shallow`) é mais novo que o começo da
  janela, com o `git fetch --shallow-since` que traz o resto.
- **O nome da área para o simulator**: a pasta do front vai com o caminho (`front/src/app/rule`) e a `/` vira `-` no
  nome dos arquivos (achado do `/code-review`).

**Pegadinhas.**
- Na nuvem o clone é raso: sem o `git fetch --shallow-since="45 days ago" origin main`, a janela vem cortada (o script
  avisa, e a contagem sai menor).
- O "Parar se" do `git log` sem issues no corpo não aconteceu: 107 linhas com `Closes/Fixes/Resolves/Refs #N` nos 50
  commits da janela.

**Pendências descobertas.**
- Os planos antigos (`fluxo-autonomo.md`, `piloto-legivel.md`) e os ADRs ainda citam a skill `preparar` → descartada
  (são registro, "Onde mexe").

## 3. O Piloto fala dos artefatos

**Revisar:** não — máquina coberta pela tabela em `tools/piloto.test.mjs`; a revisão é o PR final.

### Objetivo
O que o simulator gera chega à issue na voz do App: o link de cada artefato numa seção "Artefatos" do painel (que
nasce antes do `/piloto iniciar`), o resultado da prova num comentário, a `ideia` aberta para cada "o sistema está
estranho" e o `/piloto prova`, que pede a leitura das respostas do debrief.

### Onde mexe
- `tools/piloto.mjs`: `eventoDaSessao` (os eventos `artefato` e `prova`, sem `etapa`), `lerComando` (`/piloto prova`),
  `ESTADOS` (`discovery`), `REGRAS` (as linhas da etapa 3 em "A máquina de estados: o que muda"), `estadoNovo`
  (guarda `artefatos` e `provaDoDebrief`), `PARADOS` do vigia, `ESTADOS_NO_PAINEL` e `COMANDOS_DO_ESTADO`,
  `textoDoPainel` (a seção "Artefatos" e a linha da prova do debrief), `textoDaProva` e `textoDaIdeia` (novos), os
  efeitos `comentar: prova` e `ideias`, e o `aplicar` (o evento sem estado que não cria estado).
- `tools/piloto.test.mjs`: as linhas novas da tabela, os textos e o `executar` com o GitHub de mentira.
- `.claude/skills/piloto-simulator/SKILL.md` e `.claude/skills/piloto-discovery/SKILL.md`: o envio do `artefato` ao
  publicar e da `prova` depois das respostas.
- `.claude/skills/etapa/SKILL.md`: a trava aceita `entrega_aberta` e `concluida` com `provaDoDebrief: pedida` (lê as
  respostas do artifact `debrief` do estado com a ferramenta `ArtifactData` e manda a `prova`, `origem: debrief`).
- `docs/operacao.md` ("O Piloto": os eventos, o comando, os estados, o painel) e `docs/plan/processo.md`, item 7.
- Não mexe no `.github/workflows/piloto.yml`: o `if` dele já deixa passar o `/piloto` e o `repository_dispatch`.

### Comportamentos
- `eventoDaSessao` aceita `artefato` com `dados.tipo` em `mapa`, `prova`, `debrief` e `dados.url` no formato
  `https://claude.ai/artifact/<id>` ou `https://claude.ai/code/artifact/<id>`; recusa outro tipo ou outra URL, com
  aviso.
- `eventoDaSessao` aceita `prova` com `dados.id`, `dados.origem` (os quatro tipos), de 1 a 10 questões, cada uma com
  `resumo` e `resposta` (até 300 caracteres), `certeza` (das três), `acertou` booleano e, na errada, `certa`
  (até 300), `porque` (até 1500) e `destino` (dos dois); recusa o que passar dos limites ou faltar, com aviso. O
  `artefato` e a `prova` não levam etapa e valem sem estado.
- Cada linha nova da tabela tem o seu teste em `transicao`, inclusive as inválidas (`pausar` em `discovery`,
  `/piloto prova` sem artefato `debrief`, `/piloto prova` com a prova `respondida`).
- `textoDaProva` (fixado no teste): o marcador `<!-- piloto:prova id=<id> -->`, o título com a área e a origem, o link
  do artefato, uma linha por questão (✅ ou ❌, o resumo, a resposta em palavras e a certeza); na errada, a certa, o
  "por quê" e o destino (`→ #M` para a ideia aberta); "sei e errou" com ⚠️ e em negrito. O texto que veio da sessão
  passa pelo `numaLinha`, perde os comentários HTML e tem cada menção (`@nome`) posta entre crases, para não falar
  como o Piloto nem notificar ninguém.
- `ideias`: para cada questão `estranho`, o App abre uma issue com o rótulo `ideia`, o título "O sistema está estranho:
  <resumo>" (até 120 caracteres) e o corpo do formulário de ideia (Motivação, O que explorar, Em aberto) com o
  marcador `<!-- piloto:ideia prova=<id> questao=<q> -->`; a que já existe com o mesmo marcador não se repete.
- O painel com artefatos mostra a seção "Artefatos" (uma linha por artefato: o tipo, o link e a data) e, com
  `provaDoDebrief`, a linha "Prova do debrief: pendente | pedida | respondida"; o estado `discovery` aparece como
  "🧭 Em discovery" com os comandos `/piloto iniciar` e `/piloto status`.
- No `executar`, o `repository_dispatch` com `prova` numa issue sem estado só comenta (e abre as ideias), sem gravar
  estado; com `artefato`, grava o estado `discovery` e cria o painel.

### Decidido
- **Sem estado, o `artefato` cria o `discovery`** e o painel (ADR-0051, item 6: "o evento cria o painel"); a `prova`
  sem estado (o `curta` num bug, a avulsa) só comenta: não há painel a manter.
- **O App formata a prova** a partir dos dados: a sessão manda campos, não Markdown (o texto é a interface com o
  usuário e fica fixado no teste, como a parada).
- **Os limites** são os de "Comportamentos": cabem num comentário do GitHub e no `client_payload`, e o texto que vem
  do evento é dado, nunca comando.
- **`/piloto prova`** só vale com artefato `debrief` e a prova não `respondida`; repetir com `pedida` dispara de novo
  (a sessão anterior pode ter caído; não há vigia nesses estados).
- **A sessão da prova** é a mesma tarefa "etapa", pelo estado, sem texto novo no disparo (decidido com o usuário).

### Parar se
- O formulário de ideia (`.github/ISSUE_TEMPLATE/ideia.yml`) não tiver mais as seções Motivação, O que explorar e
  Em aberto (o corpo da ideia aberta pelo App seguiria outro formato).
- Uma linha nova da tabela contradizer uma de hoje (a ordem das regras do `iniciar`, o `fechada`).

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes, com as linhas novas da tabela, os textos e o
  `executar` testados.
- O Handoff traz o Markdown de um painel com artefatos, de uma prova com uma questão errada em "sei" e de uma ideia,
  gerados pelos testes.
- O uso real (o comentário do App na #512, o `/piloto prova`) é depois do merge do PR final.

### Handoff

**Feito.**
- `tools/piloto.mjs`: o estado `discovery` (`ESTADOS`, o painel "🧭 Em discovery" com `/piloto iniciar` e
  `/piloto status`, o vigia o ignora); os campos `artefatos` e `provaDoDebrief` no `estadoNovo` (o `iniciar` de
  `discovery`, de `pausada` e de `concluida` os guarda); as linhas da etapa 3 em "A máquina de estados: o que muda"
  (`artefato` sem estado e com estado, `prova` em qualquer estado e sem estado, a de `origem: debrief`, o `/piloto prova`
  em `entrega_aberta` e `concluida`, `discovery` no `iniciar`, `pausar` inválido em `discovery`); o `eventoDaSessao`
  com o `artefato` e a `prova`, sem etapa e sem estado, conferidos campo a campo (`LIMITES_DA_PROVA`); o `lerComando`
  com o `/piloto prova`; a seção "Artefatos" e a linha da prova do debrief no `textoDoPainel` (e o `/piloto prova`
  entre os comandos enquanto ele vale); `textoDaProva`, `textoDaIdeia` e `falaDaSessao` (novos); os efeitos
  `comentar: prova` e `ideias`; o `aplicar` deixa o `artefato` e a `prova` passarem sem estado (a `prova` sem estado
  só comenta e não grava).
- `tools/piloto.test.mjs`: 39 testes novos (cada linha nova da tabela, as inválidas, os limites do evento, os textos
  fixados, o formulário de ideia contra o `ideia.yml` e o `executar` com o GitHub de mentira, que ganhou o
  `GET`/`POST /issues`).
- `.claude/skills/piloto-simulator/SKILL.md` (o `artefato` ao publicar com uma issue, a `prova` depois de ler as
  respostas), `.claude/skills/piloto-discovery/SKILL.md` (a prova vai pelo evento, não só pela conversa) e
  `.claude/skills/etapa/SKILL.md` (a trava, item 0 e item 5: `entrega_aberta` ou `concluida` com
  `provaDoDebrief: pedida` lê o artifact do debrief com o `ArtifactData` e manda a `prova`, `origem: debrief`).
- `docs/operacao.md` ("O Piloto": o estado e os campos novos, os eventos, o comando, o painel, a prova e a ideia) e
  `docs/plan/processo.md`, item 7.

**Os textos, gerados pelos testes** (as entradas de `tools/piloto.test.mjs`, "os textos dos artefatos e da prova").

O painel com artefatos:

```markdown
**🛠️ Sessão em andamento** · etapa 2 de 2 · há 1 h

- Entrega: `entrega/537-piloto-ensina`

| # | Etapa | | PR |
|---|---|---|---|
| 1 | O simulator | ✅ | #542 |
| 2 | O discovery | ▶️ | — |

**Artefatos**

- Mapa: https://claude.ai/artifact/1YsYwF55qjECRnErpiGWoo · 11/11/2026
- Prova: https://claude.ai/artifact/Prova2 · 12/11/2026

<!-- piloto:painel -->
Comandos: `/piloto pausar` · `/piloto status`
```

A prova com uma questão errada em "sei" (a ideia aberta é a #612):

```markdown
<!-- piloto:prova id=537-mapa-classificacao-1 -->
## 🧪 Prova: classificação (discovery)

Artefato: https://claude.ai/artifact/1YsYwF55qjECRnErpiGWoo

**1 de 3** certas.

- ✅ Entrada sem regra fica sem categoria? — Fica em "A classificar" (acho)
- ❌ ⚠️ **Editar a regra muda o nome das já classificadas? — Muda todas (sei): sei e errou**
  - Certa: Só as que a regra classificou e ninguém corrigiu
  - Por quê: A tela diz "aplicar a todas".
  - Destino: o sistema está estranho → #612
- ❌ A categoria arquivada recebe lançamento novo? — Não recebe (chute)
  - Certa: Recebe, se a regra apontar para ela
  - Destino: eu não sabia
```

A ideia (título e corpo):

```markdown
O sistema está estranho: Editar a regra muda o nome das já classificadas?

<!-- piloto:ideia prova=537-mapa-classificacao-1 questao=regra-muda -->
### Motivação

Na prova da área classificação (discovery, na #512), a resposta foi "Muda todas" (sei), e o código de hoje diz "Só as que a regra classificou e ninguém corrigiu". Quem respondeu achou que o sistema está estranho, não que não sabia.

O porquê, nas palavras de quem respondeu: A tela diz "aplicar a todas".

Artefato: https://claude.ai/artifact/1YsYwF55qjECRnErpiGWoo

### O que explorar

Se o comportamento de hoje é o que se quer, ou se o código deve mudar para ficar como a resposta esperava.

### Em aberto

- O comportamento de hoje fica, e o que muda é a explicação (o nome, a tela, a documentação), ou muda o código?

_Aberta pelo Piloto a partir da prova (ADR-0051)._
```

**Decidido.**
- **O comando e o evento `prova`** têm o mesmo `tipo` na máquina e se separam pelo `ev.prova`: o comando não o traz,
  o evento da sessão sempre. O comando inválido ganha 😕 (o `prova` entrou em `COMANDOS`); o evento da sessão nunca é
  inválido (vale em qualquer estado).
- **O `artefato` e a `prova` não leem a issue nem os planos** no `aplicar` (achado do `/code-review`): as linhas deles
  só usam o relógio.
- **A prova exige**, além do que o contrato lista, o `id` de cada questão (é o `questao=` do marcador da ideia), sem
  repetir, e a `area` (até 100) e o `artefato` (a URL de um artifact), que o título e o link usam. O `porque` vazio
  vale (o usuário nem sempre escreve); o `destino` é obrigatório na errada, e a skill pergunta antes de mandar. O id
  aceita letra com acento, ponto, barra e hífen, sem espaço nem `>`.
- **O texto da sessão** (`falaDaSessao`): a crase vira aspas simples (a solta casaria com a da menção e a deixaria de
  fora; achado do `/code-review`) e a menção depois de qualquer coisa que não seja letra ou número vai entre crases (o
  `_@nome_` também); o `@` de um email fica.
- **O título da ideia** corta por caractere, não por unidade UTF-16 (achado do `/code-review`).
- **O dia do artefato** no painel vai no fuso `America/Sao_Paulo`, como `dd/mm/aaaa`.

**Achados do `/code-review` que ficaram** (os corrigidos estão em "Decidido").
- O comentário da prova se repete quando o evento se repete → descartada (a prova mandada de novo, com mais respostas,
  é outro resultado; a ideia, essa sim, não se repete; o docstring do `fazerEfeitos` diz isso).
- O `artefato` com a mesma URL e outro tipo é ignorado → descartada (o contrato fixa "a mesma URL não se repete"; o
  debrief sai do modelo `debrief.html`, num artifact próprio).
- O marcador da ideia não leva a issue → descartada (o id da prova começa pelo número da issue, `<issue>-mapa-…`, pela
  skill do simulator).
- O `artefato` repetido grava uma transição sem mudança → descartada (a linha da tabela pede o `painel`; é ruído no
  histórico, sem efeito).
- A `prova` de `origem: debrief` deixa `respondida` sem conferir que havia debrief, e o `estadoNovo` guarda a
  `provaDoDebrief` na issue reaberta → descartadas (são as linhas e o "Onde mexe" do contrato; a etapa 4 põe
  `pendente` a cada debrief novo, e isso refaz o valor).
- O `pendente` não é escrito nesta etapa → resolvida na etapa 4 (a linha `debrief` + `artefato`).

**Pegadinhas.**
- O `.github/workflows/piloto.yml` não mudou (o contrato manda): o comentário do topo dele ainda lista só os eventos e
  comandos de antes. O `if` do job já deixa passar o `/piloto prova` e o `repository_dispatch`.
- A ideia abre pelo App (`Issues: Read and write`, que ele já tem); sem o App, pelo `GITHUB_TOKEN`, que o
  `piloto.yml` deixa escrever em issues.

**Pendências descobertas.**
- O comentário do topo do `piloto.yml` não cita os eventos `artefato` e `prova` nem o `/piloto prova` → #544 (o
  contrato desta etapa não deixa mexer no `piloto.yml`, e o da etapa 4 também não o cita).

## 4. O debrief e a prova depois de um bug

**Revisar:** não — a revisão é o PR final.

### Objetivo
Depois que a última etapa entra na entrega, o Piloto pede uma sessão de debrief antes do PR final: ela compara a
entrega com a `main`, publica o caderno do debrief e manda o link, que vai no corpo do PR final e no painel. Se ela
falhar, o PR final abre sem o link. No `curta`, a sessão oferece a prova quando o bug cita uma mudança recente.

### Onde mexe
- `tools/piloto.mjs`: `ESTADOS` (`debrief`), `REGRAS` (as linhas da etapa 4 em "A máquina de estados: o que muda"),
  `prazoVencido` (o `debrief`), `corpoDoPrFinal` (a linha do debrief, quando há link), `abrirPrFinal` e o efeito que
  põe o link no corpo do PR final que já existe, `ESTADOS_NO_PAINEL`.
- `tools/piloto.test.mjs`.
- `.claude/skills/piloto-simulator/SKILL.md`: o comando `debrief <issue>`.
- `.claude/skills/etapa/SKILL.md`: a trava segue em `debrief` (a sessão roda o `piloto-simulator debrief` e manda o
  `artefato` com `tipo: debrief`, sem `comecei`).
- `.claude/commands/curta.md` e `docs/plan/prompt-de-sessao.md` (os dois mudam juntos): a oferta da prova.
- `docs/operacao.md` ("O Piloto") e `docs/plan/processo.md`, itens 4 ("Entrega") e 7.

### Comportamentos
- O `mergeada` da última etapa leva a `debrief` com `marcar`, `disparar` e `painel`, sem `pr_final`.
- O `artefato` `debrief` em `debrief` leva a `entrega_aberta` com o PR final aberto com o link no corpo, o comentário
  de entrega e `provaDoDebrief: pendente`.
- O `relogio` em `debrief` depois de `SEM_SINAL_HORAS` leva a `entrega_aberta` com o PR final sem o link, sem nova
  tentativa; antes do prazo, nada.
- O `artefato` `debrief` que chega em `entrega_aberta` entra no painel e no corpo do PR final aberto (uma vez só).
- `corpoDoPrFinal` com o link tem a seção `## Debrief` com ele, logo depois do `Closes #N`; sem link, sai como hoje.
- A issue de uma etapa só não passa pelo debrief (não tem entrega nem PR final).

### Decidido
- **O debrief** tem as partes do ADR-0051, item 1: o que mudou no modelo (antes e depois, as palavras que entraram e
  saíram), um caso concreto, o tour de leitura em ordem (decisão, caso de uso, domínio, testes, tela, com os prints
  do `comprovar-pr` dos PRs de etapa) e a prova sobre o modelo novo (3 a 5 questões). Compara
  `origin/main...origin/entrega/<N>-<nome>` e lê os Handoffs do plano.
- **A falha do debrief não trava a entrega**: um prazo só, `SEM_SINAL_HORAS` desde a entrada em `debrief`, e nenhuma
  nova tentativa (ADR-0051, item 7).
- **A sessão do debrief** é a mesma tarefa "etapa", com o texto `Issue #N`, e acha o que fazer pelo estado
  (decidido com o usuário); ela não manda `comecei` (o `eventoDaSessao` pede a etapa, e o debrief não é etapa).
- **O `curta` oferece a prova** quando o corpo do bug cita uma issue ou PR fechado nos 14 dias anteriores (o corte da
  foto do ADR-0051): `piloto-simulator quiz` da área que o bug toca, e o resultado pelo evento `prova` com
  `origem: bug`. É oferta, não trava.

### Parar se
- O debrief precisar de algo que a sessão da nuvem não tem (o `comprovar-pr` sem Chromium, a ferramenta `Artifact`
  ausente) de um jeito que não seja só tirar a parte dos prints.
- A mudança na linha do `mergeada` quebrar a issue de uma etapa só ou o caminho do `Revisar: sim`.

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes, com as linhas do debrief e o `corpoDoPrFinal`
  testados.
- O Handoff traz um debrief desta própria entrega (as etapas 1 a 3), gerado pela skill na sessão da etapa e publicado
  como artifact privado.
- A entrega de teste com o debrief de verdade é depois do merge do PR final.

### Handoff

**Feito.**
- `tools/piloto.mjs`: o estado `debrief` (`ESTADOS`, o painel "📝 Debrief da entrega: a sessão compara a entrega com a
  `main`", só com o `/piloto status`, sem o "etapa k de n"); as linhas da etapa 4 em "A máquina de estados: o que muda"
  (o `mergeada` da última etapa leva a `debrief` com `marcar`, `disparar` e `painel`; o `artefato` `debrief` em
  `debrief` leva a `entrega_aberta` com `pr_final`, `comentar: entrega`, `painel` e `provaDoDebrief: pendente`; o
  `relogio` em `debrief` depois de `SEM_SINAL_HORAS` leva a `entrega_aberta` sem o link e sem nova tentativa; o
  `artefato` `debrief` em `entrega_aberta` faz o efeito novo `debrief_no_pr_final` e o `painel`); o `prazoVencido` com o
  `debrief`; `comDebrief` e `linkDoDebrief` (novos) e o `corpoDoPrFinal` com a seção `## Debrief` logo depois do
  `Closes #N`; o `abrirPrFinal` com o link (e, se o PR final já existe, o link entra nele); o `textoDaEntrega` com o
  link do debrief, ou o aviso de que ele não chegou no prazo.
- `tools/piloto.test.mjs`: as linhas novas da tabela (inclusive o `pausar` e o `/piloto prova` inválidos em
  `debrief`), o `corpoDoPrFinal` e o `comDebrief`, o `textoDaEntrega`, o painel em `debrief`, o vigia, e o `executar`
  com o GitHub de mentira (a última etapa vai a `debrief` e pede a sessão; o artefato abre o PR final com o link; o
  prazo o abre sem; o link que chega depois entra no corpo do PR final uma vez só; o PR final que falha não grava). O
  ensaio de mesa de duas etapas passa pelo `debrief`.
- `.claude/skills/piloto-simulator/SKILL.md`: o comando `debrief <issue>` (seção 6: o que ler, as partes do caderno
  na ordem do ADR-0051, item 1, a prova sobre o modelo novo, montar, medir, publicar e o evento `artefato`).
- `.claude/skills/etapa/SKILL.md`: em `debrief`, a sessão é a do debrief (passo 2.6), sem `comecei`, e manda o
  `artefato`; sem Chromium ou sem `Artifact`, encerra sem evento (o prazo abre o PR final).
- `.claude/commands/curta.md` e `docs/plan/prompt-de-sessao.md` (a mesma frase): a oferta da prova num bug que cita
  uma issue ou PR fechado nos 14 dias anteriores.
- `docs/operacao.md` ("O Piloto": o estado, os eventos, o vigia, o aviso de entrega, os efeitos, "O debrief da
  entrega" e "A prova depois de um bug") e `docs/plan/processo.md` (item 4, "Entrega", e item 7).

**O debrief desta entrega** (as etapas 1 a 3, gerado pela skill nesta sessão): [Debrief da
#537](https://claude.ai/artifact/E9b6kLS7yqzYWE8JY1JDFQ) (artifact privado, do usuário, capacidade `db`), lido em
`de4f6b2` contra `aac35a8` (a `main`): o que mudou no modelo (quando a issue passa a ter estado, os eventos novos, quem
escreve o resultado da prova, o Entender), as palavras (área quente e artefato entraram; preparar saiu), o caso da
#512, o tour de leitura com os prints do PR #542 e uma prova de 4 questões. `medir`: 0 linha fora da pauta em 1440×900
(144) e em 390×844 (195). O banco respondeu ao `list` da coleção `prova` (vazio). O evento `artefato` **não** foi
mandado: o `piloto.yml` roda o `tools/piloto.mjs` da `main`, que ainda não conhece o evento (só registraria um aviso).

**Decidido.**
- **O estado sem `entrega`** (de antes de ela ser guardada no estado) mantém o caminho antigo: o `mergeada` da última
  etapa abre o PR final direto. A issue de uma etapa só não chega a essa linha (ela sai pelo `fechada`), e o
  `Revisar: sim` chega pelo mesmo `mergeada`, então passa pelo debrief como as outras.
- **O `debrief` não pausa** (😕): ele tem prazo, e da `pausada` sem etapa pendente o `iniciar` não volta. O painel em
  `debrief` só lembra o `/piloto status`.
- **O debrief que chega depois do prazo** deixa a prova do debrief `pendente` se ela estava vazia (a respondida
  fica), para o painel mostrar a linha e o `/piloto prova` valer.
- **O aviso de entrega** traz o link do debrief, ou diz "O debrief não chegou no prazo: o PR final abriu sem ele."
  (pela última transição, que saiu de `debrief`).
- **O link no corpo do PR final já aberto** sai pelo App (que o abriu) e só se o corpo ainda não tem `## Debrief`.

- **A entrega nova da issue reaberta** começa o debrief sem o da entrega anterior: o `mergeada` que leva a `debrief`
  tira os artefatos `debrief` da lista e zera a `provaDoDebrief` (achado do `/code-review`: o link velho iria para o
  PR final novo).
- **O `comDebrief`** põe a seção depois do `Closes #N`; no corpo que não começa por ele (o PR final aberto à mão), no
  topo (achado do `/code-review`).
- **O `processo.md`, item 7,** cita as linhas que este plano soma à tabela do `piloto-legivel.md` (achado do
  `/code-review`; o `piloto-legivel.md` é registro e fica como está).

**Achados do `/code-review` que ficaram.**
- Se o PR final falha no `artefato` do debrief, nada é gravado, nem o link; o vigia abre o PR final sem ele depois do
  prazo → descartada (a falha reprova o job com `::error::` no log; o contrato fixa um prazo só e nenhuma nova
  tentativa, e gravar o link à parte pediria outra transição).
- A sessão do debrief que não roda (gatilho ausente, sessão caída) não tem nova tentativa → descartada (é o
  "Decidido" do contrato: a falha do debrief não trava a entrega).
- O aviso "não chegou no prazo" sai da última transição do histórico, não de um campo → descartada (a transição e o
  comentário estão no mesmo `executar`, e o teste fixa o texto).
- O `porDebriefNoPrFinal` lê o PR de novo depois da listagem → descartada (uma chamada a mais, só no link atrasado).

**Pegadinhas.**
- A própria #537 termina pelo caminho de hoje (o `piloto.yml` roda a `main`): o PR final dela sai sem debrief, e este
  debrief fica só aqui e no PR da etapa.
- No `executar`, o aviso "PILOTO_APP_TOKEN ausente" sai uma vez por execução; agora a entrega leva duas (o merge e o
  debrief).

**Pendências descobertas.**
- O comentário do topo do `piloto.yml` não cita o estado `debrief` → #544 (a mesma pendência da etapa 3, sobre o
  comentário do topo).

## 5. A lista das invariantes

**Revisar:** não — a revisão é o PR final.

### Objetivo
A teoria que o build garante vira uma lista que o agente lê: as invariantes tiradas dos testes de propriedade (o
nome e o Javadoc), por área. A `etapa` a lê antes de implementar, e o `conferir-contrato` reprova a etapa que some com
uma invariante sem o contrato dizer. Com a entrega completa, o ADR-0051 passa a aceito.

### Onde mexe
- `tools/invariantes.mjs` e `tools/invariantes.test.mjs` (novos).
- `.claude/skills/etapa/SKILL.md` (passo 3: ler as invariantes das áreas de "Onde mexe").
- `.claude/agents/conferir-contrato.md` (o `Bash` também pode rodar `node tools/invariantes.mjs --ref`; o passo novo
  de conferência).
- `.claude/skills/piloto-simulator/SKILL.md` (a seção "o que os testes garantem" do mapa parte da lista).
- `docs/adr/0051-entender-antes-de-decidir.md` (status aceito) e `docs/adr/README.md`.
- `docs/plan/processo.md`, item 7 e `docs/operacao.md` (uma linha cada).

### Comportamentos
- `invariantes [área]` lista, de `back/src/test/java/dev/financas/`, cada método `@Property` com a classe, o arquivo
  e a linha, o Javadoc do método (ou o da classe, sem o do método) e o nome em palavras
  (`balancesOfAllAccountsSumToZero` → "balances of all accounts sum to zero"); a área filtra pelo contexto ou pelo
  pacote, como no `area-quente`.
- `--ref <commit>` lê os testes daquele commit (`git ls-tree` e `git show`, sem mexer na árvore), e
  `--comparar <base> <sha>` lista as invariantes que sumiram ou mudaram de nome entre os dois.
- A saída é Markdown por área; `--json` para os agentes.
- Os testes usam arquivos Java de mentira e um repositório Git criado no teste.

### Decidido
- **Invariante é o `@Property` do jqwik** (CLAUDE.md, "Testes": as invariantes vão no jqwik); os outros testes não
  entram na lista.
- **A lista não é commitada**: é gerada na hora (ADR-0051, item 4: nenhuma doc nova para manter).
- **O `conferir-contrato` reprova** a invariante que some ou muda de nome no diff sem que "Onde mexe" ou "Decidido"
  a cite; enfraquecer uma (o teste fica, mas afirma menos) ele aponta como achado, lendo o diff do teste.
- **O ADR-0051 vira aceito** nesta etapa, a última: chega à `main` no PR final, que é quando o ADR diz que muda.

### Parar se
- Um teste de propriedade não seguir o padrão `@Property` num método (a extração pediria outra heurística).

### Pronto quando
- `node --test tools/*.test.mjs` e `node tools/verificar.mjs` verdes.
- `node tools/invariantes.mjs ledger` e `node tools/invariantes.mjs classification` rodados, com a saída no Handoff.
- `node tools/invariantes.mjs --comparar origin/main HEAD` sem diferença nesta etapa.

### Handoff

**Feito.**
- `tools/invariantes.mjs` (novo): `invariantes [área] [--ref <commit>] [--json]` lista os métodos `@Property` (também
  `@net.jqwik.api.Property`) de `back/src/test/java/dev/financas/`, com a classe, o arquivo, a linha do método, o nome
  em palavras e o Javadoc do método, ou o da classe (marcado "(Javadoc da classe)"); a área é a do `area-quente.mjs`
  (`areasDoArquivo`, importado: o contexto ou o pacote abaixo da camada), e a saída sai por área, a mais específica
  (`ledger`, `ledger/transaction`). Sem `--ref`, a árvore de trabalho; com `--ref`, o `git grep` acha os arquivos e o
  `git show` os lê. `--comparar <base> <sha>` parte do merge-base (como o `git diff <base>...<sha>`) e lista as que
  sumiram ou mudaram de nome, as novas, as que passaram a levar `@Disabled` e as de Javadoc mudado; com uma área que
  não tem invariante dos dois lados, recusa (com as áreas que têm). O `@Property` que não anota um método é erro (o
  "Parar se").
- `tools/invariantes.test.mjs` (novo): Java de mentira e um repositório Git criado no teste (o `--ref` sem mexer na
  árvore, o `--comparar` pelo merge-base com a base que andou depois, o commit sem teste de propriedade, a área errada).
- `.claude/skills/etapa/SKILL.md` (passo 3: as invariantes das áreas de "Onde mexe"), `.claude/agents/conferir-contrato.md`
  (o `Bash` pode rodar o script com `--ref` ou `--comparar`; o passo "Invariantes" e a linha da tabela, com o resultado
  `achado`, que não reprova sozinho), `.claude/skills/piloto-simulator/SKILL.md` (os `✓` do mapa partem da lista).
- O ADR-0051 passa a **aceito** (cabeçalho, "Status" e `docs/adr/README.md`); `docs/plan/processo.md`, item 7, e o
  apêndice dos scripts do `docs/operacao.md`, uma linha cada.

**Pronto quando.** `node --test tools/*.test.mjs` (os 29 do `invariantes`) e `node tools/verificar.mjs` verdes;
`node tools/invariantes.mjs --comparar origin/main HEAD`: "Sem diferença: as 34 invariantes continuam, com o mesmo nome
e o mesmo Javadoc." Todos os 34 `@Property` do back estão em métodos (o "Parar se" não aconteceu). A saída de
`node tools/invariantes.mjs ledger` e `node tools/invariantes.mjs classification`, nesta branch:

<details>
<summary>ledger (10) e classification (10)</summary>

```text
Invariantes (os `@Property` do jqwik) de a árvore de trabalho, área `ledger`: 10.

## ledger

- **the balance on the first anchor is the anchor** — (Javadoc da classe) O saldo na data da primeira âncora é a âncora (ADR-0014, item 8) depois de qualquer alteração: lançar à mão antes ou depois dela, classificar como gasto ou como transferência entre as contas suas, gravar outra âncora e desfazer uma alteração qualquer (inclusive um desfazer). E a conta tem no máximo uma abertura. Um contexto para a classe toda; cada tentativa usa contas novas.
  `OpeningBalancePropertyTest.theBalanceOnTheFirstAnchorIsTheAnchor`, `back/src/test/java/dev/financas/ledger/application/OpeningBalancePropertyTest.java:65`
- **undoing a change set goes back to the state before and redoing to the state after** — (Javadoc da classe) Desfazer volta ao estado anterior (ADR-0015, item 3), pela aplicação: para sequências aleatórias de lançar, classificar, dividir, juntar, separar, editar e mexer no cadastro (criar, editar e excluir regra, categoria padrão pela correção), depois de cada alteração, desfazê-la deixa as transações exatamente como antes (inclusive os ids dos lançamentos) e desfazer o desfazer as deixa como depois. Toda transação lida do banco passa pelo construtor, que recusa o que não soma zero. O desfazer só restaura a fotografia, sem reaplicar o cadastro (ADR-0033, item 3): por isso volta exatamente ao antes também quando a alteração mexeu no cadastro. Um contexto e um banco para a classe toda (cada tentativa acrescenta ao que as anteriores gravaram); os comandos chamam os casos de uso direto, sem HTTP, para caber muitas tentativas.
  `UndoPropertyTest.undoingAChangeSetGoesBackToTheStateBeforeAndRedoingToTheStateAfter`, `back/src/test/java/dev/financas/ledger/application/UndoPropertyTest.java:98`
- **repeating the same always for changes nothing** — Repetir o mesmo "Sempre para" não muda nada: nem as transações, nem as regras (ADR-0036).
  `UndoPropertyTest.repeatingTheSameAlwaysForChangesNothing`, `back/src/test/java/dev/financas/ledger/application/UndoPropertyTest.java:174`
- **undoing after the source revised the facts takes back only the decisions** — Fato e decisão não se misturam (ADR-0014): se a fonte revisa um fato (o pendente efetivado, o valor corrigido) depois da alteração, desfazê-la leva de volta só as decisões. Desfazer e revisar comutam: o resultado é o estado de antes com a mesma revisão, e refazer, o de depois com ela.
  `UndoPropertyTest.undoingAfterTheSourceRevisedTheFactsTakesBackOnlyTheDecisions`, `back/src/test/java/dev/financas/ledger/application/UndoPropertyTest.java:200`
- **every transaction sums to zero and no fact is lost or duplicated** — (Javadoc da classe) Invariantes do Livro (ADR-0015, item 3) sobre sequências aleatórias de criar, classificar, dividir, juntar, separar e revisar fato. O domínio pode recusar uma operação (exceção de domínio), mas nunca deixa uma transação desequilibrada nem perde ou duplica um fato.
  `LedgerPropertyTest.everyTransactionSumsToZeroAndNoFactIsLostOrDuplicated`, `back/src/test/java/dev/financas/ledger/domain/LedgerPropertyTest.java:132`
- **balance is the sum of the entries of the account** — (Javadoc da classe) Invariantes do Livro (ADR-0015, item 3) sobre sequências aleatórias de criar, classificar, dividir, juntar, separar e revisar fato. O domínio pode recusar uma operação (exceção de domínio), mas nunca deixa uma transação desequilibrada nem perde ou duplica um fato.
  `LedgerPropertyTest.balanceIsTheSumOfTheEntriesOfTheAccount`, `back/src/test/java/dev/financas/ledger/domain/LedgerPropertyTest.java:153`
- **balances of all accounts sum to zero** — (Javadoc da classe) Invariantes do Livro (ADR-0015, item 3) sobre sequências aleatórias de criar, classificar, dividir, juntar, separar e revisar fato. O domínio pode recusar uma operação (exceção de domínio), mas nunca deixa uma transação desequilibrada nem perde ou duplica um fato.
  `LedgerPropertyTest.balancesOfAllAccountsSumToZero`, `back/src/test/java/dev/financas/ledger/domain/LedgerPropertyTest.java:174`
- **separating a join gives back the same facts** — (Javadoc da classe) Invariantes do Livro (ADR-0015, item 3) sobre sequências aleatórias de criar, classificar, dividir, juntar, separar e revisar fato. O domínio pode recusar uma operação (exceção de domínio), mas nunca deixa uma transação desequilibrada nem perde ou duplica um fato.
  `LedgerPropertyTest.separatingAJoinGivesBackTheSameFacts`, `back/src/test/java/dev/financas/ledger/domain/LedgerPropertyTest.java:185`
- **any division in positive parts sums to zero and the debtor owes their parts** — (Javadoc da classe) O racha (ADR-0048) é um `split`: soma zero e o saldo do devedor é a soma das partes dele.
  `SplitBillPropertyTest.anyDivisionInPositivePartsSumsToZeroAndTheDebtorOwesTheirParts`, `back/src/test/java/dev/financas/ledger/domain/SplitBillPropertyTest.java:51`

## ledger/transaction

- **one event per passage to expense** — (Javadoc da classe) Invariante (ADR-0045): para qualquer sequência de classificar, voltar a "A classificar" e reclassificar, a transação dispara no máximo um `ExpenseRecorded` por passagem de "não é gasto" a "é gasto confirmado" (nunca por mudança).
  `TransactionEventsPropertyTest.oneEventPerPassageToExpense`, `back/src/test/java/dev/financas/ledger/domain/transaction/TransactionEventsPropertyTest.java:40`

Invariantes (os `@Property` do jqwik) de a árvore de trabalho, área `classification`: 10.

## classification

- **applying is idempotent** — (Javadoc da classe) Invariantes da classificação (ADR-0015, item 3), com cadastros e transações aleatórios: reaplicar é idempotente, nunca toca o que o usuário escolheu, o resultado só depende do cadastro de agora (não do caminho; salvo o que já estava numa categoria que foi arquivada, que fica) e toda transação continua somando zero.
  `ClassificationPropertyTest.applyingIsIdempotent`, `back/src/test/java/dev/financas/classification/domain/ClassificationPropertyTest.java:130`
- **reapplying reaches only the pending and is idempotent** — A mudança no cadastro (ADR-0033, item 3): reaplicar é idempotente, a pendente recebe o que o cadastro dá e a já classificada nunca muda, nem quando o cadastro mudou depois dela.
  `ClassificationPropertyTest.reapplyingReachesOnlyThePendingAndIsIdempotent`, `back/src/test/java/dev/financas/classification/domain/ClassificationPropertyTest.java:143`
- **reapplying never touches a manual classification** — (Javadoc da classe) Invariantes da classificação (ADR-0015, item 3), com cadastros e transações aleatórios: reaplicar é idempotente, nunca toca o que o usuário escolheu, o resultado só depende do cadastro de agora (não do caminho; salvo o que já estava numa categoria que foi arquivada, que fica) e toda transação continua somando zero.
  `ClassificationPropertyTest.reapplyingNeverTouchesAManualClassification`, `back/src/test/java/dev/financas/classification/domain/ClassificationPropertyTest.java:161`
- **applying depends only on the current cadastro** — Aplicar inteiro ("aplicar também", a identidade do favorecido, o cadastro que nasce) não tem memória.
  `ClassificationPropertyTest.applyingDependsOnlyOnTheCurrentCadastro`, `back/src/test/java/dev/financas/classification/domain/ClassificationPropertyTest.java:173`
- **every classification sums to zero** — (Javadoc da classe) Invariantes da classificação (ADR-0015, item 3), com cadastros e transações aleatórios: reaplicar é idempotente, nunca toca o que o usuário escolheu, o resultado só depende do cadastro de agora (não do caminho; salvo o que já estava numa categoria que foi arquivada, que fica) e toda transação continua somando zero.
  `ClassificationPropertyTest.everyClassificationSumsToZero`, `back/src/test/java/dev/financas/classification/domain/ClassificationPropertyTest.java:201`
- **the rules decide what the default and self decided before** — (Javadoc da classe) Mesmo resultado antes e depois de a categoria padrão e o "sou eu" virarem regras (ADR-0036, item 10): a conta e o fora da rotina que o Classifier dá com as regras que a migração cria são os do classificador de antes (o favorecido de antes e o classificador, reescritos aqui como referência: o `Payee` não guarda mais nada disso), com a ordem antiga das regras. Fora disso só as diferenças deliberadas, listadas na própria propriedade: a entrada de quem é "sou eu" agora é a transferência da segunda regra (antes ficava pendente); com a conta dele sem servir, cai no passo automático; a origem de quem é "sou eu" passa de `AUTO` para `RULE`. As regras do usuário têm todas duas condições: a ordem por especificidade (ADR-0036, item 1) coincide com a antiga, e o que a mudança de ordem faz com uma regra solta fica no `ClassifierTest`.
  `PayeeRulesEquivalenceTest.theRulesDecideWhatTheDefaultAndSelfDecidedBefore`, `back/src/test/java/dev/financas/classification/domain/PayeeRulesEquivalenceTest.java:217`

## classification/order

- **each order ends with at most one transaction** — (Javadoc da classe) Invariante: depois do desempate, cada pedido (Message-ID) fica "achou" para no máximo uma transação.
  `OrderPropertyTest.eachOrderEndsWithAtMostOneTransaction`, `back/src/test/java/dev/financas/classification/domain/order/OrderPropertyTest.java:21`

## classification/rule

- **sorted is a permutation in the effective order** — (Javadoc da classe) A ordem efetiva das regras (ADR-0036, item 1): mais condições primeiro, a prioridade desempata, o id desempata a prioridade.
  `RuleOrderPropertyTest.sortedIsAPermutationInTheEffectiveOrder`, `back/src/test/java/dev/financas/classification/domain/rule/RuleOrderPropertyTest.java:47`
- **sorting twice changes nothing and does not depend on the input order** — (Javadoc da classe) A ordem efetiva das regras (ADR-0036, item 1): mais condições primeiro, a prioridade desempata, o id desempata a prioridade.
  `RuleOrderPropertyTest.sortingTwiceChangesNothingAndDoesNotDependOnTheInputOrder`, `back/src/test/java/dev/financas/classification/domain/rule/RuleOrderPropertyTest.java:58`
- **a new rule on top precedes every existing rule of its specificity** — (Javadoc da classe) A ordem efetiva das regras (ADR-0036, item 1): mais condições primeiro, a prioridade desempata, o id desempata a prioridade.
  `RuleOrderPropertyTest.aNewRuleOnTopPrecedesEveryExistingRuleOfItsSpecificity`, `back/src/test/java/dev/financas/classification/domain/rule/RuleOrderPropertyTest.java:66`
```

</details>

**Decidido.**
- **A chave da comparação é a classe e o método** (sem o pacote): a classe que muda de pacote não some. Duas classes
  com o mesmo nome casam na ordem do arquivo e da linha, e a que sobra conta (achado do `/code-review`).
- **O `@Disabled`** (de qualquer pacote) acima ou abaixo do `@Property` marca a invariante como desligada, e a que passa
  a levá-lo sai em "Desligadas", que o `conferir-contrato` trata como a que sumiu (achado do `/code-review`; o
  `CLAUDE.md` já proíbe desligar teste).
- **O `conferir-contrato` não confia no script que a etapa mudou**: se o diff toca o `invariantes.mjs` ou o
  `area-quente.mjs`, a linha fica `não verificável` e ele lê os `@Property` direto no diff (achado do `/code-review`).
  Nesta etapa é o caso (o script nasce aqui).
- **O `--comparar` com área errada recusa** em vez de dizer "sem diferença" sobre zero invariantes (achado do
  `/code-review`).

**Achados do `/code-review` resolvidos aqui.** O `git grep` sem achado (sai com 1) derrubava o `--ref` e o
`--comparar`; o Javadoc do método se perdia acima de uma anotação em várias linhas ou de um `//`; o parêntese dentro de
uma string do argumento da anotação enganava a contagem. Cada um com teste.

**Achados do `/code-review` que ficaram.**
- Um `git show` por arquivo (uns 28 processos no `--comparar`) → descartada (a comparação inteira leva 0,25 s).
- O `falha` e o `caminhoReal` repetidos do `area-quente.mjs` → descartada (cada script de `tools/` é autocontido, como
  os outros).

**Pegadinhas.**
- O Javadoc da classe se repete em cada método que não tem o seu (o `LedgerPropertyTest` tem quatro): é o que o
  contrato pede, e o agente vê de onde veio pela marca "(Javadoc da classe)".
- A extração é por texto, não por compilação: lê o `@Property` no começo da linha (comentário e string não contam) e o
  método logo depois das anotações; o que fugir disso é erro, não silêncio.

**Pendências descobertas.** Nenhuma.
