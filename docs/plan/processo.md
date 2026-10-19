# Processo

Como o trabalho anda neste repositório. As decisões estão no
[ADR-0015](../adr/0015-reescrita-lado-a-lado-testes-e-processo.md) (fases, testes, PR) e no
[ADR-0026](../adr/0026-issues-como-origem-do-trabalho.md) (issues como origem); as regras de código e
de testes, no `CLAUDE.md`.

## 1. Sempre uma issue

| | Tarefa pequena (bug, ajuste, melhoria) | Implementação grande |
|---|---|---|
| Issue | uma issue com o problema e o critério de pronto | um **épico** (rótulo `plano`) com o problema e a ideia |
| Plano | nenhum: a issue é o registro | PR `docs:` com `docs/plan/<nome>/` (README + uma fase por arquivo) e o ADR, se houver decisão |
| Fases | — | uma **sub-issue** do épico por fase |
| Branch e PR | `fix/33-conta-padrao`, PR com `Closes #33` | `feat/<plano>-<fase>`, PR com `Closes #<sub-issue>` |
| Docs | só o que o código mudou (`dominio.md`, `operacao.md`, ADR) | o plano inteiro: checklist, critério de pronto, handoff |

- Na dúvida entre pequena e grande: se precisa de mais de uma sessão, de uma decisão de arquitetura
  ou de mais de um PR, é grande.
- Mais de uma coisa num PR só quando são da mesma issue. O PR que avança parte de uma issue usa
  `Refs #N`.
- Branch com o prefixo do tipo (`feat/`, `fix/`, `docs/`, `refactor/`, `test/`, `chore/`, `perf/`);
  PR com squash merge e título em Conventional Commits, em português. CI verde antes do merge.

## 2. Rótulos

- **Tipo:** `bug`, `melhoria`, `plano` (épico), `docs`, `chore`, `ideia`.
- **Área:** `livro`, `classificação`, `fontes`, `leituras`, `front`, `instalação`.
- `esperando-uso`: só vale fazer quando o uso mostrar que falta ou quando aparecer o caso real.

## 3. Cabeçalhos dos planos e das fases

O README de cada plano e cada arquivo de fase começam com um cabeçalho YAML. Ele repete o essencial da
issue para quem lê o repositório sem o GitHub; se divergir da issue, vale a issue.

```yaml
---
fase: I3            # só nas fases
issue: 26           # o épico (no README do plano) ou a sub-issue (na fase)
status: nao-iniciada  # nao-iniciada | em-andamento | concluida | bloqueada
pr: 21              # o PR da fase, quando houver
depende: [I2]       # fases de que esta depende
---
```

Os planos e as fases de antes das issues (reescrita, I1) ficam sem `issue`; fase ou plano aberto
sem `issue` o verificador acusa. Depois de mudar um cabeçalho, `node tools/verificar.mjs --corrigir`
acerta o status e a issue nas tabelas. Os ADRs têm o próprio
cabeçalho (`status`, `substituido-por`), descrito em [`docs/adr/README.md`](../adr/README.md).

## 4. Fases

Cada arquivo de fase tem: Objetivo, Antes de começar (se houver), Escopo, Fora do escopo, Checklist,
Critério de pronto e Handoff. Toda fase termina com, **no PR da fase**:

- checklist marcado e critério de pronto verificado;
- **handoff** preenchido (feito, pendente, decisões, pegadinhas, pendências descobertas);
- cabeçalho e tabela de status do plano atualizados;
- ADR novo se alguma decisão de arquitetura mudou.

O que ficar para depois do merge vira na hora um PR `docs:` à parte. Fase grande demais para uma
sessão: parar num ponto estável, handoff parcial, continuar em sessão nova.

## 5. Pendências descobertas

Item fora do escopo descoberto no meio do trabalho não é implementado: **vira issue na hora**. No
handoff, cada item de "Pendências descobertas" termina com o destino:

- `→ #N` (com o link da issue) quando virou issue;
- `→ resolvida (onde)` quando já foi feito;
- `→ descartada (por quê)` quando não vale fazer.

Sem pendência: `- Nenhuma.`

## 6. O verificador

`tools/verificar.mjs` confere por máquina o que este arquivo pede (ADR-0026, item 7): estrutura e
ligações, nunca o conteúdo. Node puro, sem dependências; os testes estão em `tools/verificar.test.mjs`.

```bash
node tools/verificar.mjs                    # docs: cabeçalhos, seções, pendências, tabelas, ADRs, links, raiz de docs/, marcadores de conflito
node tools/verificar.mjs --corrigir         # acerta status e issue nas tabelas a partir dos cabeçalhos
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
- Os rótulos ficam em `.github/rotulos.json` (cor e descrição); o workflow `Rótulos` os cria ou
  atualiza no GitHub quando o arquivo muda na `main`.

Regra nova de estrutura entra no verificador, com teste, no mesmo PR que a cria aqui.

## 7. Sessões do Claude

Toda sessão começa com o [prompt padrão](prompt-de-sessao.md), na variante da tarefa (fase de plano
ou issue pequena): plano primeiro, implementação depois da aprovação, `/code-review` antes do PR.
