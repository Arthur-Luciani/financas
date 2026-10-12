@echo off
chcp 65001 >nul
setlocal

rem Arquivo em UTF-8 (chcp 65001), para os acentos das mensagens.
rem Migra o cadastro do app antigo (~/.financas/financas.db) para o Cofre (~/.financas/cofre.db), uma
rem vez só (R7, ADR-0022): categorias, favorecidos, regras e recorrentes ignorados, num lote que se
rem desfaz na Atividade. Faz o backup do cofre.db antes e grava o relatório em
rem ~/.financas/migracao-v0-<data>.txt. O financas.db só é lido.
rem
rem Antes: feche o Cofre (o banco não pode estar em uso) e sincronize o Pluggy pelo menos uma vez.

set "JAVA_EXE=C:\Users\Dell\.jdks\temurin-25.0.2\bin\java.exe"
set "JAR=%~dp0back\target\financas.jar"
set "V0_DB=%USERPROFILE%\.financas\financas.db"

if not exist "%JAVA_EXE%" (
    echo JDK 25 não encontrado em "%JAVA_EXE%".
    pause
    exit /b 1
)

if not exist "%JAR%" (
    echo Jar não encontrado em "%JAR%".
    echo Rode "mvn install" dentro de back\ antes de usar este atalho.
    pause
    exit /b 1
)

if not exist "%V0_DB%" (
    echo Banco do app antigo não encontrado em "%V0_DB%".
    pause
    exit /b 1
)

netstat -ano | findstr ":8081" | findstr "LISTENING" >nul
if %errorlevel%==0 (
    echo O Cofre está rodando na porta 8081: feche-o antes de migrar.
    pause
    exit /b 1
)

"%JAVA_EXE%" --enable-native-access=ALL-UNNAMED -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar "%JAR%" --spring.main.web-application-type=none --cofre.pluggy.sync.enabled=false "--cofre.migration.v0-db=%V0_DB%"
pause
