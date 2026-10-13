# Plano: o Cofre instalado (serviço, bandeja e atualização pelo app)

Trocar o `subir-financas.bat` por um Cofre instalado como o Stemma: um `.exe` que instala e atualiza,
um serviço do Windows que sobe sem login, um ícone na bandeja e, por fim, a atualização com um toque
no app. As decisões estão no [ADR-0025](../../adr/0025-servico-instalador-e-atualizacao.md)
(proposto). O processo e os testes são os da reescrita
([ADR-0015](../../adr/0015-reescrita-lado-a-lado-testes-e-processo.md)), em menor escala: três fases,
cada uma numa sessão.

É o **primeiro plano a executar**: o do PWA (ADR-0023) e o da demonstração (ADR-0024) dependem de como
o Cofre roda (ver [Relação com os outros planos](#relação-com-os-outros-planos)).

## Status

| Fase | Arquivo | Depende de | Status |
|---|---|---|---|
| I1 Serviço do Windows (por script) | [I1-servico.md](I1-servico.md) | — | ⬜ |
| I2 Instalador e bandeja | [I2-instalador-e-bandeja.md](I2-instalador-e-bandeja.md) | I1 | ⬜ |
| I3 Atualizar pelo app | [I3-atualizar-pelo-app.md](I3-atualizar-pelo-app.md) | I2 | ⬜ |

Legenda: ⬜ não iniciada · 🟡 em andamento · ✅ concluída · ⛔ bloqueada

## Dependências

```mermaid
flowchart LR
    I1[I1 Serviço por script] --> I2[I2 Instalador e bandeja] --> I3[I3 Atualizar pelo app]
    I1 --> M1[PWA: M1 sem bind e filtro]
    I2 --> D1[Demo: D1 com atalho no Menu Iniciar]
```

A I1 já deixa o Cofre sempre no ar (instalado por um script de administrador). A I2 põe a cara de app
(instalador, bandeja, release). A I3 fecha o ciclo das versões. Depois da I1, a M1 do PWA pode correr
em paralelo (ela mexe no `front/` e em filtros do `boot.web` que não se cruzam com o motor).

## O que muda para o usuário

| Hoje | Depois |
|---|---|
| Abrir o `subir-financas.bat`; janela de console aberta | O Cofre sobe com o Windows, mesmo sem login; ícone perto do relógio |
| `java` de um JDK num caminho fixo | Java próprio dentro de cada versão (`jlink`) |
| Jar de `back/target` (o `mvn clean` quebra com ele em uso) | Jar em `C:\Program Files\Cofre\versoes\vX.Y.Z` |
| Dados e credenciais em `~/.financas`, legíveis por qualquer processo do usuário | `C:\ProgramData\Cofre\dados`, só o serviço e administradores |
| Escuta em todas as interfaces, sem login | Só `127.0.0.1`, filtro de `Host`; o celular pelo `tailscale serve` |
| Atualizar = `git pull` + `mvn install` | `Cofre-Setup-vX.Y.Z.exe` da Release (I2); um toque no app (I3) |
| Desenvolvimento e uso real no mesmo banco e porta | Uso real na 8081 com `ProgramData`; back de dev na 8091 com `~/.financas` |

## Reaproveitado do Stemma e diferenças

| Assunto | Stemma | Cofre |
|---|---|---|
| Serviço | WinSW, LocalSystem | WinSW, **conta virtual `NT SERVICE\cofre`** (LocalSystem de reserva) |
| Pastas | tudo em `C:\stemma` + `D:\stemma-data` | programa em `C:\Program Files\Cofre`, dados em `C:\ProgramData\Cofre` |
| Versões guardadas | 3, com junction `current` | **2**, sem junction (o WinSW aponta para a pasta da versão) |
| Ferramentas e caches | uv, Python, FFmpeg, Deno, cache do uv com hardlinks | **nenhum**: um runtime `jlink` por versão |
| Downloads | ficam em `<raiz>\downloads` até a próxima | apagados no fim de cada atualização |
| Logs | rotação por arquivo | rotação **com teto total** (50 MB do app) |
| Instalador | Inno Setup + motor PowerShell, `##STAGE`/`##PROGRESS` | o mesmo desenho; porte do motor, sem a parte de ferramentas e cache |
| Tailscale | instala o MSI se faltar, liga o `serve` | só detecta; liga o `serve` se já estiver pronto; 443 se livre, senão 8443 |
| Bandeja | `ContextMenuStrip` escuro + janela do QR (grandes no monitor de 27") | **menu nativo do Windows** (escala por monitor) e QR **no navegador** (`/celular`) |
| Parar/Iniciar | pede administrador | sem UAC (direito de iniciar/parar o serviço dado aos usuários interativos) |
| Atualizar pelo app | API pública do GitHub, estado no banco | **token fino** (repositório privado), estado num arquivo em `ProgramData` |
| Release | zip + instalador | jar (já existe) + instalador com o runtime |

Pegadinhas do Stemma que valem aqui:
- o instalador elevado enxerga o perfil do administrador, que pode não ser o do usuário (a cópia de
  `~/.financas` precisa do usuário original);
- a tarefa de atualização como SYSTEM não abre janela na sessão do usuário (`/NOTRAY` e uma tarefa
  `\Cofre\Bandeja` para reabrir o ícone);
- um ensaio na mesma porta ou no mesmo `tailscale serve` da instalação real derruba a real no
  desinstalar (por isso `/ROOT=`, `/DATAROOT=`, `/SERVICEID=` e `/PORT=` separados);
- `Stop-Service` com o Java ainda gravando: encerramento gracioso e `stoptimeout` do WinSW.

## Espaço em disco (orçamento)

O usuário teve no Stemma versões e caches comendo o disco. Aqui o teto é fixo e conferido em teste
(ADR-0025, item 5):

| O quê | Regra | Teto |
|---|---|---|
| Versões | a no ar + a anterior | meta ≤ 300 MB (medido na I1) |
| Downloads | apagados no fim de cada atualização | 0 em repouso |
| `tmp` | limpo a cada subida | ~5 MB |
| Logs | 10 MB por arquivo, 50 MB e 14 dias no total; WinSW 3 arquivos; instalador 10 | ≤ 70 MB |
| Backups | 5 antes de migrar + 3 antes de atualizar | ~8 × o banco |
| Caches, ferramentas, hardlinks | nenhum | 0 |

Instalador acima de 120 MB reprova no CI. Os testes do motor fazem três atualizações seguidas e
conferem que sobram 2 versões, `downloads` vazia e 3 backups de atualização.

## Convenções de todas as fases

- O [prompt padrão](../prompt-de-sessao.md) vale com o caminho `docs/plan/instalacao/<FASE>.md`; a
  tabela de status a atualizar é a **deste** README.
- Uma branch por fase (`feat/i1-servico`), PR com squash merge, título em Conventional Commits com a
  fase entre parênteses (`feat: Cofre como serviço do Windows (I1)`).
- **Motor em PowerShell** (`deploy/CofreDeploy.psm1`), compatível com o Windows PowerShell 5.1 (o que
  vem no Windows), com testes **Pester** no job Windows do CI. Funções pequenas e puras onde der
  (escolher versões a apagar, porta livre, montar a configuração do WinSW), testadas sem serviço.
- Back: testes de fluxo (`FlowTest`, SQLite dedicado). Nenhum teste chama o GitHub, o Pluggy ou o
  Tailscale. Contexto de teste novo repete as propriedades do `FlowTest`.
- **Ensaio no PC de verdade** em toda fase, registrado no handoff: primeiro numa instalação paralela
  (`/ROOT=… /DATAROOT=… /SERVICEID=cofre-ensaio /PORT=8181`), depois na real.
- Nada de dado real no repositório: nem o banco, nem o token, nem prints com valores.
- Toda fase termina com: checklist marcado, critério de pronto verificado, CI verde, **handoff**
  preenchido e esta tabela atualizada, tudo no PR da fase.
- Item fora do escopo descoberto → "Pendências descobertas" do handoff, não implementar.
- Ao terminar a I2: `docs/operacao.md` (novo) entra na tabela "Onde está cada coisa" do `CLAUDE.md`, os
  comandos e a seção de dados pessoais do `CLAUDE.md` mudam, e este plano entra no
  `docs/plan/README.md` da raiz (este PR não mexe nesses arquivos, para não conflitar com os outros
  PRs abertos).

## Riscos acompanhados

| Risco | Onde é tratado |
|---|---|
| A conta virtual não funcionar com o WinSW, o Java, o `ProgramData` ou a rede | I1, primeiro item (verificar antes de tudo); plano B: LocalSystem |
| O runtime `jlink` sem um módulo que só falta em produção | I1: CI sobe o jar com o runtime no Windows e espera o `/api/health` |
| Perder dados na cópia de `~/.financas` | I1: `integrity_check` + contagens antes de mover o original; o original vai para `antes-da-instalacao/`, nunca é apagado pelo script |
| Instalador elevado olhando o perfil errado | I1/I2: o usuário original é passado ao motor; se não achar, pergunta a pasta |
| Serviço parado no meio de uma sincronização ou de uma escrita | I1: `server.shutdown: graceful`, Ctrl+C do WinSW, `stoptimeout`; conferido no ensaio |
| Atualização que quebra o banco | I2: backup com o serviço parado e volta automática; `/SIMULATEFAILURE` |
| Espaço crescendo com o tempo | Todas: orçamento acima, testado no Pester |
| Bandeja com tamanho errado em monitores com escalas diferentes | I2: menu nativo + QR no navegador; conferido no notebook e no monitor de 27" |
| Token do GitHub vazado ou vencido | I3: escopo mínimo (só leitura, um repositório), arquivo protegido, aviso de token recusado |
| A conta virtual não poder disparar a tarefa de atualização | I3, primeiro item; plano B: tarefa que reage a um arquivo de pedido |
| `tailscale serve` por cima do Stemma | I2: nunca toma a 443 de outro app; o desinstalador só desliga o que aponta para o Cofre |
| Desenvolvimento brigando com o Cofre instalado | I1: back de dev na 8091 com `~/.financas` |

## Perguntas em aberto

Cada uma com a opção recomendada, que o plano assume até o usuário dizer o contrário.

1. **Conta do serviço.** **Recomendado: conta virtual `NT SERVICE\cofre`**, verificada no início da I1.
   Alternativa: LocalSystem, como o Stemma (funciona com certeza, com mais privilégio que o necessário).
2. **Onde fica o programa.** O usuário pediu `ProgramData`. **Recomendado: dados em
   `C:\ProgramData\Cofre` e programa em `C:\Program Files\Cofre`.** `Program Files` já é protegido
   pelo Windows, e em `ProgramData` qualquer usuário pode criar arquivos, então o motor teria de
   blindar a pasta. Alternativa: tudo em `ProgramData\Cofre`, com a pasta do programa protegida pelo
   motor, como o Stemma fez com `C:\stemma`.
3. **Releases com o repositório privado.** **Recomendado: token fino do GitHub, só leitura, só do
   `financas`**, guardado em `ProgramData\Cofre\dados`. Alternativas: um repositório público só com os
   instaladores (o jar se descompila); ou não ter atualização pelo app (só o `.exe` à mão).
   Validade do token: a mais longa que o GitHub permitir. O app avisa quando o GitHub recusar o token.
4. **Atualizar sozinho?** **Recomendado: não. O app avisa e atualiza com um toque.** Alternativa:
   atualizar sozinho de madrugada, se o PC estiver ligado (fica fácil de ligar depois, porque a tarefa
   é a mesma).
5. **Quantas versões guardar.** **Recomendado: 2** (a no ar e a anterior). Alternativa: 1 (a anterior só
   existe durante a atualização; a volta manual passa a ser reinstalar o `.exe` antigo).
6. **O que fazer com `~/.financas` depois da cópia.** **Recomendado: mover o `cofre.db`, os `-wal`/`-shm`
   e o `pluggy.properties` para `~/.financas/antes-da-instalacao/`**, e o fim do instalador diz que
   podem ser apagados depois de conferir o Cofre instalado. O back de desenvolvimento começa com um
   banco vazio (ou com os dados fictícios da demo, quando a D2 existir). Alternativa: deixar uma cópia
   dos dados reais como banco de desenvolvimento (fica fora da proteção).
7. **Portas.** **Recomendado: 8081 o Cofre instalado, 8082 a demo (ADR-0024), 8091 o back de dev**
   (o `npm start` faz proxy para a 8091). Alternativa: dev na 8081 com o serviço parado.
8. **Menu da bandeja.** **Recomendado: menu nativo do Windows**, como o do Tailscale, que se ajusta
   sozinho a cada monitor (escuro se o Windows estiver escuro). Alternativa: o menu escuro desenhado do
   Stemma, com a escala calculada pelo monitor a cada abertura (mais código para manter).
9. **Tailscale pelo instalador.** **Recomendado: só detectar e ligar o `serve`** (o Tailscale já está
   no PC por causa do Stemma). Alternativa: instalar o MSI se faltar, como o Stemma.
10. **Parar e Iniciar pela bandeja sem pedir administrador.** **Recomendado: sim** (só iniciar e parar;
    mudar a configuração do serviço continua exigindo administrador). Alternativa: UAC a cada clique,
    como o Stemma.
11. **`migrar-do-app-antigo.bat`.** A migração do app antigo já foi feita no corte (R7)?
    **Recomendado: se sim, o `.bat` sai na I2**, junto com o `subir-financas.bat`. O código da migração
    (`MigrateFromV0Runner`) fica.
12. **Backup diário** (era a pergunta 7 do plano do PWA). **Recomendado: opcional na I1**: com o
    serviço sempre no ar, uma cópia por dia (`DatabaseBackup`), guardando 7, em `dados\backups\diario`.
    O teto é ~7 × o banco. Alternativa: deixar para depois.

## Relação com os outros planos

Estes ajustes são feitos nos PRs de cada plano depois que este for aceito:

**PWA (ADR-0023, `docs/plan/mobile/`)**
- O item 4 do ADR (tarefa agendada) é substituído por este ADR. A **M2 sai do plano**: "sempre no ar",
  o jar fora de `back/target`, os logs e a energia são cobertos pela I1 e pela I2. A parte de energia
  ("nunca suspender na tomada") vai para o `docs/operacao.md` da I2.
- **Saem da M1**: o `server.address: 127.0.0.1` e o filtro de `Host` (vêm para a I1), e o
  `tailscale serve` à mão (o instalador liga, I2). Ficam na M1: `no-store`, `ngsw`, manifest, ícones,
  fontes, aviso de versão e "sem conexão".
- O item 6 do ADR deixa de listar instalador, bandeja e atualização pelo app como "fora".
- A página `/celular` (QR) da I2 serve também ao PWA. A M1 não precisa de outro QR.
- A pergunta 6 do PWA (desenvolvimento com o Cofre sempre no ar) é respondida pela pergunta 7 daqui.

**Demonstração (ADR-0024, `docs/plan/demo/`)**
- O isolamento (`DemoEnvironment`, `cofre.pluggy.enabled=false`, teste com sentinelas) não muda.
- O `demo-cofre.bat` com o JDK fixo vira o atalho **"Cofre · Demonstração"** no Menu Iniciar (e um item
  na bandeja), criado pelo instalador quando a D1 existir. Ele roda o `java.exe` do runtime da versão
  no ar, como o usuário (não como o serviço), com o banco em `%TEMP%\cofre-demo`, na 8082, numa janela
  InPrivate.
- As sentinelas do teste de isolamento passam a cobrir também `ProgramData\Cofre\dados` (o banco real
  sai de `~/.financas`) e o `atualizacao.properties` (token do GitHub).
- O `fix` do `127.0.0.1` que a D3 pedia já vem na I1.

## Depois deste plano

- Atualizar sozinho de madrugada (pergunta 4), se o um toque se mostrar repetitivo.
- Servidor caseiro (notebook com Ubuntu): o mesmo jar e o mesmo runtime, com systemd no lugar do WinSW.
- Assinatura de código do instalador, se o aviso do SmartScreen incomodar.
