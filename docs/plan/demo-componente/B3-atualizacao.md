---
fase: B3
issue: 136
status: nao-iniciada
depende: [B2]
---

# B3 — Atualização que preserva o componente

## Objetivo
Quem tem o sabor dev e atualiza pelo app (ADR-0025, item 8) continua com a demonstração depois da atualização,
mesmo a release sendo a normal. Decisões no [ADR-0028](../../adr/0028-demonstracao-como-componente.md).

## Escopo
- A tarefa `Atualizar` (e a volta automática na falha) lê os `componentes` do `install.json` e chama o instalador
  da release com o mesmo `/COMPONENTS`; um componente que a release nova não conhece é dispensado com um aviso no
  `resultado.json`, nunca falha a atualização.
- O motor mantém o registro e os atalhos do componente na troca de versão; a volta para a versão anterior (`versoes\`)
  traz também o componente que ela tinha.
- Teste de Pester da atualização e da volta com e sem o componente; ensaio paralelo atualizando de um normal para um
  normal e de um dev para um normal.

## Fora do escopo
Mudar o canal de releases ou publicar um instalador dev.

## Checklist
- [ ] Atualização repassa os componentes (Pester)
- [ ] Volta automática preserva o componente (Pester + `/SIMULATEFAILURE` no ensaio)
- [ ] Docs (`docs/operacao.md`) e ADR-0025
- [ ] handoff e tabela de status do plano

## Critério de pronto
- `Invoke-Pester deploy/tests`, `mvn clean install` e `node tools/verificar.mjs` verdes.
- Ensaio paralelo: dev → release normal mantém a demo (atalho, item da bandeja, 7321); normal → normal não ganha
  demo; `/SIMULATEFAILURE` volta com o componente.
- CI verde; PR mergeado por squash.

## Handoff

**Feito**
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Revisão (/code-review)**
- 

**Pendências descobertas**
-
