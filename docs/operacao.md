# Operação: o Cofre instalado

Como o Cofre roda instalado no PC (ADR-0025): um serviço do Windows, com Java próprio, dados em
`ProgramData`, só em `127.0.0.1`. Nesta fase (I1) a instalação e a atualização são por scripts de
administrador; a I2 troca os scripts por um instalador `.exe` com ícone na bandeja e completa este
documento.

## Instalado × desenvolvimento

| | Instalado | Desenvolvimento |
|---|---|---|
| Porta | **7320** (faixa do Domus) | 8081 (back), 4200 (`npm start`) |
| Banco e credenciais | `C:\ProgramData\Domus\Cofre\dados` | `~/.financas` |
| Java | o runtime `jlink` da versão | o JDK 25 do `JAVA_HOME` |
| Jar | `C:\Program Files\Domus\Cofre\versoes\vX.Y.Z\cofre.jar` | `back/target/financas.jar` |
| Log | `C:\ProgramData\Domus\Cofre\logs\cofre.log` | console |
| Backup diário | ligado (7 dias) | desligado |

Os dois não dividem porta nem banco: o `mvn clean install` roda com o serviço no ar, e o back de
desenvolvimento sobe na 8081 sem mexer nele. Depois da instalação, o `~/.financas` fica sem banco (os
originais vão para `~/.financas/antes-da-instalacao/`): o desenvolvimento começa com um banco vazio.

## Faixa de portas do Domus

O Windows não reserva porta para um app comum; a reserva é esta convenção (ADR-0025, item 11). O
instalador confere e para se a porta do app estiver ocupada, em vez de escolher outra.

| Porta | Uso |
|---|---|
| 7300–7309 | o próprio Domus (um hub, se vier) |
| 7310–7319 | Stemma (quando migrar) |
| 7320 | Cofre |
| 7321 | Cofre · demonstração (ADR-0024) |
| 7322–7328 | reservadas ao Cofre |
| 7329 | ensaio do instalador do Cofre |
| 7330–7399 | próximos apps |

Conferido em 2026-10-14: nenhuma exclusão do Windows (`netsh int ipv4 show excludedportrange
protocol=tcp`) na faixa, e a faixa dinâmica começa em 49152.

## Pastas

```
C:\Program Files\Domus\Cofre\      só administradores alteram; o serviço lê
  versoes\vX.Y.Z\                  cofre.jar + runtime\ (no máximo 2 versões: a no ar e a anterior)
  setup\                           cofre.exe (WinSW) + cofre.xml, o motor (DomusDeploy.psm1, setup.ps1), app.json
  install.json                     versão no ar, a anterior, conta do serviço, porta
C:\ProgramData\Domus\
  apps\cofre.json                  registro do app no Domus (Usuários só leem)
  Cofre\                           sem herança: SYSTEM e Administradores; Usuários leem
    dados\                         cofre.db, pluggy.properties; nem Usuários leem; o serviço modifica
      backups\                     os de antes de migrar (5), diario\ (7), antes-de-atualizar\ (3),
                                   antes-de-voltar\ (3)
    logs\                          cofre.log (10 MB por arquivo, 50 MB e 14 dias no total),
                                   cofre.out/err.log do WinSW (3), instalador\ (os 10 últimos)
    tmp\                           java.io.tmpdir, limpo a cada subida
    atualizacao\                   da I3
    downloads\                     só durante uma atualização
```

O serviço roda com a conta virtual `NT SERVICE\cofre`, que só tem o que recebe: modificar `dados`,
`logs`, `tmp` e `atualizacao`, e ler o programa. Abrir o banco à mão (DB Browser, `sqlite3`) pede
administrador.

## Montar uma versão

No PowerShell, na raiz do repositório:

```powershell
cd back; mvn -B package -DskipTests; cd ..       # o jar (com o front)
.\installer\build-runtime.ps1                     # build\runtime (jlink, ~53 MB)
.\installer\package.ps1                           # build\cofre-vX.Y.Z (jar + runtime, ~89 MB)
.\installer\smoke-test.ps1                        # sobe na 7329 com o runtime e confere o health
```

