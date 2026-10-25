---
status: aceito
---

# ADR-0035: Heurística nova só com ADR

## Status
Aceito (2026-10-25). Origem: #258.

## Contexto
O mapa das heurísticas (#258, `docs/heuristicas.md`) achou várias regras escondidas que decidem por
adivinhação (nome que "parece" pessoa, lista fixa de marcadores de empresa, limites de dias e de valor).
Elas mudam o que a pessoa vê sem que ela saiba e envelhecem mal. Uma delas, a lista de marcadores, foi
tirada (#287) porque a fonte já diz o tipo quando sabe.

## Decisões

### 1. Heurística nova pede ADR
Código que decide por adivinhação, em vez de por um dado explícito (da fonte ou escolhido pela pessoa),
só entra com um ADR que diz por que não há dado explícito, o que a pessoa vê e como ela desfaz ou ignora.
Sugestão que a pessoa confirma e leitura que não altera nada são o caso fácil; o que age sozinho pede o
motivo mais forte.

### 2. O mapa é o registro
`docs/heuristicas.md` tem uma linha por heurística (onde está, o que decide, o que a pessoa vê, o dado
explícito que a substituiria e a decisão). Muda no mesmo PR que o código.

### 3. O verificador cobra a ligação
A classe que decide por heurística diz no Javadoc `Heurística: … (docs/heuristicas.md)`. O
`tools/verificar.mjs` reprova a classe marcada que o mapa não cita. Ele não descobre heurística sozinho:
a marca é compromisso de quem escreve e de quem revisa.

## Alternativas consideradas
- **Só a regra no CLAUDE.md:** nada garante a ligação entre o código e o mapa.
- **Anotação Java:** mais formal, mas o domínio é Java puro e o Error Prone reclama de tag desconhecida;
  o Javadoc basta.

## Consequências
- Heurística nova custa um ADR curto e uma linha no mapa.
- Os limites (`MIN_REPEATED`, `TRANSFER_DAYS`, `TOLERANCE_PERCENT` etc.) ficam sob o mesmo registro.
