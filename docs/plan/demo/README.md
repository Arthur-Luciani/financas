---
issue: 24
status: nao-iniciada
---

# Plano: modo demonstração

Épico: [#24](https://github.com/Arthur-Luciani/financas/issues/24) (as fases são sub-issues dele).

> "Como o app é financeiro, eu gostaria de mostrar para amigos sem vazar meus dados. Estude a
> possibilidade de ter uma execução de desenvolvimento para poder mostrar sem vazar dados meus."

Estudo e plano de uma **execução de demonstração** do Cofre: o mesmo jar, num perfil `demo`, na porta
**7321** (bloco do Cofre na faixa do Domus), com um banco descartável cheio de dados fictícios e nenhum caminho até os dados reais. A decisão
está no [ADR-0024](../../adr/0024-modo-demonstracao.md) (Proposto). Cada fase é executada numa
**sessão nova** do Claude Code com o [prompt padrão](../prompt-de-sessao.md), trocando `<FASE>` por
`demo/D1-perfil-isolado` (e assim por diante).

**Depende do plano de instalação** ([ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md),
[docs/plan/instalacao/](../instalacao/README.md)), executado antes: o Cofre real passa a ser um serviço na
**7320**, só em `127.0.0.1`, com os dados em `C:\ProgramData\Domus\Cofre\dados`, e a demo é aberta
por um atalho que o instalador cria ("Cofre · Demonstração"), com o Java instalado. O `demo-cofre.bat`
com o JDK fixo e o `fix` à parte do `127.0.0.1` saíram do plano.

## Status

| Fase | Arquivo | Issue | Depende de | Status |
|---|---|---|---|---|
| D1 Perfil `demo` isolado | [D1-perfil-isolado.md](D1-perfil-isolado.md) | [#30](https://github.com/Arthur-Luciani/financas/issues/30) | I2 do plano de instalação | ✅ |
| D2 Dados fictícios e sincronização | [D2-dados-ficticios.md](D2-dados-ficticios.md) | [#31](https://github.com/Arthur-Luciani/financas/issues/31) | D1 | ✅ |
| D3 Celular na rede local (opcional) | [D3-rede-local.md](D3-rede-local.md) | [#32](https://github.com/Arthur-Luciani/financas/issues/32) | D2 | ⬜ |

Legenda: ⬜ não iniciada · 🟡 em andamento · ✅ concluída · ⛔ bloqueada

```mermaid
flowchart LR
    I2[I2 Instalador e bandeja] --> D1[D1 Perfil demo isolado] --> D2[D2 Dados fictícios e sincronização]
    D2 --> D3[D3 Celular na rede local]
```

Ao fim da D2 a demonstração está pronta para o uso principal (mostrar na própria máquina). A D3 é
opcional. Como a demo é aberta e instalada muda no plano [demo-componente](../demo-componente/README.md)
(épico #133, [ADR-0028](../../adr/0028-demonstracao-como-componente.md)); a D3 fica `esperando-uso` e vira uma opção
daquela bandeja.

---

## 1. Onde o app toca dados e credenciais reais

Levantamento no código da v1.0.0. Cada linha é um ponto que o perfil `demo` precisa neutralizar, e a
coluna da direita diz como (detalhes na D1).

| # | Ponto | Classe / arquivo | O que toca hoje | Na demonstração |
|---|---|---|---|---|
| 1 | Banco | `boot.infra.config.CofreDataProperties`, `DataSourceConfig`, `cofre.yml` (`cofre.data.db-path`) | `~/.financas/cofre.db`; a variável `COFRE_DATA_DBPATH` sobrescreve o `.yml`; o `DataSourceConfig` cria a pasta | caminho forçado no diretório da demo pelo `DemoEnvironment` (acima das variáveis de ambiente); guarda que recusa caminho fora dele, dentro de `~/.financas` ou dentro de `C:\ProgramData\Domus` (os dados do Cofre instalado, ADR-0025) |
| 2 | Backup antes de migrar | `BackupBeforeMigrateConfig`, `BackupBeforeMigrate`, `DatabaseBackup` | `backups/` ao lado do banco (o real: `~/.financas/backups/`) | segue o banco (vai para o diretório da demo); banco novo nunca faz backup. Nada a mudar, só conferir no teste |
| 3 | Migração do app antigo | `boot.infra.migration.MigrateFromV0Runner` (`cofre.migration.v0-db`), `JdbcV0Database`, `MigrationReportText` | lê `~/.financas/financas.db`, grava relatório e backup em `~/.financas/` | o `DemoEnvironment` recusa subir com `cofre.migration.v0-db` definida |
| 4 | Credenciais do Pluggy | `sources.infra.pluggy.PluggyProperties` (`client-id`/`client-secret` = `PLUGGY_CLIENT_ID`/`PLUGGY_CLIENT_SECRET`; `credentials-file` padrão `~/.financas/pluggy.properties`), `PluggySettings` (relê o arquivo a cada pedido: credenciais, `itemId`, `since`) | variáveis de ambiente e o arquivo | `PluggyConfig` só existe com `cofre.pluggy.enabled=true` (padrão); a demo põe `false`: nenhum bean lê o arquivo nem as variáveis |
| 5 | HTTP do Pluggy | `PluggyClient`, `PluggyGateway` (`cofre.pluggy.base-url`, padrão `https://api.pluggy.ai`) | a API real | desligados junto com o `PluggyConfig`; o `SourceGateway` é o `DemoGateway` |
| 6 | Agendador | `sources.infra.pluggy.SyncScheduler` (`cofre.pluggy.sync.enabled`) | conecta o `itemId` do arquivo e sincroniza na subida e a cada hora | desligado (`cofre.pluggy.enabled=false` e `sync.enabled=false`) |
| 7 | Porta | `cofre.yml` (`server.port: 8081`); o Spring escuta em todas as interfaces (`server.address` vazio) | 8081 (dev); 7320 no Cofre instalado (ADR-0025) | 7321, no `cofre-demo.yml`; só `127.0.0.1` até a D3 |
| 8 | "Hoje" | `boot.infra.config.ClockConfig` (`Clock.systemDefaultZone()`) | — | o gerador usa o mesmo `Clock`: a demo sempre parece atual |
| 9 | Front | `front/src/app/shared/privacy.ts` (`localStorage` `cofre.valores-escondidos`), `front/proxy.conf.json` (`/api` → 8081) | a origem `localhost:7320` (instalado) ou `localhost:8081` (dev) | outra origem (`localhost:7321`): `localStorage`, cache e, no futuro, service worker separados |
| 10 | Atalhos | `subir-financas.bat`, `migrar-do-app-antigo.bat` | o jar com o banco real; saem na I2 do plano de instalação (Menu Iniciar e bandeja no lugar) | o atalho "Cofre · Demonstração" do instalador, que roda o `deploy/demo.ps1` |

O único texto que cita o `pluggy.properties` fora desses pontos é a mensagem de erro do
`SyncConnectionUseCase` (sem leitura nenhuma).

---

## 2. Opções comparadas

### 2.1 De onde vêm os dados da demonstração

| Opção | Prós | Contras | Veredito |
|---|---|---|---|
| A. "Esconder valores" no app real | já existe | nomes, categorias, contrapartes, anotações, datas e percentuais continuam à mostra | não resolve |
| B. Cópia do banco real anonimizada | dados "de verdade" | qualquer sobra vaza (valor, data, ritmo, JSON dos registros de origem); anonimizar tudo é frágil | recusada |
| C. Banco pronto no repositório (`.db` ou SQL) | simples | datas paradas (a demo envelhece), quebra a cada migração, SQL passa por cima das invariantes (soma zero, lotes) | não |
| D. Semear pela API HTTP (roteiro de chamadas) | zero acoplamento | cada chamada é um lote (Atividade poluída); os fatos ainda precisam de uma fonte | não |
| E. `FakePluggy` (servidor HTTP) no código de produção | exercita até o `PluggyClient` | servidor falso no jar; acopla a demo ao formato HTTP do teste | não |
| **F. Gerador com semente + `DemoGateway` em processo + casos de uso** | passa pelo caminho real (tradutor, conciliação, âncoras, classificação ao fim do lote, histórico); soma zero por construção; datas relativas a hoje; "Sincronizar agora" funciona | código novo em `boot` (um gerador, um gateway, um semeador) | **recomendada** |

Na F, o gerador (`boot.domain.demo`, Java puro, TDD) produz a "vida" fictícia; o `DemoGateway`
(`boot.infra.demo`, implementa `sources.application.sync.SourceGateway`) a entrega no formato do Pluggy
e a traduz com o `PluggyTranslator`; o `SeedDemoUseCase` (`boot.application.demo`) conecta, sincroniza
e depois grava o cadastro num lote `ChangeCause.DEMO` desfazível, que reclassifica tudo, como a
migração do ADR-0022.

### 2.2 Como mostrar

| Opção | Como | Custo | Riscos | Veredito |
|---|---|---|---|---|
| **1. Na própria máquina** | o atalho "Cofre · Demonstração" abre `http://localhost:7321` numa janela InPrivate; presencial ou compartilhando **a janela** numa chamada | zero | baixo: errar a janela compartilhada (o Cofre real aberto ao lado); histórico e preenchimento do navegador (resolvido pelo InPrivate) | **recomendada (D1 + D2)** |
| 2. Rede local (celular do amigo) | a demo escuta em `0.0.0.0:7321`; o amigo abre `http://<ip-do-pc>:7321` | zero | liberar o `java.exe` inteiro no firewall abriria qualquer Java; a regra é só da porta 7321. O Cofre real já escuta só em `127.0.0.1` (I1 do plano de instalação) | opcional (D3) |
| 3. Túnel temporário (Tailscale Funnel, Cloudflare Tunnel) | URL pública apontando para a 7321 local | zero | abre um caminho de fora até a máquina; um erro de porta expõe o Cofre real; a URL pode circular | não recomendada |
| 4. Hospedado (Render, Fly.io, Koyeb e afins, plano grátis) | imagem com o jar e o perfil `demo` | grátis com limites (dorme, cold start de ~30 s do Spring, regras que mudam); pipeline de deploy a manter | qualquer um escreve nas telas (anotações, nomes, categorias) o que o próximo vê; abuso; exige reset periódico ou modo só leitura | fora do escopo; reavaliar se o usuário quiser um link para mandar |

---

## 3. Recomendação

1. **D1:** o perfil `demo` isolado, provado por um teste que sobe o app num processo filho com um
   `user.home` falso cheio de sentinelas e variáveis `PLUGGY_*`/`COFRE_DATA_DBPATH` apontando para
   elas, um `ProgramData\Domus` falso com as sentinelas do Cofre instalado, e uma armadilha HTTP no
   lugar do Pluggy. A demo sobe vazia na 7321, pelo atalho do Menu Iniciar, com a faixa
   "Demonstração".
2. **D2:** os dados fictícios pela opção F: 6 meses fechados + o mês corrente, semente fixa, datas
   relativas a hoje, pendências em "A classificar", recorrentes, extraordinários, um estorno, um
   reembolso, e o "Sincronizar agora" trazendo novidades.
3. Mostrar **na própria máquina** (opção 1). A **rede local** (D3) é opcional; o Cofre real já
   escuta só em `127.0.0.1` (I1 do plano de instalação). Nada público por agora.
4. Antes de mostrar o **repositório** a alguém (não a demo), limpar os dados reais que estavam nos
   docs (seção 4, item 7): as docs e os prints na #47; o código e os testes na #60.

---

## 4. Riscos de vazamento e mitigação

| # | Risco | Mitigação | Onde |
|---|---|---|---|
| 1 | A demo abrir o `cofre.db` real (por `COFRE_DATA_DBPATH`, `-Dcofre.data.db-path` ou engano) | caminho forçado pelo `DemoEnvironment` acima de tudo; guarda que recusa caminho fora do diretório da demo; o `demo.ps1` limpa a variável; teste com sentinela | D1 |
| 2 | A demo ler as credenciais e sincronizar com o Pluggy real (os dados reais entrariam no banco da demo) | `PluggyConfig` e `SyncScheduler` desligados por `cofre.pluggy.enabled=false`; o `demo.ps1` limpa `PLUGGY_*`; teste com armadilha HTTP e credenciais-sentinela | D1 |
| 3 | Backup ou relatório da migração gravados em `~/.financas` | backup segue o banco (diretório da demo); migração recusada no perfil | D1 |
| 4 | A demo semear dados fictícios no banco real | o semeador só existe no perfil `demo` e só roda num banco recém-criado no diretório da demo | D2 |
| 5 | Navegador: histórico, autocompletar da barra (digitar `localhost:8` sugere o Cofre real), abas abertas do Cofre real, extensões | o atalho abre a demo em janela **InPrivate** do Edge; compartilhar **a janela**, não a tela; a faixa "Demonstração" e o título da aba deixam claro qual é qual | D1 |
| 6 | Mesma origem compartilhando `localStorage`, cache HTTP ou service worker com o Cofre real | portas diferentes = origens diferentes (7320 × 7321); o PWA (ADR-0023) não pode guardar `/api` no service worker; a demo não se oferece para instalar como "Cofre" | D1, D3 |
| 7 | **Dados reais que já estão no repositório**: o handoff da R7 cita o nome de uma pessoa real (num favorecido e numa descrição do Pluggy) e contagens reais; o ADR-0022 tem contagens e nomes de categorias reais; os prints de `docs/prototipos/2/prints` e `docs/prototipos/3/prints` parecem mostrar valores do mês real de agosto/2026 | não mostrar o repositório a ninguém; PR `docs:` à parte para anonimizar os docs e trocar os prints (o histórico do Git mantém as versões antigas: o repositório tem de continuar privado) | docs anonimizadas e prints removidos ([#47](https://github.com/Arthur-Luciani/financas/issues/47)); código e testes: [#60](https://github.com/Arthur-Luciani/financas/issues/60) |
| 8 | Fixtures e nomes da demo parecidos com os reais | as fixtures do Pluggy já são anonimizadas ("… EXEMPLO"), mas a demo **não as reaproveita**: catálogo próprio de nomes inventados, banco fictício (o real revela o banco do usuário), revisado pelo usuário no PR da D2 | D2 |
| 9 | CPF/CNPJ fictícios que por acaso são de alguém | dígito verificador errado de propósito, com teste | D2 |
| 10 | Logs | o Cofre só loga no console (sem arquivo; `*.log` no `.gitignore`); a janela do Cofre real mostra o caminho do banco (com o usuário do Windows) e contagens de sincronização. Não compartilhar a janela do console; a demo loga só dados fictícios | D1 (nota no README) |
| 11 | Prints da demo | podem circular à vontade (dados fictícios); se forem para o README, saem da demo | — |
| 12 | Rede local expondo o Cofre real | o Cofre real só em `127.0.0.1` (I1 do plano de instalação); firewall só da 7321 | I1, D3 |

---

## 5. Relação com o PWA no celular (ADR-0023) e com o Cofre instalado (ADR-0025)

- **Origem e service worker:** o service worker e o cache são por origem. Demo (7321, local) e Cofre
  real (7320, local e pelo tailnet) nunca compartilham. O PWA não guarda `/api` no service worker
  (ADR-0023). A demo não registra o service worker ou usa um manifesto com outro nome ("Cofre ·
  Demonstração"), para não ser instalada no celular do amigo como se fosse o Cofre.
- **Celular do amigo:** a D3 (rede local) é o caminho mais curto. A demo **nunca** é servida pelo
  `tailscale serve`: o amigo não está no tailnet, e o tailnet é do Cofre real.
- **`127.0.0.1`:** feito na I1 do plano de instalação. Não há mais `fix` à parte para combinar.
- **Atalho e Java:** o atalho "Cofre · Demonstração" é criado pelo instalador (I2) e roda o `demo.ps1`
  do pacote como o usuário, com o runtime da versão no ar. O `demo.ps1` vive em `deploy/` e entra no
  `app.json` do Cofre como um atalho extra; o motor do Domus não sabe o que é uma demo.
- **Onde estão os dados reais:** em `C:\ProgramData\Domus\Cofre\dados` (banco, credenciais do Pluggy
  e o token do GitHub da atualização), legíveis só pelo serviço e por administradores. O `~/.financas`
  passa a ser do desenvolvimento, mas continua protegido pela guarda (pode haver a cópia em
  `antes-da-instalacao/`).

---

## 6. Perguntas em aberto

O usuário estava dormindo quando este estudo foi feito. Cada pergunta tem a opção recomendada, que é
a que o plano assume; a sessão da fase muda o plano se a resposta for outra.

| # | Pergunta | Recomendado (o plano assume) |
|---|---|---|
| 1 | Onde mostrar: na máquina, na rede local ou hospedado? | Na máquina (D1 + D2). Rede local opcional (D3). Hospedado, não por agora. |
| 2 | Porta da demo | *Resolvida pelo ADR-0025*: 7321, do bloco do Cofre na faixa do Domus. |
| 3 | Dados descartáveis a cada subida, persistentes entre subidas, ou botão "Recomeçar"? | Descartáveis a cada subida; recomeçar = fechar e abrir. Botão fica como pendência. |
| 4 | Quanto histórico e que "vida"? | 6 meses fechados + o mês corrente; uma pessoa fictícia que mora sozinha, salário mensal, aluguel, contas, duas assinaturas, mercado, restaurantes, transporte por app, academia, poupança, cartão (ignorado no mapa, como no uso real). Valores plausíveis, sem semelhança com os do usuário. |
| 5 | Banco e lojas com nomes reais (mais crível) ou inventados? | Inventados, sem marca real (o banco real revela onde o usuário tem conta). |
| 6 | A demo mostra a sincronização ("Sincronizar agora" traz novidades)? | Sim: um segundo retrato com o dia de hoje e os pendentes efetivados com outro id. |
| 7 | O cadastro da demo entra como um lote só, com causa própria? | Sim, `ChangeCause.DEMO` ("Dados da demonstração"), desfazível: desfazer mostra tudo voltando para "A classificar". |
| 8 | Abrir a demo em janela InPrivate automaticamente? | Sim, Edge InPrivate (vem no Windows 11), pelo atalho do Menu Iniciar. |
| 9 | Fazer o Cofre real escutar só em `127.0.0.1`? | *Resolvida pelo ADR-0025*: feito na I1 do plano de instalação. |
| 10 | Limpar os dados reais que já estão nos docs (handoff da R7, ADR-0022, prints do protótipo)? | Sim, num PR `docs:` à parte; o repositório continua privado (o histórico guarda as versões antigas). |
| 11 | Congelar "hoje" (`cofre.demo.today`) para prints reproduzíveis? | Não agora: datas sempre relativas ao dia real. Pendência. |
| 12 | Perfil no mesmo jar, ou outro jar/classe de entrada? | Perfil no mesmo jar. |
| 13 | Listar a demo na tabela de `docs/plan/README.md`? | Sim, uma linha com o link para esta pasta. *(Feito na reorganização das docs, #45.)* |

## Convenções

As de [`docs/plan/processo.md`](../processo.md): uma branch por fase (`feat/d1-perfil-demo`), PR com squash merge,
título com a fase entre parênteses (`feat: perfil de demonstração isolado (D1)`), domínio em TDD,
fluxos via HTTP com SQLite dedicado, checklist, critério de pronto, handoff e a tabela de status
**desta pasta** atualizados no PR da fase. O ADR-0024 passa a "Aceito" no PR da D1 (com o que a
sessão mudar).
