---
status: aceito
---

# ADR-0045: Eventos de domínio com dados, publicados pelo repositório e entregues depois do commit

## Status
Aceito (2026-11-05). Decidido com o usuário no preparar da [#421](https://github.com/Arthur-Luciani/financas/issues/421).
Plano: [`eventos-de-dominio.md`](../plan/eventos-de-dominio.md). Vira aceito na etapa 1, que também marca o
[ADR-0043](0043-trabalho-em-segundo-plano-por-evento.md) como substituído (fica só o item 7, o `SyncScheduler` do Pluggy, que
este ADR repete).

## Contexto
O trabalho em segundo plano (consulta de CNPJ, [ADR-0041](0041-consulta-de-cnpj.md); pedidos do email,
[ADR-0042](0042-pedidos-do-email.md) e [ADR-0044](0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md)) é acordado
pelo aviso "lote gravado" (`BatchRecorded`, ADR-0043). O aviso é uma notificação, não um evento: o trabalhador ignora o
que mudou, varre o banco (`findAll()` das transações e dos favorecidos) e trabalha em rodadas com teto. Um gatilho novo
exige mexer na varredura; um gasto que ficou "sem email" nunca é revisto; e quem acorda o trabalho é o lote do histórico,
que é a unidade do desfazer, não a do que aconteceu no domínio.

A issue propunha uma fila por trabalho no banco (outbox). No preparar o usuário preferiu eventos de domínio de verdade:
o domínio diz "isto aconteceu, com estes dados", e quem precisa reage a esses dados.

## Decisão
1. **O evento nasce na entidade.** Uma interface `DomainEvent` (Java puro); cada evento é um record que a implementa,
   com os dados do que aconteceu. A entidade que dispara eventos tem uma lista `events` (vazia por padrão); o método
   que muda o estado e precisa avisar devolve a nova instância com o evento concreto na lista. O mesmo fato vindo de
   caminhos diferentes (a tela e a sincronização) passa pelo mesmo método e gera **um** evento. Nenhum caso de uso
   publica evento à mão.
2. **O `equals` ignora a lista.** As entidades são records, e o histórico compara o antes e o depois por `equals`: cada
   agregado com eventos sobrescreve `equals` e `hashCode` sem a lista, e um teste confere isso para todos.
3. **O repositório que grava publica.** O repositório da entidade (o `Recording*Repository` em `application`, onde já
   existe, ou o de `infra`), depois do `save`, preenche o id gerado em cada evento (`withAggregateId`) e entrega os
   eventos ao port `DomainEventPublisher`; o que ele devolve vem sem eventos. A implementação em `infra` usa o
   `ApplicationEventPublisher` do Spring e **recusa publicar sem transação ativa** (sem transação o Spring descartaria o
   evento em silêncio).
4. **Entrega só depois do commit, sem perder nada.** O registro de publicações do Spring Modulith (`spring-modulith-events-core`)
   grava cada publicação na mesma transação de quem publica; o listener roda depois do commit, em outra transação. Com
   rollback, a publicação some e o listener nunca roda. O módulo JDBC do Modulith não aceita SQLite, então o Cofre
   implementa o `EventPublicationRepository` (a interface pública do núcleo) sobre a tabela `event_publication`, numa
   migração Flyway.
5. **O listener é um adaptador fino.** Ele recebe o evento e chama um caso de uso por item (consultar um CNPJ, buscar o
   pedido de uma transação, dar o nome de um pedido). O caso de uso relê o estado atual e descarta o evento que deixou de
   valer. Cada trabalho tem um executor de uma thread só (o Ollama atende um por vez, e o Gmail não gosta de rajada).
6. **Falha e retentativa.** São dois tipos de falha. A **fonte fora** (Gmail, Ollama, BrasilAPI indisponíveis: o caso de
   uso lança uma `SourceUnavailableException`) nunca faz a publicação parar: o reenvio continua com espera crescente (1 min,
   5 min, 30 min, 2 h e depois a cada 12 h) até a fonte voltar. O **erro do próprio item** (qualquer outra exceção) conta
   para parar: na 5ª falha, a publicação para e só volta pelo "tentar de novo" da tela Sistema, que também reenvia na
   hora as que esperam a fonte, sem zerar a contagem delas (#550). Quem reenvia é um
   despertador único (não periódico), que agenda o próximo reenvio vencido; quando uma publicação de um listener dá certo,
   as dele que esperavam por fonte fora são reenviadas na hora (a fonte voltou). **Com o app desligado, a espera não corre:** na
   subida, a espera da vez recomeça contada da subida, e a publicação que nunca chegou a ser tratada (o app caiu antes)
   é entregue na hora. "Largada" é só a publicada **antes de a execução nascer**: a publicada depois é desta, e o listener
   dela pode estar rodando (a carga da demonstração, os bootstraps da subida), então a subida não a marca como falha nem a
   reenvia (senão o listener rodaria duas vezes, #618). O reenvio nunca deixa o `SQLITE_BUSY` subir a quem o pediu (o
   "tentar de novo", a fonte que volta): a publicação fica como estava ou ganha nova hora em 1 minuto.
7. **Comando não é evento.** O pedido da pessoa (o "buscar de novo" de um pedido) entra pela API e chama o caso de uso
   direto, de forma síncrona, com o resultado ou o erro na resposta.
8. **O lote fica como unidade do desfazer.** Sai o `BatchRecorded` (o aviso depois do commit do lote) e os trabalhadores
   por rodada. Os `BatchClosing` (classificação, saldo de abertura, marca de revisão) continuam síncronos dentro do lote,
   porque desfazer o lote desfaz o que eles gravaram. O desfazer restaura a fotografia do lote e não publica eventos.
9. **Os eventos de hoje:**
   - `PayeeDocumentAdded(payeeId, cnpj)`, do `Payee`, quando ganha um CNPJ → consulta do CNPJ;
   - `ExpenseRecorded(transactionId, date, amount)`, da `Transaction`, quando ela passa a ser gasto ou saída em
     "A classificar" com o fato confirmado (chegou assim, foi reclassificada ou o fato foi confirmado) → busca do pedido;
   - `OrderFound(transactionId, …)`, do resultado da busca, quando passa a "achou" → nome do pedido;
   - `EmailSinceMovedBack(before, after)`, da configuração do email, quando o "desde" recua ou o email acaba de ser
     configurado → busca das saídas do período que nunca foram buscadas.
10. **Na atualização**, uma tarefa única na primeira subida publica os eventos do que está pendente (CNPJ sem resposta,
    gasto nunca buscado) e grava que já fez. Não é varredura recorrente.
11. **Fica** o `SyncScheduler` do Pluggy: é o único ponto periódico, porque o Pluggy não avisa o PC.
12. **Toda classe do domínio implementa `equals` e `hashCode`.** Record, enum, interface, exceção e classe utilitária (só
    estáticos, construtor privado) já cumprem; a classe com estado escreve os dois. O record que guarda eventos os escreve
    sem a lista.
13. **O ArchUnit guarda o uso certo:** evento é record no domínio; só repositório usa o `DomainEventPublisher`; o
    `ApplicationEventPublisher` e o Modulith só em `boot.infra.events`; listener de evento de domínio fica em `infra`, é
    `@TransactionalEventListener` com `@Async` num executor nomeado e não usa repositório (chama caso de uso); e a regra do
    item 12.

## Alternativas consideradas
- **Fila por trabalho no banco (outbox, a proposta original da issue):** cada porta de entrada precisaria de um `INSERT`
  na fila, e o risco era esquecer uma. O usuário quer o evento com dados como peça central.
- **Pendente calculado do estado (a varredura, com uma consulta melhor):** é o modelo de hoje com outro SQL; continua sem
  evento.
- **Eventos deduzidos da diferença entre antes e depois:** dispensaria a lista na entidade, mas o evento sairia do estado, não
  da intenção, e não é como o usuário prefere trabalhar.
- **Parar também com a fonte fora (5 falhas, umas 14 h):** uma queda de fim de semana pararia tudo à espera de um clique.
- **Eventos só em memória:** perderiam o evento se o app caísse entre o commit e o tratamento.
- **Módulo JDBC do Modulith:** recusa o SQLite (`Unsupported database type`) por um enum fechado.
- **Evento para o "buscar de novo":** é pedido da pessoa, não fato do domínio, e a tela quer o resultado na hora.

## Consequências
- Trabalho novo em segundo plano é um evento novo na entidade e um listener que chama um caso de uso; nenhuma varredura.
- Renomear ou mudar um record de evento quebra as publicações pendentes daquele tipo (elas são JSON): muda-se com o
  cuidado de uma migração.
- O Cofre passa a depender do núcleo do Spring Modulith; numa atualização dele, o repositório de publicações do SQLite
  pode precisar de ajuste.
- Os testes de fluxo conferem o rollback (nenhuma publicação, nenhum listener) e a falha com reenvio; o trabalhador
  continua testável sem relógio.
