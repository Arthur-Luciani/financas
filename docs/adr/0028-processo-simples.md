---
status: aceito
---

# ADR-0028: Processo simples: um rótulo de tipo, sem sub-issues

## Status
Aceito (2026-10-20). Substitui em parte o [ADR-0026](0026-issues-como-origem-do-trabalho.md): os itens 3
(épico com sub-issues), 4 (cabeçalhos e tabelas de status) e 6 (rótulos). Os itens 1, 2, 5 e 7 continuam.
Origem: #140.

## Contexto
O processo do ADR-0026 resolveu o backlog espalhado, mas ficou pesado para um usuário só:

- 13 rótulos próprios (6 de tipo, 6 de área e `esperando-uso`), e muita issue com 2 ou 3. O rótulo de
  área quase não filtra nada que o título não diga.
- Uma implementação grande virava épico, uma sub-issue por fase e uma pasta de plano com um arquivo por
  fase. O status de uma fase ficava em cinco lugares (a sub-issue, o checklist do épico, o cabeçalho YAML,
  a tabela do plano e o índice dos planos), e boa parte do verificador existia para mantê-los iguais. O
  #133 mostra o custo: épico, três sub-issues, plano e um ADR proposto, descartados logo depois.
- Issues que só esperavam o uso (`esperando-uso`) ou só pediam para conferir ou ensaiar algo ficavam
  abertas sem ser trabalho.

O stemma, com o mesmo dono e o mesmo jeito de trabalhar, anda bem com um rótulo de tipo por issue e
sem sub-issues.

## Decisões

### 1. Um rótulo por issue, só de tipo
`bug`, `melhoria`, `ideia` e `manutenção` (interno, sem mudar o produto: CI, docs, dependências,
processo). Sem rótulo de área, sem `plano`, sem `esperando-uso`. "Não vou fazer" e "duplicada" são o
motivo do fechamento no GitHub (*not planned*, *duplicate*), não rótulos.

### 2. Sem sub-issues
Trabalho grande é uma issue só, com as etapas num checklist no corpo. Cada etapa é um PR com `Refs #N`;
o último fecha a issue. Uma parte vira issue própria só quando dá para fazê-la sozinha ou fora de
ordem, e então entra no checklist como `- [ ] #M` (o GitHub mostra se está aberta ou fechada), sem o
vínculo formal de sub-issue.

### 3. Uma `ideia` termina numa decisão
Ela não se implementa direto: o resultado é uma decisão (às vezes um ADR) e issues `melhoria`
listadas no corpo dela, que então fecha.

### 4. Plano em arquivo só quando a issue não basta
Quando o trabalho precisa de várias sessões e de handoff entre elas: um arquivo `docs/plan/<nome>.md`,
com uma seção por etapa (escopo, critério de pronto, handoff). Sem cabeçalho YAML e sem tabela de
status: o status é o checklist da issue. Os planos de antes (reescrita, instalação, celular,
demonstração, navegação) ficam como estão, como registro.

### 5. Issue é trabalho a fazer agora
Conferir ou ensaiar faz parte do "Pronto quando" da issue que muda o comportamento, não é issue à
parte. O que só valeria "quando o uso mostrar que falta" não vira issue; se já existe, fecha como
*not planned* e volta a ser aberto quando o uso mostrar.

### 6. A issue pronta para implementar não tem nada "Em aberto"
Os templates têm a seção "Em aberto" para as decisões que são do usuário. Com item nela, a issue não
está pronta: primeiro se decide (a resposta vira comentário e o corpo é atualizado).

## Alternativas consideradas
- **Manter os rótulos de área e só tirar as sub-issues:** o rótulo de área continua sem uso real num
  repositório de um usuário; o título e a busca já dizem a área.
- **Manter as fases em arquivos separados com o verificador sincronizando:** é o custo que motivou
  este ADR.
- **Sub-issues sem plano em arquivo:** o vínculo formal não acrescenta nada a um checklist com `#M`, e
  cada fase ainda pede uma issue.

## Consequências
- Abrir e fechar trabalho grande custa uma issue, não quatro.
- O verificador perde as regras de planos, fases, tabelas e o `--corrigir`; ficam as de PR, links,
  ADRs, migrações e conflitos.
- As issues existentes foram reetiquetadas para os quatro tipos em 2026-10-20 (épico fechado virou
  `melhoria`; aberto, `ideia`; `chore` e `docs`, `manutenção`), e os rótulos que saíram foram apagados.

## Referências
- ADR-0026 (issues como origem do trabalho), `docs/plan/processo.md`.
- Issue #140.
