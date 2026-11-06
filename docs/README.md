# Docs do Cofre

O que está aqui e o que é vivo. O que ainda falta fazer não fica nas docs: fica nas
[issues](https://github.com/Arthur-Luciani/financas/issues) ([ADR-0026](adr/0026-issues-como-origem-do-trabalho.md),
[ADR-0028](adr/0028-processo-simples.md)).

| Onde | O quê | Natureza |
|---|---|---|
| [dominio.md](dominio.md) | como o Cofre funciona: domínio, contas, tabelas | **vivo**: descreve o código de hoje; muda junto com ele |
| [desenvolvimento.md](desenvolvimento.md) | montar, rodar e testar na sua máquina, a demonstração e o roteiro dela, o caminho até a release | **vivo** |
| [api.md](api.md) | as rotas da API, em uma linha cada (o contrato formal é o `contrato/openapi.json`) | **vivo**: muda quando uma rota muda |
| [heuristicas.md](heuristicas.md) | onde o código decide por adivinhação, o que a pessoa vê e a decisão de cada uma | **vivo**: muda junto com o código |
| [operacao.md](operacao.md) | o Cofre instalado: instalar, atualizar, bandeja, portas, pastas, logs, ensaio; o CI no PC; o Claude Code na nuvem | **vivo** |
| [adr/](adr/README.md) | decisões de arquitetura e o porquê, com o status atual de cada uma | registro; o status muda, o texto não se reescreve |
| [plan/](plan/README.md) | o [processo](plan/processo.md), o [prompt das sessões](plan/prompt-de-sessao.md) e os planos dos trabalhos grandes | o processo é **vivo**; cada plano, vivo enquanto a issue está aberta e registro depois |
| [plan/reescrita/](plan/reescrita/README.md) | a reescrita R0 a R7 e a [referência do app antigo](plan/reescrita/referencia-v1.md) | registro (encerrada na v1.0.0) |
| [estudos/](estudos/redesign/README.md) | estudos que levaram a decisões (o redesenho do domínio, antes do ADR-0014) | registro |
| [prototipos/](prototipos/) | os briefs enviados ao Claude Design (projeto "Financas"); o protótipo atual está no Claude ([ADR-0027](adr/0027-navegacao-historia-e-vocabulario.md)) | registro |

Regras:
- Arquivo novo na raiz de `docs/` só se for vivo e de primeiro nível como `dominio.md` (e entra no `RAIZ_DOCS` do `tools/verificar.mjs`); o resto vai
  para uma das pastas acima.
- `dominio.md` e `operacao.md` só mudam quando o código muda.
- Dados reais nunca: nomes, valores e prints são anonimizados antes do commit.
