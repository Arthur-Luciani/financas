# Docs do Cofre

O que está aqui e o que é vivo. O que ainda falta fazer não fica nas docs: fica nas
[issues](https://github.com/Arthur-Luciani/financas/issues) ([ADR-0026](adr/0026-issues-como-origem-do-trabalho.md)).

| Onde | O quê | Natureza |
|---|---|---|
| [dominio.md](dominio.md) | como o Cofre funciona: domínio, contas, tabelas | **vivo**: descreve o código de hoje; muda junto com ele |
| [operacao.md](operacao.md) | o Cofre instalado: instalar, atualizar, bandeja, portas, pastas, logs, ensaio | **vivo** |
| [adr/](adr/README.md) | decisões de arquitetura e o porquê, com o status atual de cada uma | registro; o status muda, o texto não se reescreve |
| [plan/](plan/README.md) | os planos (um por épico), as fases, o [processo](plan/processo.md) e o [prompt das sessões](plan/prompt-de-sessao.md) | vivo enquanto o plano está aberto; registro depois |
| [plan/reescrita/](plan/reescrita/README.md) | a reescrita R0 a R7 e a [referência do app antigo](plan/reescrita/referencia-v1.md) | registro (encerrada na v1.0.0) |
| [estudos/](estudos/redesign/README.md) | estudos que levaram a decisões (o redesenho do domínio, antes do ADR-0014) | registro |
| [prototipos/](prototipos/) | os briefs enviados ao Claude Design (projeto "Financas"); o protótipo atual está no Claude ([ADR-0027](adr/0027-navegacao-historia-e-vocabulario.md)) | registro |

Regras:
- Arquivo novo na raiz de `docs/` só se for vivo e de primeiro nível como `dominio.md`; o resto vai
  para uma das pastas acima.
- `dominio.md` e `operacao.md` só mudam quando o código muda.
- Dados reais nunca: nomes, valores e prints são anonimizados antes do commit.
