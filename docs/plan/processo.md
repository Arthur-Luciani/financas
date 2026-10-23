# Processo

Como o trabalho anda neste repositório. As decisões estão no
[ADR-0015](../adr/0015-reescrita-lado-a-lado-testes-e-processo.md) (testes, PR), no
[ADR-0026](../adr/0026-issues-como-origem-do-trabalho.md) (issues como origem) e no
[ADR-0028](../adr/0028-processo-simples.md) (rótulos, sem sub-issues); as regras de código e de testes,
no `CLAUDE.md`.

## 1. Sempre uma issue

Todo trabalho começa numa issue; o PR a fecha (`Closes #N`) ou a cita (`Refs #N`, quando só avança
parte dela). Antes de abrir, procure se já existe: `gh issue list --state all --search "<palavras>"`.

Issue é **trabalho a fazer agora**:

- Conferir ou ensaiar algo não é issue: é parte do "Pronto quando" da issue que muda o comportamento.
- O que só valeria "quando o uso mostrar que falta" não vira issue. Se o uso mostrar, abre-se então.

Branch com o prefixo do tipo e o número (`fix/33-conta-padrao`, `feat/80-aviso-da-fonte`); prefixos:
`feat/`, `fix/`, `docs/`, `refactor/`, `test/`, `chore/`, `perf/`. PR com squash merge e título em
Conventional Commits, em português. CI verde antes do merge. Mais de uma coisa num PR só quando são da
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

Antes de implementar:

1. `gh issue view <N> --comments`: o corpo **e** os comentários; um comentário pode mudar o corpo.
2. **Em aberto** com item → perguntar ao usuário antes de planejar. A resposta vira comentário, e o
   corpo é atualizado.
3. A issue é uma foto de quando foi escrita: confira se os arquivos, funções e ADRs citados ainda
   existem e se o problema ainda acontece.
4. Decisão tomada durante a implementação que muda a issue → comentário nela (e ADR, se for de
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
node tools/verificar.mjs                    # raiz de docs/, marcadores de conflito, ADRs (numeração, status, índice), links internos
node tools/verificar.mjs --base origin/main # + migração Flyway publicada não editada
node --test tools/*.test.mjs                # testes do verificador
```

- **No CI** (job `docs`): os testes, o repositório, as migrações e o PR (`Closes #N` ou `Refs #N` com
  a issue existente, título em Conventional Commits, prefixo da branch; o PR do release-please fica
  isento).
- **No Claude Code** (`.claude/settings.json`): um hook roda o verificador antes de `git push` e antes
  de abrir um PR (pela ferramenta do GitHub ou pelo `gh pr create` no Bash), e o que ele achar chega ao
  Claude como contexto. No `gh pr create`, o título, o corpo e a branch saem da própria linha de comando;
  o que não dá para ler nela (`--body-file -`, `--fill`, título por variável) fica para o CI.
- **Bloqueia** (#46): o CI reprova o PR e o hook nega o push ou o PR enquanto houver achado. O
  `--avisar` (relata, mas sai com 0) fica só para rodar à mão.

Regra nova de estrutura entra no verificador, com teste, no mesmo PR que a cria aqui.

## 7. Sessões do Claude

Toda sessão começa com o [prompt padrão](prompt-de-sessao.md): plano primeiro, implementação depois da
aprovação, `/code-review` antes do PR.

**Madrugada** ([ADR-0031](../adr/0031-agente-da-madrugada.md)): a issue posta no milestone **Madrugada**
é feita por um agente na nuvem, em uma rodada por noite, uma issue por rodada. Ele abre o PR em rascunho e tira a issue do
milestone; o merge é do usuário. Só entra `bug`, `melhoria` ou `manutenção` sem nada "Em aberto", com
"Pronto quando" claro e sem mexer em `deploy/` nem em `installer/`. Issue que não serve volta com um
comentário dizendo o que falta, fora do milestone.

- **O passo a passo** é a skill [`madrugada`](../../.claude/skills/madrugada/SKILL.md): mudar o que o agente
  faz é um PR nela, não uma edição na rotina.
- **A rotina** é uma tarefa agendada do Claude Code na nuvem que dispara às 1h50 de Brasília
  (`CRON_TZ=America/Sao_Paulo 50 1 * * *`, fora do minuto 0, em que os agendamentos atrasam). Cada
  disparo abre uma sessão nova no ambiente preparado pela #213 ([O Claude Code na
  nuvem](../operacao.md#o-claude-code-na-nuvem)) e faz uma issue; a reserva da skill impede que duas rodadas
  peguem a mesma.
  O prompt dela só manda seguir a skill e autoriza o que a skill faz no GitHub:

  > Siga a skill `madrugada` (`.claude/skills/madrugada/SKILL.md`) do repositório arthur-luciani/financas.
  > Você está autorizado a fazer o que ela pede no GitHub sem perguntar: criar e enviar a branch com o prefixo
  > do tipo e o número da issue, abrir o PR em rascunho, comentar nas issues e no PR, tirar issues do
  > milestone Madrugada, reservar a issue com o comentário da skill, criar issues novas sem milestone e apagar a
  > branch que você mesmo enviou se o PR não abrir. Nunca faça merge, nunca envie para a `main` e não reabra nada.

- **Criar a tarefa** pela tela de tarefas agendadas do claude.ai, com o repositório `arthur-luciani/financas`
  anexado. Criada por uma sessão (a ferramenta de agendamento), ela nasce sem repositório e a rodada termina
  sem conseguir clonar (#214).
- **Disparar à mão** (para testar uma mudança na skill depois do merge): pela lista de tarefas agendadas do
  Claude Code, "Executar agora", com uma issue pequena no milestone.
- **O PR da rodada** traz o resultado do `/code-review` e uma seção `## Handoff` (feito, pendente,
  decisões que o agente tomou sozinho, pegadinhas), para a revisão começar por ali.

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
`tools/e2e/*.e2e.mjs` é um assunto: Revisar (classificar e desfazer), regra (criar e a prévia), Mês, Início,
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
