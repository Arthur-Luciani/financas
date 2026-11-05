---
status: substituido
substituido-por: [45]
---

# ADR-0043: Trabalho em segundo plano acordado por evento

## Status
Substituído pelo [ADR-0045](0045-eventos-de-dominio.md) (eventos de domínio com dados no lugar do aviso "lote gravado"). Foi aceito em 2026-11-01. Decidido com o usuário na ideia da [#406](https://github.com/Arthur-Luciani/financas/issues/406).
Substitui o item 2 do [ADR-0041](0041-consulta-de-cnpj.md) (o agendador de hora em hora da consulta de CNPJ).

## Contexto
A consulta de CNPJ rodava num `@Scheduled` de hora em hora. Mesmo sem nada pendente, a rodada lia todos os favorecidos
do banco, toda hora, e um favorecido novo esperava até uma hora pela consulta. O usuário quer trabalho em segundo plano
**só quando há o que fazer**. A busca dos pedidos do email ([ADR-0042](0042-pedidos-do-email.md)) usará o mesmo mecanismo.

## Decisão
1. **O evento:** o histórico avisa "lote gravado" (`BatchRecorded`, com a causa e as mudanças). O aviso vem **depois do
   commit** da transação do lote (sem transação ativa, logo depois de gravar), uma vez por lote de fora; o lote de dentro
   entra no de fora e não avisa à parte. Lote desfeito por rollback não avisa. Exceção de quem é avisado vai para o log e
   não desfaz nada.
2. **Quem acorda a consulta de CNPJ:** um lote que mudou algum favorecido (`PAYEE`): a sincronização que cria favorecido,
   juntar e editar contam.
3. **O trabalhador (`CompanyWorker`):** uma thread só. `wake()` agenda uma rodada; com uma já na fila, não agenda outra;
   com uma rodando, agenda uma só depois dela. A rodada é a de sempre (`ConsultCompaniesUseCase.round()`): processa o que
   está pendente no banco, então nada se perde se a BrasilAPI cair; o que falhou fica pendente para o próximo evento.
4. **Na subida** o trabalhador acorda uma vez (`ApplicationReadyEvent`), para pôr em dia o que ficou pendente.
5. **Teto:** a rodada continua com 30 consultas. Parando no teto com mais pendentes (`Round.more`), o trabalhador agenda
   outra em seguida, até zerar ou a BrasilAPI ficar indisponível.
6. **Sai** o `@Scheduled` do CNPJ e as propriedades `cofre.cnpj.interval` e `cofre.cnpj.initial-delay`. Fica
   `cofre.cnpj.enabled` (desliga o trabalhador; os testes usam).
7. **Fica** o `SyncScheduler` do Pluggy: é o único ponto periódico, porque o Pluggy não avisa o PC e o Cofre não tem
   endereço público para receber aviso.

## Alternativas consideradas
- **Manter o relógio e só pular a rodada sem pendentes:** ainda lê o banco toda hora e o favorecido novo continua
  esperando.
- **Avisar dentro da transação do lote:** o trabalhador poderia ler o banco antes do commit e não ver o favorecido.

## Consequências
- Trabalho novo em segundo plano implementa `BatchRecorded` e escolhe os agregados que o acordam.
- A rodada grava a resposta sem lote (ADR-0041), então não acorda a si mesma.
- Testável sem relógio: o trabalhador recebe o executor e a rodada no construtor de teste.
