---
status: aceito
---

# ADR-0022: Corte para o Cofre e migração do cadastro do app antigo

## Status
Aceito (2026-10-12). Fecha a reescrita do ADR-0015 (fase R7) e detalha o "o que der do `financas.db`
é migrado" do item 1 dele.

## Contexto
Na R6 o front passou a falar só com o app novo, e o jar ainda subia o v0 sem tela (ADR-0020). Faltava
o corte: o jar subir o `CofreApplication`, o código antigo sair e o que valia do `financas.db` entrar
no `cofre.db`.

O plano da R7 pedia migrar o cadastro (categorias, favorecidos, regras, recorrentes ignorados) e as
decisões das transações antigas que casassem com o Pluggy pela mesma data. Com os dados reais:

- O `financas.db` tem um mês (agosto/2026, 46 transações do PDF), 17 categorias, 18 favorecidos e 3
  regras. O `cofre.db` já tem o ano inteiro do Pluggy, desde 01/01/2026 (ADR-0021).
- O PDF e o Pluggy datam a mesma operação com até 2 dias de diferença: pela data exata, só 23 das 46
  casam; com até 3 dias, 45 casam com um só candidato.
- Os nomes que o v0 guardou nos favorecidos são os do PDF ("TRANSP EXEMPLO"); o Pluggy escreve de
  outro jeito ("TRANSPORTE EXEMPLO TECNOLOGIA LTDA"). Migrados só com os nomes antigos, a conta padrão
  e as regras por favorecido não alcançariam as transações do Pluggy.

## Decisões

### 1. O jar sobe o Cofre, na 8081
O `mainClass` do jar é o `CofreApplication`; o `subir-financas.bat` o sobe na 8081 (a porta de
sempre, escolha do usuário), e o `subir-cofre-dev.bat` saiu. A configuração continua no `cofre.yml`
(`spring.config.name=cofre`). Os pacotes, as migrações (`db/migration`), os testes e a configuração do
v0 saíram, junto com o `pdfbox`; o ArchUnit perdeu a regra "nada depende do antigo". O `financas.db`
fica guardado em `~/.financas/`.

### 2. Só o cadastro migra; as decisões das transações do PDF, não
Escolha do usuário, contra o plano: valem só as transações do Pluggy. Agosto é reclassificado pelo
cadastro migrado, como todos os outros meses. As transações do PDF servem só para o item 4.

### 3. Uma vez, pela linha de comando, num lote que se desfaz
- `migrar-do-app-antigo.bat` sobe o jar sem web e sem sincronização, com
  `cofre.migration.v0-db` apontando para o `financas.db`. O `MigrateFromV0Runner` faz o backup do
  `cofre.db` (em `backups/migracao-v0/`, fora da limpeza dos backups de schema), migra, grava o relatório em `~/.financas/migracao-v0-<data>.txt` e
  encerra.
- A migração (`MigrateFromV0UseCase`, em `boot`, o único contexto que pode usar todos) chama os casos
  de uso de sempre dentro de **um lote** com a causa nova `ChangeCause.MIGRATION`, desfazível: o
  histórico guarda o antes e o depois, o fim do lote reclassifica tudo com o cadastro novo, e
  "Desfazer" na Atividade volta o Cofre ao que era. Os recorrentes ignorados são preferência de tela,
  fora do histórico (ADR-0019, item 7): o desfazer não os tira.
- Recusa sem gravar nada (uma transação de banco só): o banco antigo fora da última versão (V16); um
  lote de migração em vigor (não desfeito, ou refeito); uma conta dos extratos sem par entre as contas
  acompanhadas (pelo número da conta no fim da identificação do Pluggy: o Pluggy não traz a agência);
  uma conta do Cofre com o nome de uma categoria antiga que não é a mesma categoria de despesa, ou que
  é, mas está arquivada (a regra e o favorecido não apontam para categoria arquivada).
- O banco antigo é lido numa conexão só de leitura (`JdbcV0Database`), sem nada do código antigo: o
  schema da V16 está no leitor, e o teste usa o `financas-v0.db` gerado pelas migrações antigas antes
  de elas saírem (só o schema; uma exceção no `.gitignore`, que ignora `*.db`).
- O vocabulário do app antigo é traduzido na infra (`boot.infra.migration`), como o do Pluggy em
  `sources.infra`: os tipos do Santander viram meios (`KindChannels`), a conta do extrato vira o número
  dela, e o texto do relatório (com "PDF" e "Pluggy") é do `MigrationReportText`. O domínio da migração
  (`boot.domain.migration`) só tem as regras.

### 4. As transações do PDF ensinam ao favorecido o nome que o Pluggy usa
Escolha do usuário. Cada transação do PDF de um favorecido migrado casa com um lançamento de fato do
Pluggy na mesma conta (`NameMatcher`): valor exato; data até 3 dias, a mais próxima primeiro; empate
desempatado pela contraparte; cada lançamento casa uma vez. O nome da contraparte do Pluggy entra
como mais um nome do favorecido, se ainda não é de ninguém e não é genérico (o PIX Marketplace
juntaria lojas diferentes). O que não casa vai para o relatório, só como informação.

### 5. Como o cadastro vira Livro
- **Categorias** → contas de despesa, mães antes das filhas, na ordem de antes; arquivadas por último
  (a regra e o favorecido não apontam para categoria arquivada). Uma categoria de despesa de mesmo
  nome e lugar no Cofre é reaproveitada. "Não é gasto" e as filhas dela não migram (as filhas vão
  para o relatório, e quem as tinha como padrão fica como "Não é gasto").
- **Favorecidos** (`PayeePlan`): se os nomes dele que o Cofre conhece são todos de um mesmo
  favorecido, é ele: é reaproveitado (o usuário já o tinha recriado), ganha os nomes que faltam e o
  cadastro de lá fica. Senão, nasce com os nomes livres, apelido, conta padrão e "sou eu"; a categoria
  padrão "Não é gasto" vira "sem conta padrão" (ou "sou eu", que já é transferência).
- **Regras** (`RuleTranslator`): tipo do Santander → meio (`KindChannels`; o tipo de uma direção só
  vira também a condição de direção), categoria → conta de contrapartida, favorecido → o migrado. Com
  "Não é gasto": numa entrada vira "Receitas"; numa saída a regra perde a categoria e, sem outra ação,
  não migra. Criadas da última para a primeira (cada uma entra no topo): ficam na ordem de antes,
  acima das que o Cofre já tinha. A desligada continua desligada. A que o Cofre recusa
  (`EditRulesUseCase.check`: só um favorecido genérico, uma conta que não serve) é conferida **antes**
  de criar e fica de fora no relatório: a recusa de dentro do `create`, que é `@Transactional`, marcaria
  a transação da migração inteira para desfazer.
- **Recorrentes ignorados** → as chaves com os ids novos (`GroupKeys`).
- As sugestões de regra dispensadas não migram (a assinatura usa ids de categoria do v0).

### 6. A release é a v1.0.0
O release-please recebe `"release-as": "1.0.0"` no PR da fase (com `bump-minor-pre-major`, um `feat`
só levaria a 0.x). Depois da release, um PR `chore:` tira a linha.

## Consequências
- O repositório tem um app só; `docs/dominio.md` e o `README.md` descrevem o Livro.
- A migração fica no código enquanto for útil (uma segunda máquina, um backup antigo): o leitor do
  `financas.db` é pequeno e testado. Quando não fizer mais sentido, sai com o `.bat` e a fixture.
- Na migração foi achado e corrigido um erro do motor de regras: uma regra com condição de meio
  quebrava diante de um lançamento sem meio (o saldo de abertura).
