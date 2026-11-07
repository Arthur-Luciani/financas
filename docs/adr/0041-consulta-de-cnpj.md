---
status: substituido-em-parte
substituido-por: [43, 45, 46]
---

# ADR-0041: Consulta de CNPJ do favorecido: nome, palpite pelo ramo e filiais

## Status
Aceito (2026-10-31); o item 2 (o agendador de hora em hora) foi substituído pelo [ADR-0043](0043-trabalho-em-segundo-plano-por-evento.md), e o gatilho por evento agora é o [ADR-0045](0045-eventos-de-dominio.md) (`PayeeDocumentAdded`, sem rodada); o item 3 (o nome do CNPJ ao lado do favorecido e proposto como apelido) foi substituído pelo [ADR-0046](0046-um-nome-mostrado-por-dado.md), que o torna o nome mostrado do favorecido sem apelido; o resto vale. Decidido com o usuário no preparar da [#95](https://github.com/Arthur-Luciani/financas/issues/95).
Plano: [`consulta-cnpj.md`](../plan/consulta-cnpj.md). O palpite pelo ramo e as filiais são heurísticas
([ADR-0035](0035-heuristica-nova-so-com-adr.md)): o mapa está em [`heuristicas.md`](../heuristicas.md).

## Contexto
O nome que a fonte manda é muitas vezes cortado ou de intermediário, e o favorecido novo não tem nenhuma pista de
categoria. O CNPJ já chega (o `PluggyTranslator` o tira do `paymentData` e do `merchant.cnpj`) e já é guardado como
`PayeeIdentifier` do tipo `DOCUMENT`, mas nada o usa além de reconhecer o favorecido. Em 31/10/2026, 18 dos 64
favorecidos do banco do usuário tinham CNPJ completo; nenhum tinha CPF ou documento mascarado, e nenhuma base de CNPJ
(8 primeiros dígitos) aparecia em mais de um favorecido. O usuário quis seguir mesmo assim: o ganho cresce com cada
favorecido novo que chega com CNPJ.

É a primeira dependência externa além do Pluggy.

## Decisão

### 1. Onde mora: `classification`
A consulta, o cache e o uso ficam em `classification`: o dado é sobre o favorecido, e quem o usa (o nome, o palpite
da revisão, a sugestão de juntar) já está lá. `classification` e `sources` não se enxergam (ArchUnit), e o CNPJ chega
pelo `ledger` (`ReportedCounterparty`), então nenhuma regra de arquitetura muda. CNPJ e CNAE são cadastro público de
empresas, não vocabulário de fonte: o domínio pode conhecê-los.

- Port em `classification/application`: consultar um CNPJ, com três respostas (achou, não existe, indisponível).
- Implementação em `classification/infra`: o cliente HTTP da **BrasilAPI** (`brasilapi.com.br/api/cnpj/v1/{cnpj}`,
  sem chave), só ela. Trocar de API é outra implementação do port.
- O cache é uma tabela própria (migração nova). A resposta é **fato externo**, não decisão: não passa por lote, não
  entra no histórico e não se desfaz. O CNPJ não muda; a resposta guardada não expira.
- CPF não é consultado.

### 2. Quando consulta: em segundo plano
Um agendador próprio em `classification/infra` (o da sincronização é de `sources`), de hora em hora, pega os CNPJs
dos favorecidos ainda sem resposta guardada e consulta um de cada vez, com pausa entre as consultas e um teto por
rodada. "Não existe" fica guardado e não é consultado de novo; erro de rede, limite (429) ou erro do servidor não
grava nada e encerra a rodada: a próxima tenta de novo. A revisão e as telas usam só o que já está guardado, nunca
esperam a API.

### 3. O nome
O nome do CNPJ é o **nome fantasia** ou, sem ele, a **razão social**, escrito pelo `DisplayNames` (ADR-0030). Ele
aparece como informação ao lado do favorecido (revisão e O que o Cofre aprendeu), sem gravar nada, e o "Padronizar
nomes" (#145) passa a propô-lo como apelido, com a prévia e o lote de sempre, só para quem não tem apelido.

### 4. O palpite pelo ramo
A pista de categoria é um **palpite da revisão** (`CategoryGuesses`), não uma sugestão de regra: o favorecido novo não
tem a base de 3 escolhas à mão que o [ADR-0040](0040-sugestao-de-regra-so-com-base.md) exige para sugerir regra.

- Não há tabela CNAE → categoria: o palpite é **aprendido dos dados do usuário**. Um motivo novo, "mesmo ramo": os
  outros favorecidos já classificados cujo **CNAE principal** tem a mesma **classe** (5 primeiros dígitos, ex.: 56.11
  junta restaurante e lanchonete; farmácia 47.71 e posto 47.31 ficam separados) votam, cada um na conta que ele mais
  usou, como o "nome parecido" faz. Os CNAEs secundários não contam.
- Votação e desempate iguais aos do nome parecido: mais favorecidos primeiro, depois mais transações, depois o menor
  id. Pessoa, o favorecido com regra para conta sua e o próprio favorecido não votam.
- A ordem dos motivos: **o próprio favorecido, o mesmo ramo, o nome parecido**, até 3 palpites. O ramo vem do
  cadastro oficial; o nome parecido é só o começo do texto igual.

### 5. Filiais
Favorecidos diferentes com o mesmo **CNPJ base** (8 primeiros dígitos, CNPJ completo e sem máscara) entram na
sugestão de juntar favorecidos de O que o Cofre aprendeu, com o motivo "mesma empresa". Usa só o CNPJ já guardado,
sem a API; a pessoa confirma cada junção, como hoje.

### 6. Intermediários: sem tratamento
O CNPJ de um gateway ou carteira (Mercado Pago, PagSeguro…) já é hoje a identidade do favorecido, porque a resolução
procura primeiro pelo documento: a consulta só lhe dá o nome que ele tem. O efeito ruim possível é um gateway votar no
ramo de serviços financeiros e um segundo gateway receber o palpite da categoria do primeiro, que é só um palpite, com
o motivo à vista. O usuário aceitou esse limite; não há lista de CNPJs nem de CNAEs ignorados.

### 7. Testes e a conexão de verdade
Os testes de sempre usam um registro falso com fixtures de dados fictícios, no formato da BrasilAPI; nunca a API de
verdade, como o Pluggy. A conexão de verdade tem **um** teste à parte, marcado para não rodar no `mvn install`, que
consulta um CNPJ público de empresa e confere que a resposta ainda se traduz (nome e CNAE presentes). Ele roda num
workflow próprio do GitHub Actions, nos PRs que mexem no cliente e à mão: a nuvem do Claude Code não alcança a API.
A demonstração não consulta nada: o perfil `demo` troca o cliente por um registro fictício feito da vida fictícia.

## Alternativas consideradas
- **Morar em `sources`**, ao lado do Pluggy: `classification` não pode ler `sources`; o resultado teria de passar pelo
  livro ou abrir exceção no ArchUnit.
- **Um contexto novo** só para enriquecimento: um contexto inteiro para uma consulta e uma tabela.
- **Pré-classificar** o favorecido novo pela categoria do CNAE: o Cofre decidiria por adivinhação, contra o
  [ADR-0033](0033-classificacao-previsivel.md).
- **Sugestão de regra** pelo CNAE: contra a base do ADR-0040.
- **Tabela CNAE → categoria fixa no código** ou **editável na tela**: a primeira quebra quando o nome da categoria do
  usuário é outro; a segunda é um cadastro a mais para manter. Aprender dos dados não precisa de nenhuma das duas.
- **Subclasse (7 dígitos)** ou **classe com o grupo de reserva**: a primeira separa restaurante de lanchonete; a
  segunda junta mais e erra mais.
- **Consultar dentro da sincronização** ou **sob demanda na revisão**: a sincronização ficaria presa a uma segunda API;
  sob demanda, a tela esperaria a API e os favorecidos já classificados nunca teriam ramo para votar.
- **Uma API de reserva** (minhareceita.org): dois tradutores para um problema que o segundo plano já absorve.
- **Lista de intermediários** (por CNPJ ou por CNAE): resolve um problema que a consulta não cria (item 6).

## Consequências
- O Cofre passa a falar com um serviço externo além do Pluggy, só com o CNPJ do favorecido (dado público de empresa),
  nunca com valor, data ou nome da pessoa.
- Uma tabela nova, que não entra no histórico nem no desfazer.
- O palpite pelo ramo aparece pouco no começo (18 favorecidos com CNPJ) e cresce com o uso.
- O `ReviewGuess.basis` ganha um valor, o `PayeeEntry` e o item da revisão ganham o nome do CNPJ, e a sugestão de
  juntar ganha o motivo: contrato e `schema.d.ts` mudam.
