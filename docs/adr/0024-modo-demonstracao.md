---
status: aceito
---

# ADR-0024: Modo demonstração, isolado e com dados fictícios

## Status
Aceito (proposto em 2026-10-12; aceito e aplicado a partir da D1 em 2026-10-19, ver os ajustes abaixo). O plano está em `docs/plan/demo/` (fases D1 e D2; a D3 foi descartada, ver a nota abaixo). Não muda nenhuma decisão
anterior; usa a fonte separada do domínio do ADR-0014 (item 8), a sincronização do ADR-0018 e o
histórico do ADR-0016. Segue o padrão Domus do
[ADR-0025](0025-servico-instalador-e-atualizacao.md) (o Cofre instalado, executado antes): a porta da
demo vem da faixa do Domus, os dados reais passam a morar em `C:\ProgramData\Domus\Cofre\dados`, e a
demo é aberta por um atalho do instalador.

## Contexto
O usuário quer mostrar o Cofre a amigos sem mostrar os próprios dados. Hoje o app só sabe rodar com
os dados reais:

- o banco é o `~/.financas/cofre.db` (`CofreDataProperties`, sobrescrito por `cofre.data.db-path` ou
  pela variável `COFRE_DATA_DBPATH`);
- as credenciais do Pluggy vêm de `PLUGGY_CLIENT_ID`/`PLUGGY_CLIENT_SECRET` ou do
  `~/.financas/pluggy.properties`, relido a cada pedido (`PluggyProperties`, `PluggySettings`);
- na subida e a cada hora o `SyncScheduler` conecta o item do arquivo e sincroniza;
- o backup antes de migrar o schema (`BackupBeforeMigrate`) grava ao lado do banco;
- o `MigrateFromV0Runner` lê o `financas.db` se `cofre.migration.v0-db` estiver definida.

O "Esconder valores" do front (o olho, `privacy.ts`) troca os reais por "••••", mas deixa à mostra
as categorias, os nomes, as contrapartes, as anotações, as datas e os percentuais: não serve para
mostrar o app a outra pessoa. Copiar o banco real e "anonimizar" também não: os valores, as datas e o
ritmo dos gastos identificam a pessoa, e a anonimização teria de ser perfeita em todas as tabelas,
inclusive no JSON dos registros de origem.

## Decisões

### 1. Um perfil `demo` no mesmo jar
A demonstração é o mesmo jar com `--spring.profiles.active=demo`, e não outro app nem outro build.
Assim ela mostra exatamente a versão que o usuário usa. O perfil carrega o `cofre-demo.yml` (o
`spring.config.name` é `cofre`) com a porta **7321**, do bloco do Cofre na faixa do Domus (ADR-0025,
item 11), para rodar ao lado do Cofre instalado (7320) e do de desenvolvimento (8081).

Ela é aberta pelo atalho **"Cofre · Demonstração"** do Menu Iniciar (e por um item na bandeja), que o
instalador cria. O atalho roda um script do pacote (`demo.ps1`) **como o usuário, não como o serviço**,
com o `java.exe` do runtime da versão no ar. Para o desenvolvimento, o mesmo script aceita o jar de
`back/target`.

### 2. Isolamento por construção, conferido por teste
Os dados reais ficam inalcançáveis no perfil `demo`, em camadas:

1. **Ambiente forçado:** um `EnvironmentPostProcessor` (`boot.infra.demo.DemoEnvironment`) põe, à
   frente de tudo (inclusive das variáveis de ambiente e da linha de comando), o banco num
   diretório próprio da demonstração (`cofre.demo.dir`, padrão `${java.io.tmpdir}/cofre-demo`), a
   fonte Pluggy desligada (`cofre.pluggy.enabled=false`), o agendador desligado e as credenciais
   vazias. Recusa subir com `cofre.migration.v0-db` definida.
2. **Beans que tocam o mundo real desligados:** `PluggyConfig` (e com ele `PluggySettings`,
   `PluggyClient`, `PluggyGateway`) e `SyncScheduler` passam a depender de `cofre.pluggy.enabled`
   (padrão `true`); o `SourceGateway` da demonstração é outro (item 3). As Fontes não conhecem o
   perfil, só a propriedade.
3. **Guarda na abertura do banco:** no perfil `demo`, o `DataSourceConfig` recusa um caminho fora do
   diretório da demonstração, dentro de `~/.financas` ou dentro de `C:\ProgramData\Domus` (onde
   ficam os dados reais do Cofre instalado e de todo app do Domus).
4. **O script** (`demo.ps1`) limpa `PLUGGY_CLIENT_ID`, `PLUGGY_CLIENT_SECRET` e `COFRE_DATA_DBPATH` antes de subir
   (o processo filho não herda as variáveis).

