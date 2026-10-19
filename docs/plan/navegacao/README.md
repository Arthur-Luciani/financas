---
issue: 83
status: em-andamento
---

# Plano: navegação por tipos de tela, a história do Cofre e o vocabulário

Épico: [#83](https://github.com/Arthur-Luciani/financas/issues/83) (as fases são sub-issues dele).
Origem: [#82](https://github.com/Arthur-Luciani/financas/issues/82). As decisões estão no
[ADR-0027](../../adr/0027-navegacao-historia-e-vocabulario.md) (proposto).

Reorganizar a interface do Cofre para que ela conte o que o Cofre faz, sem pedir que a pessoa entenda o
modelo: três tipos de tela (Visões, Cadastros, Sistema), o Início que abre com o ciclo da história, o
vocabulário sem termos do modelo e uma tela só para o que o Cofre aprendeu. O processo e os testes são os
de sempre ([ADR-0015](../../adr/0015-reescrita-lado-a-lado-testes-e-processo.md),
[processo.md](../processo.md)), em quatro fases, cada uma numa sessão.

**Referência visual:** os artifacts **Cofre — App** (as telas) e **Cofre — Fundamentos** (tokens,
componentes e diretrizes), com os links no ADR-0027. Eles são privados; para a sessão de uma fase,
o usuário cola na conversa o que for preciso, ou a sessão os lê pelos links.

## Status

| Fase | Arquivo | Issue | Depende de | Status |
|---|---|---|---|---|
| N1 Navegação e Sistema | [N1-navegacao-e-sistema.md](N1-navegacao-e-sistema.md) | [#84](https://github.com/Arthur-Luciani/financas/issues/84) | — | ✅ |
| N2 Vocabulário e leads | [N2-vocabulario-e-leads.md](N2-vocabulario-e-leads.md) | [#85](https://github.com/Arthur-Luciani/financas/issues/85) | N1 | ⬜ |
| N3 Início com o ciclo | [N3-inicio-com-o-ciclo.md](N3-inicio-com-o-ciclo.md) | [#86](https://github.com/Arthur-Luciani/financas/issues/86) | N2 | ⬜ |
| N4 O que o Cofre aprendeu | [N4-o-que-o-cofre-aprendeu.md](N4-o-que-o-cofre-aprendeu.md) | [#87](https://github.com/Arthur-Luciani/financas/issues/87) | N2 | ⬜ |

Legenda: ⬜ não iniciada · 🟡 em andamento · ✅ concluída · ⛔ bloqueada

## Dependências

```mermaid
flowchart LR
    N1[N1 Navegação e Sistema] --> N2[N2 Vocabulário e leads]
    N2 --> N3[N3 Início com o ciclo]
    N2 --> N4[N4 O que o Cofre aprendeu]
    N1 --> M3[M3 Celular: casca e dia a dia]
```

A N1 vem primeiro porque é a mais visível e a menos arriscada, e porque a M3 do
[plano do celular](../mobile/README.md) monta as abas sobre ela. A N2 vem antes da N3 e da N4 para que as
telas novas já nasçam com o vocabulário certo. A N3 e a N4 não dependem uma da outra.

## Convenções de todas as fases

- O [prompt padrão](../prompt-de-sessao.md) vale com o caminho `docs/plan/navegacao/<FASE>.md`; a tabela de
  status a atualizar é a **deste** README e a do `docs/plan/README.md`.
- Uma branch por fase (`feat/n1-navegacao-e-sistema`), PR com squash merge, título em Conventional Commits
  com a fase entre parênteses (`feat: menu por tipos de tela e o Sistema numa página (N1)`).
- Testes (ADR-0015, item 3): Vitest nas funções puras e nos componentes com lógica; o back (só a N3) com
  testes de fluxo (`FlowTest`, SQLite dedicado).
- **Nenhum destino se perde:** toda rota que sai do menu continua funcionando, com redirecionamento para
  o lugar novo. A bandeja abre `/celular` (`installer/tray/DomusTray.cs`), e as versões instaladas
  continuam abrindo esse endereço.
- O código, o banco e a API não mudam de nome (ADR-0027, item 5): a troca é só no texto da tela.
- Conferência visual no PC: Chrome headless em 1280×800 e 412×915, antes e depois, nas rotas da fase; as
  capturas com dados reais ficam fora do repositório.
- Ao terminar uma fase, atualizar o **Cofre — Fundamentos** se um token ou componente mudou no código
  (ADR-0027, item 6), e registrar no handoff.
- Toda fase termina com: checklist marcado, critério de pronto verificado, CI verde, **handoff** preenchido
  e as tabelas atualizadas, tudo no PR da fase.
- Item fora do escopo descoberto → issue nova e o destino nas "Pendências descobertas" do handoff.

## Ao terminar o plano

- O ADR-0027 passa para `aceito`, e o ADR-0004, o ADR-0011 e o ADR-0012 ganham a nota de substituição
  em parte, na última fase.
- O `README.md` da raiz e o `docs/dominio.md` descrevem as rotas e a leitura nova.