A lista de módulos do runtime está em `installer/runtime-modules.txt` (como foi tirada e por que cada
módulo extra entra está no próprio arquivo).

## Instalar (uma vez)

Num PowerShell **como administrador**, com o Cofre de desenvolvimento fechado:

```powershell
.\deploy\install.ps1
```

Ele confere a porta 7320, cria as pastas com as permissões, copia a versão mais nova de `build\`, traz
o `cofre.db` e o `pluggy.properties` de `~/.financas` (confere o banco copiado com o original pelo
`verificar-banco` do jar e só então move os originais para `~/.financas/antes-da-instalacao/`), registra
o serviço, sobe e espera o `/api/health`. O log da instalação fica em `logs\instalador\`.

Depois: `http://localhost:7320`.

## Atualizar e voltar versão

```powershell
.\deploy\update.ps1 -PackageDir build\cofre-v1.1.0                    # atualizar
.\deploy\update.ps1 -PackageDir build\cofre-v1.1.0 -SimulateFailure   # testar a volta
.\deploy\update.ps1 -Rollback                                         # voltar para a anterior
```

A atualização copia a versão nova para `versoes\`, para o serviço, copia o banco para
`backups\antes-de-atualizar\`, aponta o serviço para a nova, sobe e espera o health com a versão nova.
Se não subir, restaura o banco, volta para a anterior e apaga a nova. Só depois do sucesso a versão mais
velha sai (ficam a no ar e a anterior). Voltar versão restaura o banco do backup feito na anterior,
porque uma migração da nova pode ter mudado o banco: o que foi feito depois da atualização não volta
junto, mas o banco de antes da volta fica guardado em `backups\antes-de-voltar\`.

## Parar, iniciar, logs

```powershell
Stop-Service cofre       # ou: .\deploy\setup.ps1 -Mode Stop -Console
Start-Service cofre
Get-Content "C:\ProgramData\Domus\Cofre\logs\cofre.log" -Tail 50 -Wait   # como administrador
```

Parar manda Ctrl+C ao Java (o WinSW), e o Spring encerra com graça: a requisição em andamento termina, e
uma sincronização interrompida é desfeita pela transação do banco. Parar não muda o início automático: o
Cofre volta no próximo boot. O serviço sobe sem login (início automático atrasado) e reinicia se cair
(10 s, 30 s, depois a cada 60 s).

## Desinstalar

```powershell
.\deploy\setup.ps1 -Mode Uninstall -Console              # mantém C:\ProgramData\Domus\Cofre
.\deploy\setup.ps1 -Mode Uninstall -Console -RemoveData  # apaga também os dados
```

## Ensaio paralelo

Para testar o motor sem tocar na instalação real, com outro serviço, outras pastas e a porta de ensaio:

```powershell
.\deploy\install.ps1 -Root C:\DomusEnsaio\Programa -DataRoot C:\DomusEnsaio\Dados\Cofre `
  -ServiceId cofre-ensaio -Port 7329 -UserProfile C:\DomusEnsaio\perfil
.\deploy\update.ps1 -Root C:\DomusEnsaio\Programa -DataRoot C:\DomusEnsaio\Dados\Cofre `
  -ServiceId cofre-ensaio -Port 7329 -PackageDir build\cofre-v1.0.1
.\deploy\setup.ps1 -Mode Uninstall -Console -Root C:\DomusEnsaio\Programa `
  -DataRoot C:\DomusEnsaio\Dados\Cofre -ServiceId cofre-ensaio -Port 7329 -RemoveData
```

## Testes do motor

`deploy/tests/DomusDeploy.Tests.ps1`, com Pester 5 no Windows PowerShell 5.1, **como administrador**
(os testes de ACL pulam sem elevação):

```powershell
Invoke-Pester deploy/tests
```

Os testes não instalam serviço nem chamam a rede: o que fala com o Windows é substituído por `Mock`.