O teste que prova: o app sobe num **processo filho** com o perfil `demo`, um `user.home` falso com
sentinelas (`.financas/cofre.db`, `pluggy.properties`, `financas.db`), um `ProgramData\Domus` falso
com as sentinelas do Cofre instalado (`Cofre\dados\cofre.db`, `pluggy.properties`,
`atualizacao.properties` com um token-sentinela, `apps\cofre.json`), as variáveis `PLUGGY_*` e
`COFRE_DATA_DBPATH` apontando para as sentinelas e a URL do Pluggy apontando para uma armadilha HTTP.
Ao fim, as sentinelas estão intactas, nada novo apareceu no `user.home` nem no `ProgramData` falsos e a armadilha não
recebeu nenhum pedido. O ArchUnit fixa quem pode ler a máquina (`System.getProperty`/`getenv`) e o que
o código da demonstração não pode usar.

### 3. Dados fictícios por uma fonte de demonstração e pelos casos de uso
- Um gerador puro (`boot.domain.demo`) monta, com **semente fixa** e a partir de **hoje** (o `Clock`
  no fuso de São Paulo), a "vida" de uma pessoa fictícia: 6 meses fechados mais o mês corrente, com
  salário, aluguel, contas, assinaturas, mercado, restaurantes, transporte, rendimentos, transferências
  para a própria poupança, um estorno, um reembolso, extraordinários e pendentes nos últimos dias.
  Mesma semente e mesmo dia, mesmo resultado.
- Os **fatos** chegam por um `SourceGateway` de demonstração (`boot.infra.demo.DemoGateway`), que
  escreve cada coisa no formato do Pluggy e a traduz com o `PluggyTranslator` de verdade. A
  sincronização, a conciliação, as âncoras, os registros de origem ("Como veio do banco") e a
  classificação ao fim do lote rodam como no uso real, e toda transação soma zero porque nasce pelo
  mesmo caminho. O "Sincronizar agora" traz um retrato novo (o dia de hoje e os pendentes efetivados
  com outro id).
- As **decisões** (categorias, favorecidos, regras, algumas revisões e extraordinários) entram pelos
  casos de uso de sempre, num lote com a causa nova `ChangeCause.DEMO` ("Dados da demonstração"),
  desfazível, como a migração do ADR-0022. Nada de SQL cru.
- Nomes de lojas, pessoas e bancos são inventados (nenhuma marca real, nenhum banco real); CPF e
  CNPJ têm o dígito verificador errado de propósito, para não coincidirem com documentos de verdade.

### 4. Descartável a cada subida
Cada subida cria um banco novo no diretório da demonstração e semeia de novo; os bancos de subidas
anteriores são apagados (só os arquivos `cofre-demo-*.db*` daquele diretório, nunca uma pasta
inteira). Para recomeçar a demonstração, fecha-se e abre-se de novo. O que o amigo fizer na demo
(classificar, criar regra, desfazer) vale até fechar.

### 5. A tela diz que é demonstração
`GET /api/health` ganha `demo` (`true` só no perfil). O front mostra uma faixa fixa "Demonstração:
dados fictícios", troca o título da aba para "Cofre · Demonstração" e usa outra cor no ícone. Sem a
faixa, não há como distinguir de longe a demo do Cofre real.

### 6. Mostrar local; rede local como opção; público, não por agora
- O jeito recomendado é na própria máquina: presencialmente ou compartilhando **a janela** do
  navegador numa chamada. O atalho abre a demo numa janela InPrivate do Edge (sem o histórico, o
  preenchimento automático e as abas do Cofre real).
- A rede local (o celular do amigo no mesmo Wi-Fi) era a D3, descartada (ver a nota abaixo). Se um dia
  voltar: o Cofre real já escuta só em `127.0.0.1` (I1 do ADR-0025) e a regra de firewall seria só da porta
  7321, nunca do `java.exe` inteiro.
- A demo **nunca** é publicada pelo `tailscale serve`: o amigo não está no tailnet, e o tailnet é do
  Cofre real.
- Hospedar publicamente fica de fora: exige empacotar e publicar, o host grátis dorme e muda de
  regra, e qualquer um poderia escrever nas telas (anotações, nomes) o que o próximo visitante vê.

## Alternativas consideradas
- **Banco pronto no repositório** (um `.db` de demonstração ou um SQL): datas paradas no tempo (a
  demo envelhece), schema que diverge a cada migração, e o SQL passaria por cima das invariantes.
- **Cópia anonimizada do banco real:** risco alto de vazar pelo que sobra (valores, datas, ritmo,
  JSON de origem). Recusada.
- **Semear pela API HTTP** (um roteiro de chamadas): sem acoplamento, mas cada chamada é um lote, e a
  Atividade da demo começaria com dezenas de lotes de cadastro; os fatos continuariam precisando de
  uma fonte.
- **O `FakePluggy` dos testes no código de produção, com o `PluggyClient` de verdade:** exercitaria
  também o HTTP, mas poria um servidor falso no jar. O `DemoGateway` em processo reaproveita o
  tradutor, que é o que importa para a tela.
