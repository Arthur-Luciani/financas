# Estado do Piloto

Esta branch guarda só o estado de cada issue do Piloto, em `estado/<N>.json`, e não tem histórico em comum com a
`main`. Quem escreve é o workflow `piloto.yml`, pelo `tools/piloto.mjs` (ADR-0049); cada commit é uma
transição, e o `git log` é o histórico. Não edite à mão.
