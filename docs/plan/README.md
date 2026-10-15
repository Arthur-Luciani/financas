# Plano: Cofre v1 (livro em partida dobrada)

Reescrita lado a lado do domínio ([ADR-0014](../adr/0014-livro-em-partida-dobrada.md)) com o
processo e a estratégia de testes do [ADR-0015](../adr/0015-reescrita-lado-a-lado-testes-e-processo.md).
Cada fase é executada numa **sessão nova** do Claude Code com o [prompt padrão](prompt-de-sessao.md).

## Status

| Fase | Arquivo | Depende de | Status |
|---|---|---|---|
| R0 Fundação | [R0-fundacao.md](R0-fundacao.md) | — | ✅ |
| R1 Livro: domínio | [R1-livro-dominio.md](R1-livro-dominio.md) | R0 | ✅ |
| R2 Livro: persistência, API e histórico | [R2-livro-persistencia-historico.md](R2-livro-persistencia-historico.md) | R1 | ✅ |
| R3 Classificação | [R3-classificacao.md](R3-classificacao.md) | R2 | ✅ |
| R4 Fontes: Pluggy | [R4-fontes-pluggy.md](R4-fontes-pluggy.md) | R2 | ✅ |
| R5 Leituras | [R5-leituras.md](R5-leituras.md) | R3, R4 | ✅ |
| R6 Front | [R6-front.md](R6-front.md) | R5 | ✅ |
| R7 Corte (v1.0.0) | [R7-corte.md](R7-corte.md) | R6 | ✅ |

Legenda: ⬜ não iniciada · 🟡 em andamento · ✅ concluída · ⛔ bloqueada

## Depois da reescrita

| Plano | Arquivo | Status |
|---|---|---|
| O Cofre instalado: serviço, instalador, bandeja e atualização pelo app (ADR-0025, padrão Domus) | [instalacao/README.md](instalacao/README.md) | 🟡 I1 ✅, I2 🟡 (falta o ensaio), I3 ⬜ |

## Dependências

```mermaid
flowchart LR
    R0[R0 Fundação] --> R1[R1 Livro: domínio] --> R2[R2 Livro: persistência e histórico]
    R2 --> R3[R3 Classificação]
    R2 --> R4[R4 Fontes: Pluggy]
    R3 --> R5[R5 Leituras]
    R4 --> R5
    R5 --> R6[R6 Front] --> R7[R7 Corte v1.0.0]
```

Depois da R2, **R3 e R4 podem rodar em paralelo** em sessões separadas, cada uma no seu git
worktree. O contrato entre elas é o Livro (R2): a R4 cria transações com a contrapartida em
"A classificar"; a R3 classifica qualquer transação nessa situação.

## Convenções de todas as fases

- Uma branch por fase (`feat/r1-livro-dominio`), PR com squash merge, título em Conventional
  Commits com a fase entre parênteses (`feat: livro em partida dobrada, domínio (R1)`).
- **Domínio em TDD**; fluxos com teste de integração via HTTP e SQLite dedicado (ADR-0015).
- Toda fase termina com: checklist marcado, critério de pronto verificado, CI verde, PR
  mergeado, **handoff** preenchido e esta tabela atualizada (tudo no PR da fase).
- Item fora do escopo descoberto durante a fase → "Pendências descobertas" do handoff (ou no
  arquivo da fase futura certa), não implementar.
- Fase grande demais para uma sessão → parar num ponto estável, handoff parcial, continuar em
  sessão nova.
- O app atual (v0) não é tocado, salvo correção de algo quebrado em uso.

## Riscos acompanhados

| Risco | Onde é tratado |
|---|---|
| Escrita que deixa transação desequilibrada | R1 (domínio recusa) + propriedades jqwik em R1–R4 |
| Categorias como contas quebrarem regras, resolução e revisão | R3 (portar com os testes do v0 como referência de comportamento) |
| Pendente que muda de id/valor no Pluggy perder a classificação | R4 (conciliação) |
| Credenciais e conector do Pluggy para uso pessoal | R4, primeiro item (verificar antes de tudo) |
| Sincronização sem webhook (app local, sem URL pública) | R4 (sincronizar sob demanda e na subida; webhook fica para o servidor caseiro) |
| Dois apps no mesmo jar até o corte | R0 (varreduras de pacote separadas, ArchUnit) e R7 |
| Minutos do GitHub Actions no repositório privado | R0 (cache do Maven e do Node) |