- **Outro jar ou outra classe de entrada:** duplicaria a configuração e poderia mostrar uma versão
  diferente da que o usuário usa.
- **Só o "Esconder valores":** esconde os reais, não os nomes, as categorias nem as datas.

## Consequências
- O `PluggyConfig` e o `SyncScheduler` ganham a condição `cofre.pluggy.enabled`; a `ChangeCause`
  ganha `DEMO`; o `SystemStatus` ganha `demo()`. Nenhuma migração Flyway.
- O código da demonstração fica em `boot` (o único contexto que pode usar todos), como a migração do
  app antigo, e entra no jar. O catálogo de nomes fictícios é revisado pelo usuário no PR da D2.
- A demo envelhece junto com o calendário (as datas são relativas a hoje), mas não com o código: se
  uma mudança quebrar a semeadura, o teste de fluxo da demo quebra no CI.
- A demo não tem senha. Na rede local, qualquer um no mesmo Wi-Fi a vê enquanto ela estiver aberta
  (são dados fictícios); o Cofre real continua só no `localhost`.
- O PWA do celular (ADR-0023) e a demo moram em origens diferentes (7320 pelo tailnet × 7321 local): o service worker e o `localStorage` de um não enxergam os do outro. O service worker
  não pode guardar respostas de `/api`, e a demo não deve se oferecer para instalar como "Cofre".

## Ajustes da D1 (2026-10-19)
O que a aplicação mudou ou acrescentou ao que está acima:

- O `DemoEnvironment` é registrado no `META-INF/spring.factories` (o Boot 4 lê o `EnvironmentPostProcessor`
  de lá), roda por último (depois do `cofre-demo.yml`) e, além do banco e do Pluggy, também força desligadas a
  atualização pelo app (com o token e a pasta de estado dentro da pasta da demo) e o backup diário.
- A recusa vale também quando uma pasta protegida está **dentro** da pasta da demo (o `user.home` ou o
  `ProgramData` inteiros como `cofre.demo.dir`), além de a pasta da demo estar dentro de uma protegida.
- A guarda do `DataSourceConfig` (`DemoDatabaseGuard`) repete a conta com os caminhos já resolvidos
  (links e `..`), como segunda camada.
- O `demo.ps1` roda o Java **no próprio console** (fechar a janela encerra a demo) em vez de numa janela
  minimizada à parte.
- O motor do Domus aprendeu dois campos genéricos do manifesto, `portasExtras` (validadas na faixa do Domus)
  e `atalhosExtras` (`nome` + `script`); o registro em `apps\<id>.json` ganhou `atalhos`, de onde a bandeja
  monta os itens. O motor continua sem saber o que é uma demo. O instalador **não** confere se a 7321 está
  livre: quem confere é o `demo.ps1`, na hora de abrir (uma demo aberta durante uma atualização não pode
  travá-la).
- A regra de arquitetura enumera quem lê `System.getProperty`/`getenv`: `CofreDataProperties`,
  `PluggyProperties`, o pacote `boot.infra.demo` e o `SchtasksUpdateLauncher` (só o `native.encoding`).

## Ajustes da D2 (2026-10-19)
- O `DemoGateway` implementa também a porta `DemoSource` (`boot.application.demo`), com a vida fictícia e o
  `advance()`, que arma o segundo retrato; a semeadura (`SeedDemoUseCase`, `DemoCadastro`) fica em `application` e o
  `DemoSeeder` (`ApplicationRunner` do perfil) em `infra`.
- A regra de arquitetura que barrava tudo o que é do Pluggy na demo abre uma exceção: o `PluggyTranslator`, que só
  traduz JSON e é o que o gateway usa. Uma segunda regra proíbe repositórios e SQL em `..demo..`.
- As decisões à mão da semeadura não incluem uma revisão (`REVIEW`) numa categoria: ela impediria desfazer o lote
  `DEMO`. O lote também só se desfaz antes do primeiro "Sincronizar agora". Refazer o lote não funciona hoje (#131).

## Nota (2026-10-19)
A D3 (rede local e celular, #32) e a ideia de a demo virar um componente da bandeja e do instalador (proposta de um ADR
no épico #133, nunca publicado) foram descartadas: o uso é tirar prints e mostrar na própria máquina, e isso a D1
e a D2 já entregam (o atalho, o item da bandeja e o `demo.ps1` ficam como estão). Os documentos dessas propostas
saíram do repositório; estão no histórico do Git (commit `9cb6c09`).

## Referências
- `docs/plan/demo/README.md` (estudo, opções e perguntas em aberto) e as fases D1 e D2.
- ADR-0009 (backup), ADR-0014, ADR-0016, ADR-0018, ADR-0021, ADR-0022, ADR-0023, ADR-0025.
