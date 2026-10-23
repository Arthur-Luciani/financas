---
status: substituido-em-parte
substituido-por: [28, 34]
---

# ADR-0026: Issues como origem do trabalho, planos como detalhe

## Status
Aceito (2026-10-15); substituído em parte pelo [ADR-0028](0028-processo-simples.md) em 2026-10-20
(itens 3, 4 e 6: sem sub-issues, sem cabeçalhos de status, só rótulos de tipo) e pelo
[ADR-0034](0034-correcao-pequena-no-proprio-pr.md) em 2026-10-23 (item 5: a correção pequena achada no
caminho entra no próprio PR). Completa o ADR-0015,
item 5 (processo): fases, handoff e PR por fase continuam; o que muda é de onde o trabalho nasce e onde
fica o que ainda falta. Origem: #45.

## Contexto
Depois da v1.0.0 o trabalho deixou de ser uma sequência única de fases. Há três planos novos
(instalação, celular, demonstração), correções pequenas e ideias, e o que falta fazer ficava em quatro
lugares: as "Pendências descobertas" de cada handoff (umas 30 linhas espalhadas por R1 a R7, I1 e I2),
as tabelas de status, comentários soltos nos planos ("a M4 pode esperar") e notas como "o PR #20 fica
segurado". Para saber o que estava aberto era preciso ler todos os handoffs, e parte do que estava lá
já tinha sido resolvido sem que ninguém marcasse. O `docs/plan/README.md` tinha parado na reescrita.
Correção pequena não tinha processo: só existia o de fase grande.

## Decisões

### 1. Todo trabalho começa numa issue
Bug, ajuste, melhoria, plano grande ou ideia: primeiro a issue no GitHub, depois a branch. O PR fecha
a issue (`Closes #N`) ou a cita (`Refs #N`) quando só avança parte dela.

### 2. Tarefa pequena se resolve na própria issue
A issue é o registro: o problema, o critério de pronto e a discussão. Não há arquivo em `docs/plan/`.
As docs só mudam no que o código mudou (`docs/dominio.md`, `docs/operacao.md`, um ADR se a decisão for
de arquitetura).

### 3. Implementação grande vira épico com plano
- Uma issue com o rótulo `plano` (o épico) descreve o problema e a ideia.
- Um PR `docs:` cria o plano em `docs/plan/<nome>/`, com o cabeçalho `issue: <épico>` no README, e o
  ADR quando houver decisão de arquitetura.
- Cada fase é uma **sub-issue** do épico, com o cabeçalho `issue: <sub-issue>` no arquivo da fase.
- O PR da fase fecha a sub-issue e segue o processo do ADR-0015 (checklist, critério de pronto,
  handoff, tudo no PR da fase). O épico fecha quando o plano termina.

### 4. O estado oficial é o da issue
Os arquivos de plano e de fase repetem o essencial num cabeçalho YAML (`issue`, `status`, `depende`),
para quem lê o repositório sem acesso ao GitHub (as sessões do Claude, por exemplo), e as tabelas de
status apontam para as issues. Se divergirem, vale a issue, e o arquivo é corrigido.

### 5. Pendência descoberta vira issue na hora
O handoff continua contando a história, mas cada item de "Pendências descobertas" termina com o
destino: `→ #N` (virou issue), `→ resolvida (onde)` ou `→ descartada (por quê)`. Texto solto sem
destino não fica.

### 6. Rótulos poucos
- Tipo: `bug`, `melhoria`, `plano`, `docs`, `chore`, `ideia`.
- Área: `livro`, `classificação`, `fontes`, `leituras`, `front`, `instalação`.
- `esperando-uso`: só vale fazer quando o uso mostrar que falta (ou quando aparecer o caso real).

Sem milestones nem Projects: para um usuário só, rótulos e sub-issues bastam.

### 7. O que der para conferir por máquina, confere-se por máquina
As regras de estrutura deste ADR (cabeçalhos, destino das pendências, `Closes #N`, links internos)
vão para um verificador determinístico no CI e num hook do Claude Code (#46). Regra só escrita no
`CLAUDE.md` é lembrete; checagem é garantia.

## Alternativas consideradas
- **Continuar só com as docs:** é o que deixou o backlog espalhado.
- **Só issues, sem `docs/plan/`:** perde o que os planos têm de melhor (escopo, critério de pronto e
  handoff versionados junto com o código, legíveis pelas sessões do Claude).
- **GitHub Projects (quadro):** mais uma tela para manter, sem ganho para um usuário só.
- **Spec Kit (GitHub):** o mesmo espírito de especificação → plano → tarefas, mas com etapas rígidas
  e uma CLI em Python a mais; o processo daqui já cobre isso.

## Consequências
- O backlog fica num lugar só (as issues abertas), com o rótulo dizendo o tipo e a área.
- Cada PR diz de onde veio; cada plano, de que issue nasceu.
- Um passo a mais em tarefa pequena (abrir a issue), em troca do registro.
- Os handoffs antigos (R1 a R7, I1, I2) foram anotados com o destino de cada pendência na triagem de
  2026-10-15 (issues #22 a #47).

## Referências
- ADR-0015 (processo da reescrita), `docs/plan/processo.md` (as convenções do dia a dia).
- Issues #45 (esta reorganização) e #46 (o verificador).
