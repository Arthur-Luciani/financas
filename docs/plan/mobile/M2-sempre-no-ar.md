# M2 — Sempre no ar no PC

## Objetivo
O Cofre sobe sozinho com o PC e continua no ar, para o celular não depender de alguém ter aberto o
`subir-financas.bat`; o desenvolvimento no mesmo PC continua funcionando. Decisão:
[ADR-0023](../../adr/0023-cofre-no-celular-pwa-pelo-tailscale.md), item 4.

## Antes de começar
1. **Verificar o risco principal**: uma tarefa agendada da conta do usuário, **na inicialização do
   sistema, sem login e sem guardar senha** (`New-ScheduledTaskPrincipal -LogonType S4U`), sobe o
   `javaw` com o `user.home` certo (`C:\Users\<usuário>`, o mesmo `~/.financas`) e alcança a internet
   (o Pluggy)? Teste com uma tarefa temporária que roda `java -XshowSettings:properties -version` e
   grava a saída num arquivo, e depois com o jar numa porta e banco temporários (sem credenciais:
   `cofre.pluggy.sync.enabled=false`). Registrar se criar a tarefa S4U pede administrador.
   Se não funcionar, cair para a tarefa **no logon** (o Cofre só sobe depois do login) e registrar no
   handoff.
2. Ler o handoff da M1 e o `docs/operacao.md`.

## Escopo
- **Jar fora do `target`**: o jar em uso fica em `~/.financas/app/cofre.jar` (e o anterior em
  `~/.financas/app/cofre-anterior.jar`). O `mvn clean install` não esbarra mais no jar travado.
- **`instalar-cofre.bat`** (raiz; casca fina sobre um `.ps1` em `scripts/`, se a lógica pedir):
  1. confere o JDK 25 e o `back/target/financas.jar`;
  2. registra ou atualiza a tarefa `\Cofre\Cofre`: `javaw.exe --enable-native-access=ALL-UNNAMED -jar
     ~/.financas/app/cofre.jar --logging.file.name=~/.financas/logs/cofre.log`, conta do usuário (S4U
     ou logon, pela verificação), sem limite de execução (o padrão é 72 h), reinício na falha (a cada
     1 min, algumas vezes), sem a condição "só na tomada", uma instância só;
  3. para a tarefa (`schtasks /end`; o SQLite em WAL aguenta), guarda o jar anterior, copia o novo,
     inicia a tarefa;
  4. espera o `/api/health` responder com a versão do jar novo (até ~1 min); se não responder, volta o
     jar anterior, sobe e avisa. Se a versão nova tiver migrado o banco, a volta do banco é manual
     (o backup `cofre-…-antes-V<n>.db` já existe; passo a passo no `docs/operacao.md`).
- **`subir-financas.bat`**: com a tarefa registrada, só garante que ela está rodando
  (`schtasks /run` se não estiver) e abre o navegador; sem a tarefa, sobe como hoje.
- **Log em arquivo** com rotação (`logging.logback.rollingpolicy.max-file-size` e `max-history`),
  em `~/.financas/logs/`.
- **Sincronização**: nada muda. A da subida e a de hora em hora (`cofre.pluggy.sync`) passam a rodar o
  dia todo, o que deixa o celular com os dados do dia sem tocar em nada.
- **Energia**: documentar no `docs/operacao.md` que o PC dormindo ou desligado tira o Cofre do celular, e
  como ajustar o plano de energia ("nunca suspender na tomada"). A mudança é do usuário; o script não
  mexe nisso.
- **Desenvolvimento** (pergunta em aberto 6): `docs/operacao.md` explica que o `npm start` fala com o da
  8081 e que, para rodar o back de desenvolvimento, para-se a tarefa (`schtasks /end /tn \Cofre\Cofre`)
  e depois `instalar-cofre.bat` (ou `schtasks /run`).
- **Opcional, se couber (pergunta em aberto 7): backup diário.** Um agendamento no `boot.infra`
  (`@Scheduled` com o `Clock`) que, uma vez por dia, faz o `VACUUM INTO` do `DatabaseBackup` em
  `~/.financas/backups/diario/` (pasta em `cofre.backup.daily.dir`), guardando os 7 mais recentes, fora
  da limpeza dos backups de schema. Desligado nos testes, como o agendador do Pluggy.
- `docs/operacao.md`: instalar, atualizar, parar e iniciar, logs, voltar versão, energia, desenvolvimento.
  `README.md` aponta para ele.

**Testes**
- Back (se o backup diário entrar): o agendamento com `Clock` fixo grava um arquivo por dia, guarda 7 e
  não toca nos backups de schema; desligado no `FlowTest` e no `UndoPropertyTest`.
- Scripts: sem framework novo (o Stemma usou Pester; aqui o script é curto). Ensaio manual registrado no
  handoff: instalar do zero, atualizar com o Cofre no ar, falha simulada (um jar que não sobe) com a
  volta do anterior, `mvn clean install` com o Cofre no ar, reiniciar o PC.

## Fora do escopo
Serviço do Windows, instalador `.exe`, ícone na bandeja, atualizar pelo app, baixar o jar da GitHub
Release (o jar vem do build local; pode virar um parâmetro depois), servidor caseiro, backup na nuvem
além de apontar a pasta.

## Checklist
- [ ] verificação da tarefa S4U (ou decisão pelo logon) registrada
- [ ] `instalar-cofre.bat`: tarefa, cópia do jar, espera do `/api/health`, volta do anterior
- [ ] `subir-financas.bat` usando a tarefa quando ela existe
- [ ] log em arquivo com rotação
- [ ] `docs/operacao.md` (instalar, atualizar, parar, logs, voltar versão, energia, desenvolvimento)
- [ ] (opcional) backup diário + teste
- [ ] ensaio manual completo no handoff

## Critério de pronto
- Depois de reiniciar o PC (sem fazer login, se a S4U funcionou), o celular abre o Cofre pelo app
  instalado, com a sincronização da subida feita.
- `mvn clean install` com o Cofre no ar passa; `instalar-cofre.bat` troca a versão e o
  `/api/health` mostra a nova; com um jar quebrado, o anterior volta sozinho.
- O `subir-financas.bat` continua abrindo o Cofre no navegador do PC.
- CI verde.

## Handoff

**Feito**
- 

**Critério de pronto, verificado**
- 

**Decisões**
- 

**Pegadinhas**
- 

**Pendências descobertas**
- 
