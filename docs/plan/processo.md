# Processo

Como o trabalho anda neste repositório. As decisões estão no
[ADR-0015](../adr/0015-reescrita-lado-a-lado-testes-e-processo.md) (testes, PR), no
[ADR-0026](../adr/0026-issues-como-origem-do-trabalho.md) (issues como origem) e no
[ADR-0028](../adr/0028-processo-simples.md) (rótulos, sem sub-issues) e no
[ADR-0037](../adr/0037-fluxo-autonomo.md) (o Piloto: contrato por etapa, branch de entrega); as regras de
código e de testes, no `CLAUDE.md`.

## 1. Sempre uma issue

Todo trabalho começa numa issue; o PR a fecha (`Closes #N`) ou a cita (`Refs #N`, quando só avança
parte dela). Antes de abrir, procure se já existe: `gh issue list --state all --search "<palavras>"`.

Issue é **trabalho a fazer agora**:

- Conferir ou ensaiar algo não é issue: é parte do "Pronto quando" da issue que muda o comportamento.
- O que só valeria "quando o uso mostrar que falta" não vira issue. Se o uso mostrar, abre-se então.

Branch com o prefixo do tipo e o número (`fix/33-conta-padrao`, `feat/80-aviso-da-fonte`); prefixos:
`feat/`, `fix/`, `docs/`, `refactor/`, `test/`, `chore/`, `perf/`. A branch de entrega de um trabalho grande
no Piloto é `entrega/<N>-<nome>` (item 4), sem tipo. PR com squash merge e título em
Conventional Commits, em português. CI verde antes do merge. A sessão da nuvem recebe uma branch `ccr-…`, que o
verificador não aceita (de propósito, #318): ela cria a branch do tipo (`fix/<N>-…`) a partir da `ccr-…` e é essa que
sobe e abre o PR. Mais de uma coisa num PR só quando são da
mesma issue.

## 2. Rótulos

Toda issue tem **exatamente um** rótulo, o do tipo:

| Rótulo | Quando | Template |
|---|---|---|
| `bug` | algo que deveria funcionar e não funciona | [bug.yml](../../.github/ISSUE_TEMPLATE/bug.yml) |
| `melhoria` | recurso novo ou mudança de comportamento, com proposta clara | [melhoria.yml](../../.github/ISSUE_TEMPLATE/melhoria.yml) |
| `ideia` | vontade ainda sem forma: precisa de decisões antes de virar implementação | [ideia.yml](../../.github/ISSUE_TEMPLATE/ideia.yml) |
| `manutenção` | interno, sem mudar o produto: CI, docs, dependências, processo | [manutencao.yml](../../.github/ISSUE_TEMPLATE/manutencao.yml) |

Sem rótulo de área. "Não vou fazer" e "duplicada" são o motivo de fechamento do GitHub (*not
planned*, *duplicate*). Os rótulos ficam em `.github/rotulos.json`; o workflow `Rótulos` os cria ou
atualiza quando o arquivo muda na `main` (não apaga: rótulo que sai do arquivo se apaga à mão).

Uma `ideia` não se implementa direto: o resultado dela é uma decisão (às vezes um ADR) e issues
`melhoria`, listadas no corpo da ideia antes de fechá-la.

## 3. Escrever e ler uma issue

**Título** em português, dizendo o problema ou o resultado ("Desfazer fica bloqueado depois que a
fonte revisa um fato"). Sem prefixo de Conventional Commits: ele vai no título do PR. **Corpo** pelo
template do tipo:

- **Problema** (ou "O que acontece", no bug): o que dói hoje, do ponto de vista de quem usa. Sem dados
  reais (nomes, valores).
- **Proposta**: o comportamento e onde mexe (contextos, arquivos, ADRs). Não é o plano de implementação.
- **Cuidados**: regras do `CLAUDE.md`, ADRs afetados, migração, celular.
- **Em aberto**: decisões que são do usuário. Com item aqui, a issue **não está pronta para
  implementar**.
- **Pronto quando**: critério verificável, com os testes esperados e o que for preciso conferir à mão.
- **Etapas**: um checklist, um item por PR. A issue de um PR só fica com o item que o formulário já traz; com mais de
  um, cada item é uma etapa (item 4). É por ele que o Piloto acha a etapa da vez, e sem ele o `/piloto iniciar`
  recusa a issue.

Os formulários (`.github/ISSUE_TEMPLATE/`) trazem essas seções, e o verificador confere que eles continuam batendo com
o contrato do Piloto (item 6). Mudou uma seção aqui, mude o formulário e o `contratoDaIssue` no mesmo PR.

Antes de implementar:

1. `gh issue view <N> --comments`: o corpo **e** os comentários; um comentário pode mudar o corpo.
2. **Em aberto** com item → perguntar ao usuário antes de planejar. A resposta vira comentário, e o
   corpo é atualizado.
3. A issue é uma foto de quando foi escrita: confira se os arquivos, funções e ADRs citados ainda
   existem e se o problema ainda acontece.
4. **No plano, o reaproveitamento**: o que de `shared/` (no front; no back, o que já existe no contexto) será usado
   e o que será criado nele. Duas telas que precisam da mesma coisa a levam para `shared/` no mesmo PR, em vez de
   copiar ([ADR-0047](../adr/0047-fronteiras-do-front.md), [`front/CLAUDE.md`](../../front/CLAUDE.md)).
5. **Num bug, os outros caminhos**: procure a mesma regra em outros lugares (grep pela função, pela mensagem, pelo
   seletor) e dê no PR o destino de cada um (`→ resolvida aqui`, `→ #N`); vários bugs voltaram porque a correção
   pegou um caminho só (#475).
6. Decisão tomada durante a implementação que muda a issue → comentário nela (e ADR, se for de
   arquitetura).

## 4. Trabalho grande

Uma issue só, com as **etapas num checklist** no corpo:

```markdown
## Etapas
- [ ] Bandeja que liga e desliga a demonstração
- [ ] Instalador com o componente
- [ ] #M (dá para fazer à parte)
```

- Cada etapa é um PR com `Refs #N`; o último fecha a issue com `Closes #N`. Marque a etapa no corpo
  ao mergear.
- Uma parte vira issue própria só quando dá para fazê-la sozinha ou fora de ordem; ela entra no
  checklist como `- [ ] #M`. Sem sub-issues.
- Na dúvida se é grande: se precisa de mais de um PR ou de uma decisão de arquitetura, as etapas vão
  no corpo; se precisa também de várias sessões com handoff entre elas, ganha um plano em arquivo.

**Plano em arquivo**, só quando a issue não basta: `docs/plan/<nome>.md`, um arquivo só, citando a
issue no começo e com uma seção por etapa:

- Escopo e fora do escopo;
- Critério de pronto;
- **Handoff**, preenchido no PR da etapa: feito, pendente, decisões, pegadinhas, pendências descobertas.

Sem cabeçalho YAML e sem tabela de status: o status é o checklist da issue. O plano entra num PR
`docs:` antes da primeira etapa, com o ADR se houver decisão de arquitetura, e aparece no índice
[`README.md`](README.md). Etapa grande demais para uma sessão: parar num ponto estável, handoff
parcial, continuar em sessão nova. O que ficar para depois do merge vira na hora um PR `docs:` à parte.

Os planos de antes deste processo (reescrita, instalação, celular, demonstração, navegação) ficam como
estão, com as pastas, as fases e os cabeçalhos, como registro.

### Contrato da etapa

No Piloto (item 7, [ADR-0037](../adr/0037-fluxo-autonomo.md)) a seção de cada etapa do plano é um
**contrato**: tudo o que a sessão precisa para fazer a etapa sem perguntar nada. Escrevê-lo é o
**discovery** (a skill `piloto-discovery`), uma sessão interativa com o usuário, e o plano entra na `main` num PR `docs:` antes da
primeira etapa. O formato:

```markdown
## 3. <nome da etapa>

**Revisar:** não — <por quê, opcional>

### Objetivo
O que muda para quem usa (ou para o processo), numa frase ou duas.

### Onde mexe
Arquivos, classes e telas, conferidos no código do dia do discovery; o que não mexe, quando confunde.

### Comportamentos
O que os testes afirmam: os do domínio (TDD), os fluxos via HTTP, as specs e as jornadas.

### Decidido
As escolhas que a sessão poderia fazer de outro jeito, cada uma com o porquê.

### Parar se
As situações em que a sessão para e pergunta em vez de decidir (item 7, "Parar").

### Pronto quando
Critério verificável, com os comandos e o que conferir.

### Handoff
Vazio até o PR da etapa: feito, pendente, decisões, pegadinhas, pendências descobertas com o destino.
```

- **Onde está cada coisa**: o plano começa com a linha `Issue: [#N](…)`, que é como o `piloto.yml` acha o
  plano da issue; a seção `## k.` é o k-ésimo item do checklist "Etapas" da issue (etapa já feita antes do
  plano não precisa de seção, mas o número segue o checklist).
- **Obrigatórios**: `**Revisar:** sim` ou `não` (a primeira linha da seção), `### Parar se` e
  `### Pronto quando`. Um plano com algum `**Revisar:**` é plano de contrato, e o verificador (item 6)
  cobra os três em toda etapa dele; os planos sem o campo ficam como estão.
- **`Revisar: sim`** quando o usuário quer ver antes de entrar na entrega: migração de dados, mudança de
  comportamento que ele precisa sentir, decisão que o contrato só pôde fechar pela metade. Com `não`, o PR
  entra sozinho pelos portões (item 7).
- **Etapa de tela** não tem seção de desenho (#517): o "Decidido" descreve o desenho e cita os artboards da
  prancheta, e o "Pronto quando" pede os prints do `comprovar-pr` (item 8). O verificador aponta um `### Desenho`
  num plano de contrato.
- **O teste do contrato**: um agente faria a etapa sem perguntar nada. Se falta decisão, é do discovery.
- **Issue de uma etapa só** no Piloto não ganha plano: o contrato é o corpo da issue (item 3), com
  "Pronto quando" e nada "Em aberto". Leva também um `## Etapas` (ou `### Etapas`, como o formulário gera) com **um** item: é por ele que o vigia e a skill
  `etapa` acham a etapa da vez (o vigia exige ao menos um item). Ele confere o contrato antes de disparar
  (`contratoDaIssue`): a issue que não cumprir não entra, e o App comenta o que falta
  ([`operacao.md`](../operacao.md#o-piloto)).

### Entrega

Um trabalho grande no Piloto anda numa branch **`entrega/<N>-<nome>`**, criada da `main` pela primeira
etapa:

- Cada etapa é um PR com o prefixo do tipo (`feat/`, `fix/`…), **base na entrega** e `Refs #N`.
- O merge da etapa na entrega é do `piloto.yml`, pelos portões (item 7); o `[x]` da etapa também.
- Depois da última etapa vem o **debrief** (item 7): uma sessão compara a entrega com a `main` e publica o que mudou
  no modelo. Com o link dele (ou, sem ele, depois de 6 horas), o PR final **`entrega/<N>-<nome>` → `main`** leva
  `Closes #N`, a seção `## Debrief` com o link, o resumo dos Handoffs e o link de cada etapa, com squash. O merge na
  `main` é sempre do usuário.
- A entrega recebe a `main` por merge (nunca rebase); conflito mecânico a sessão resolve, de lógica é parada.

## 5. Pendências descobertas

O que aparece fora do escopo no meio do trabalho
([ADR-0034](../adr/0034-correcao-pequena-no-proprio-pr.md)):

- **Correção pequena entra no próprio PR**: a que cabe nele (poucas linhas, no que o PR já mexe ou ao
  lado), não pede decisão do usuário e não adianta trabalho de outra etapa planejada. Leva teste ou print
  como o resto do PR.
- **O resto vira issue na hora** e não é implementado: o que é grande, pede decisão, mexe em outra área
  ou é de outra etapa (se for trabalho a fazer agora; ver o item 1). Na dúvida se é pequeno, é issue.

No handoff ou no corpo do PR, cada pendência termina com o destino: `→ resolvida aqui`, `→ #N`,
`→ resolvida (onde)` ou `→ descartada (por quê)`.

## 6. O verificador

`tools/verificar.mjs` confere por máquina o que dá para conferir (ADR-0026, item 7): estrutura e
ligações, nunca o conteúdo. Node puro, sem dependências; os testes estão em `tools/verificar.test.mjs`.

```bash
node tools/verificar.mjs                    # raiz de docs/, marcadores de conflito, ADRs (numeração, status, índice), links internos, planos de contrato, tokens do front
node tools/verificar.mjs --base origin/main # + migração Flyway publicada não editada
node --test tools/*.test.mjs                # testes do verificador
```

- **No CI** (job `docs`): os testes, o repositório, as migrações e o PR (`Closes #N` ou `Refs #N` com
  a issue existente, título em Conventional Commits, prefixo da branch; o PR do release-please fica
  isento).
- **A entrega** (item 4): a branch `entrega/<N>-<nome>` tem prefixo válido; o PR com base `entrega/*` cita a
  issue com `Refs #N` (`Closes`, `Fixes` ou `Resolves` ali é achado, `pr/issue`, porque quem fecha é o PR final);
  o PR com head `entrega/<N>-…` para outra base leva `Closes #N`, com o mesmo `N` da branch. Sem base conhecida
  (o hook do `gh pr create` sem `--base`) essas duas regras ficam para o CI.
- **O contrato** (`plano/contrato`): todo plano na raiz de `docs/plan/` que usa `**Revisar:**` (fora de bloco de
  código; `processo.md`, `README.md` e `prompt-de-sessao.md` não são planos) tem `Issue: [#N](…)` como primeira
  linha depois do título e, em cada seção `## k.`, números crescentes, `**Revisar:** sim|não` na primeira linha
  e `### Parar se` e `### Pronto quando` com texto (o `—` sozinho conta). Offline: não pergunta ao GitHub se a
  issue está no Piloto. Os planos sem `**Revisar:**` (os antigos e o `revisao.md`) ficam como estão. A leitura
  é a função `lerContratos`, que o `tools/piloto.mjs` reaproveita.
- **Os tokens do front** (`front/tokens`, #397): nos CSS e nos `styles` dos componentes de `front/src/app` e
  `front/src/styles`, `font-size` e `border-radius` vêm dos tokens (`var(--text-*)`, `var(--radius*)`), nunca em
  `px`, `rem` ou `em`; a escala mora em `styles/tokens.css`. Passam `0`, porcentagem e o tamanho fluido (`min()`,
  `max()`, `clamp()`, `calc()`).
- **Os formulários de issue** (`issue/formulario`, #525): cada formulário de `.github/ISSUE_TEMPLATE/` tem um rótulo
  só, que é um tipo e está no `.github/rotulos.json`; os de `bug`, `melhoria` e `manutenção` têm "Em aberto"
  obrigatório com o padrão "Nada.", "Pronto quando" obrigatório e "Etapas" obrigatório com um item no padrão. Os
  tipos ficam definidos uma vez (`TIPOS_DE_ISSUE` no verificador, que o `tools/piloto.mjs` importa), e um teste do
  `tools/piloto.test.mjs` monta o corpo que cada formulário gera e o passa pelo `contratoDaIssue`.
- **O catálogo do front** (`front/catalogo`, #475): todo componente de `front/src/app/shared/ui/` (o `selector:
  'app-…'`) aparece no `components-page.html` (`/componentes`), o mapa que quem escreve uma tela consulta.
- **No Claude Code** (`.claude/settings.json`): um hook roda o verificador antes de `git push` e antes
  de abrir um PR (pela ferramenta do GitHub ou pelo `gh pr create` no Bash), e o que ele achar chega ao
  Claude como contexto. No `gh pr create`, o título, o corpo e a branch saem da própria linha de comando;
  o que não dá para ler nela (`--body-file -`, `--fill`, título por variável) fica para o CI.
- **Bloqueia** (#46): o CI reprova o PR e o hook nega o push ou o PR enquanto houver achado. O
  `--avisar` (relata, mas sai com 0) fica só para rodar à mão.

Regra nova de estrutura entra no verificador, com teste, no mesmo PR que a cria aqui.

## 7. Sessões do Claude

**À mão**: a sessão começa com o [prompt padrão](prompt-de-sessao.md) (`/curta <N>`): plano primeiro, implementação
depois da aprovação, `/code-review` antes do PR. Além dos defeitos, a revisão pergunta: **o PR duplica algo de
`shared/` ou de outra tela?** (e, num bug, a mesma regra ficou em outro caminho?). O que duplica se corrige no PR,
levando a peça para `shared/`. Ao editar um arquivo de `front/src`, o hook `PostToolUse` (`tools/lint-ao-editar.mjs`) roda o ESLint nele e devolve o erro à sessão na hora.

**O Piloto** ([ADR-0037](../adr/0037-fluxo-autonomo.md) e [ADR-0049](../adr/0049-piloto-legivel.md)): a issue
em que o usuário comenta **`/piloto iniciar`** anda sozinha, uma etapa por sessão nova na nuvem, pelo contrato do
plano (item 4). O usuário entra em três momentos: o **discovery** (o contrato), o **destravar** (quando a sessão para)
e a **revisão da entrega** (o PR final para a `main`).

- **O estado** de cada issue fica em `estado/<N>.json` na branch `piloto`, e só o workflow escreve nele: o estado
  (`discovery`, `aguardando_plano`, `disparada`, `executando`, `parada`, `em_revisao`, `debrief`, `entrega_aberta`, `pausada`,
  `concluida`), a etapa, desde quando, o PR, a pergunta em aberto, a resposta, os artefatos do simulator e o histórico
  das transições. A tabela de transições
  está no [plano](piloto-legivel.md), com as linhas que o [plano da #537](piloto-ensina.md) soma (o `discovery`, os
  artefatos, a prova e o `debrief`), e no `tools/piloto.test.mjs`.
- **A orquestração** é o workflow `piloto.yml`, sem LLM: cada evento (comando, evento da sessão, CI, merge, relógio)
  passa pela `transicao` e vira efeitos. No merge de uma etapa na entrega, marca o `[x]` e dispara a próxima sessão
  pelo gatilho de API da tarefa agendada "etapa"; na última, pede a sessão do debrief, e o link dela (ou o prazo de 6
  horas, sem nova tentativa) abre o PR final. O **vigia** é o relógio: de hora em
  hora (e no merge de um plano), redispara a sessão que não deu sinal e a do PR de etapa parado por motivo dela; na
  terceira tentativa, para com uma pergunta do próprio Piloto. O `iniciar` confere o contrato da issue (item 4); a que
  falhar não entra, com um comentário do que falta.
- **A sessão** segue a skill `etapa`: lê o estado, pega a primeira etapa sem `[x]`, faz o merge da `main` na entrega,
  implementa em TDD, roda os testes e o `/code-review`, chama o `conferir-contrato` e abre o PR com o Handoff. Ela
  **não comenta na issue**: avisa o workflow por `repository_dispatch` (`comecei`, `parei` com a pergunta, `pr`).
- **Os subagentes** (`.claude/agents/`) dão o parecer sem o viés de quem implementou: o `conferir-contrato` compara o
  diff com o contrato e comenta no PR com o marcador `<!-- conferir-contrato: aprovado sha=<sha> -->` (ou
  `reprovado`). Não há subagente que confira desenho (veja "Estado").
- **Os portões** do merge automático na entrega: CI verde no SHA atual, parecer `aprovado` para esse SHA e
  `Revisar: não`. Com `Revisar: sim`, o PR espera o merge do usuário (o App o marca na issue, uma vez por PR), e o
  fluxo segue dali.
- **Na issue, quem fala é o GitHub App do Piloto**: um **painel** editado no lugar (estado, etapa k de n, há quanto
  tempo, a sessão, a entrega e uma tabela das etapas com o PR de cada uma), a **parada** num formato fixo (a pergunta,
  as opções com a recomendada, a resposta pronta e o já feito num `<details>`), a recusa do contrato e o aviso de
  entrega pronta. O painel tem a seção **Artefatos** (o link de cada mapa, prova e debrief, que já nasce no
  discovery, antes do `/piloto iniciar`). O App comenta o **resultado de cada prova** (montado a partir dos campos que a
  sessão manda no evento `prova`) e abre uma **`ideia`** para cada resposta "o sistema está estranho". O App também
  abre o PR final, que assim roda o CI.
- **Os comandos**, só do dono do repositório, na primeira linha de um comentário na issue: `/piloto iniciar`,
  `/seguir <decisão>` (destrava; o texto vai para a sessão seguinte como a decisão, e `/seguir` sozinho segue a
  recomendada), `/piloto pausar`, `/piloto status` e `/piloto prova` (pede a sessão que lê as respostas da prova do
  debrief, com a entrega aberta ou concluída). O App reage com 👀 ao que entendeu e com 😕 ao que a tabela
  recusa. **Destravar** é uma ação só: o `/seguir`.
- **O simulator** ([ADR-0051](../adr/0051-entender-antes-de-decidir.md)): a skill `piloto-simulator` gera o mapa de uma
  área (`map <área>`, tirado do código de hoje, com `arquivo:linha`) e a prova de previsão (`quiz <área>`) num caderno
  publicado como artifact privado, com as respostas guardadas nele; o visual é fixo e o texto cai na pauta
  (`tools/caderno.mjs`, [`operacao.md`](../operacao.md#o-piloto)). A sessão avisa o Piloto por evento: o `artefato`
  ao publicar (numa issue sem estado, ele cria o estado `discovery` e o painel) e a `prova` depois de ler as
  respostas.
- **O debrief** ([ADR-0051](../adr/0051-entender-antes-de-decidir.md), item 7): no estado `debrief`, a mesma tarefa
  "etapa" roda o `piloto-simulator debrief <N>` (o que mudou no modelo, as palavras, um caso, o tour de leitura com os
  prints dos PRs de etapa e a prova sobre o modelo novo) e manda o `artefato` com `tipo: debrief`, sem `comecei`. A
  falha do debrief não trava a entrega: o PR final abre sem o link, e o link que chega depois entra nele.
- **A prova depois de um bug**: o `/curta` oferece a prova da área (`piloto-simulator quiz <área>`, evento `prova` com
  `origem: bug`) quando o bug cita uma issue ou PR fechado nos 14 dias anteriores. É oferta, não trava.
- **O discovery** ([ADR-0051](../adr/0051-entender-antes-de-decidir.md)): a skill `piloto-discovery` (era o
  `preparar`; uso `/piloto-discovery <N>`) lê a issue, **entende** a área antes de decidir (o `node
  tools/area-quente.mjs` conta as issues e os bugs por área nos últimos 30 dias e sugere a quente; o usuário decide se
  ela é; na quente, o mapa, a reexplicação com as palavras dele e a prova são obrigatórios antes do "Em aberto", fora
  dela são oferecidos), resolve o "Em aberto", fatia as etapas por conceito (avisando das issues abertas no mesmo
  conceito) e escreve o plano. A `ideia` passa pelo discovery e termina em ADR e issues, sem contrato.
- **As invariantes** ([ADR-0051](../adr/0051-entender-antes-de-decidir.md), item 4): `node tools/invariantes.mjs <área>`
  lista os `@Property` do jqwik da área (nome em palavras, Javadoc, `arquivo:linha`), gerados na hora; a `etapa` os lê
  antes de implementar, e o `conferir-contrato` reprova a invariante que some (`--comparar <base> <sha>`) sem o contrato citar.
- **Issue pequena** (uma etapa) passa pelo mesmo fluxo, sem plano e sem entrega: o PR vai direto para a
  `main`, e o merge é do usuário.

O milestone **Piloto** saiu com a #514 (era por ele que a issue entrava e era destravada); o usuário o fecha à mão
depois do merge do PR final dela. Detalhes de operação (segredos, o App, os eventos, ler o log) em
[`operacao.md`](../operacao.md#o-piloto).

**Estado** ([#299](https://github.com/Arthur-Luciani/financas/issues/299), [plano](fluxo-autonomo.md)): o formato do
contrato, o verificador (item 6), este texto, o `piloto.yml` (a orquestração, em
[`docs/operacao.md`](../operacao.md#o-piloto)), o subagente `conferir-contrato` (`.claude/agents/`) e as skills
`piloto-discovery` (era o `preparar`) e `etapa` (`.claude/skills/`) existem; a skill `madrugada` saiu e o milestone Madrugada foi fechado. A
configuração fora do repositório (tarefa agendada "etapa" com o gatilho de API e os segredos; o milestone **Piloto** da época saiu com a #514)
está feita, e o ensaio na #293 andou o fluxo do preparar ao PR final (Handoff da etapa 7 do plano). O backlog foi revisto:
issue grande sem plano espera o discovery, e ideia não entra no Piloto. O `conferir-desenho` (etapa 8) **não foi criado**:
a captura da prancheta funciona, mas a comparação automática pede um roteiro por estado e dá mais ruído que valor (Handoff
da etapa 8). Por isso o contrato não tem seção de desenho (#517): na etapa de tela, o "Decidido" descreve o desenho e
cita os artboards da prancheta, o PR leva prints do `comprovar-pr`, e o usuário compara com a prancheta no PR final
(como a #295, [ADR-0038](../adr/0038-card-de-regra.md)).
A tarefa agendada da madrugada está desativada, não apagada, e aponta para uma skill que não existe mais: apague-a no
claude.ai quando quiser.

## 8. Comprovar um PR com a demonstração

PR que muda o que se vê (tela, texto, layout, fluxo) leva **prints, ou um GIF para um fluxo**, tirados da
[demonstração](../operacao.md) do jar da branch e comentados no PR. O mesmo roteiro vale em Windows, Linux e
sessão remota, porque o script é Node (`tools/comprovar-pr.mjs`, issue #164) e a captura é Playwright
headless.

```bash
npm ci --prefix tools && npx --prefix tools playwright install chromium   # uma vez
node tools/comprovar-pr.mjs checar                  # o que falta no ambiente
node tools/comprovar-pr.mjs tudo <PR> roteiro.mjs   # monta o jar, sobe a demo, captura, publica, encerra
```

Ou por etapas: `subir` (monta o jar com `mvn package -DskipTests`, que inclui o front, e sobe a demo na
7321 e só devolve com a demo semeada; `--jar` ou `--sem-build` usam um jar pronto), `capturar <roteiro>`,
`publicar <PR>` e `encerrar`.

- **Roteiro**: um módulo ES com `export default async ({ page, base, foto, gif }) => {}`. `foto(nome, legenda)`
  salva um PNG; `gif(nome, legenda)` devolve `{ quadro(), gravar(fn), fim() }`: `quadro()` tira um quadro (passo
  a passo, 700 ms cada) e `gravar(async () => { ...ações... }, { fps: 6 })` filma as ações em FPS fixo (padrão 6, até
  90 quadros), com o tempo real de cada quadro, para mostrar o movimento. Cerca de 70 KB por quadro. Antes de cada
  imagem o script espera a rede quieta e o esqueleto de carregamento sumir. Viewport de 1440×900;
  `--celular` usa 390×844 (PR de celular). O roteiro **vive com o PR** (fora do repositório, ou colado no
  comentário); `tools/fumaca-comprovar.mjs` é só a fumaça do CI.
- **Legenda**: uma linha por imagem, dizendo o que ela prova. "Antes" só quando a comparação ajuda.
- **Dados**: só os da demonstração, nunca os do Cofre real. O script recusa capturar de uma porta cujo
  `/api/health` não diga `demo: true`, e a demo sobe com o mesmo isolamento do `deploy/demo.ps1` (o teste
  confere que as listas de argumentos não divergem). Rede de fora é bloqueada na captura.
- **A demonstração é do desenvolvimento**: se o print que o "Pronto quando" pede não aparece nos dados dela, a etapa
  **muda o cadastro da demonstração** (`DemoCatalog`, `DemoLife`: favorecidos, regras, transações fictícias) no
  próprio PR, sem pedir licença, e conserta o que isso quebrar (testes da demo, jornadas `tools/e2e/`, contagens).
  Parar por isso não cabe; só cabe se a mudança exigir decisão de arquitetura ou tocar `deploy/` ou `installer/`.
- **Onde ficam as imagens**: na branch `pr-assets`, pasta `<nº do PR>/`, publicada por um worktree
  temporário (a branch atual não é tocada); o comentário as referencia pelo commit que as publicou,
  `https://github.com/<repo>/blob/<commit>/<nº>/<arquivo>?raw=true`, que renderiza para quem tem acesso ao
  repositório privado. A branch é só de anexos. Ao mergear ou fechar o PR, o workflow `Anexos do PR` apaga a
  pasta dele da ponta da branch (`limpar <PR>` faz o mesmo à mão); o commit da publicação continua no
  histórico, e o link do comentário, valendo (#179).
- **PR que não aparece na demo** (back puro, ou um caso que a demo não tem): diga isso no corpo do PR em vez
  de ter print.
- **Vídeo**: o GIF cobre fluxos curtos; fluxo longo se corta em GIFs curtos. MP4 inline só arrastando o arquivo
  para a caixa de comentário do GitHub (a branch não toca vídeo em repositório privado): exceção manual.
- **Ambiente remoto**: precisa de JDK 25, Maven, Node 20+, `gh` autenticado com escrita no repositório
  (ou `GH_TOKEN`) e o Chromium do Playwright; `checar` lista o que falta e o comando que corrige.
- **Alternativa no PC**: com o Chrome conectado (Claude in Chrome), dá para tirar os prints à mão; as etapas
  `subir`, `publicar` e `encerrar` valem do mesmo jeito.
- **Testes**: `node --test tools/*.test.mjs` (Git, GitHub e Maven são dublês) e o job `comprovar-pr` do CI, que
  roda a fumaça em Linux quando o script ou a demonstração mudam.

## 9. Jornadas ponta a ponta

O que costura o front ao back (o contrato, que o `contrato/openapi.json` gerado do back e o `schema.d.ts` do front já
conferem pelo tipo, ADR-0032, e as telas sem spec) é conferido por jornadas do Playwright sobre a mesma demonstração do item 8 (issue #174). Cada jornada
**compara a tela com a API**, nunca com valor fixo (a demonstração é datada em relação a hoje), e cada arquivo
`tools/e2e/*.e2e.mjs` é um assunto: Revisar (classificar e desfazer), regra (criar e a prévia), Mês, Contas,
padronizar nomes, busca em Transações e acessibilidade (`@axe-core/playwright`, só *serious* e *critical*).

```bash
npm ci --prefix tools && npx --prefix tools playwright install chromium   # uma vez
node tools/e2e/rodar.mjs                         # monta o jar, sobe a demo, roda tudo, encerra
node tools/e2e/rodar.mjs --sem-build --saida /tmp/falhas tools/e2e/mes.e2e.mjs   # um arquivo, jar pronto, prints das falhas
```

- **Jornada nova**: um `*.e2e.mjs` com `jornadas()` de `tools/e2e/suporte.mjs` (`abrir`, `api`, `brl`, `texto`);
  seletores por papel, rótulo ou as classes que a tela já tem. Quem muda estado desfaz no fim (a demo é uma só,
  e os arquivos rodam um por vez, em ordem alfabética).
- **No CI** o job `e2e` roda quando `back/`, `front/` ou `tools/e2e/` mudam, com o jar que o `build` montou;
  reprova o PR se uma jornada quebra e guarda os prints da falha (`e2e-falhas`, 7 dias).
- **Regra do axe que o Cofre não cumpre** só sai da jornada com uma issue citada em `acessibilidade.e2e.mjs`
  (`DESLIGADAS_EM_TODAS`, `DESLIGADAS_POR_TELA`); ao corrigir, a linha sai.
- **Testes dos helpers**: `node --test tools/*.test.mjs` (`tools/e2e.test.mjs`); as jornadas em si não entram aí.
