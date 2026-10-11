@echo off
chcp 65001 >nul
setlocal

rem Arquivo em UTF-8 (chcp 65001), para os acentos das mensagens.
rem Sobe o Cofre (o jar do "mvn install") na porta 8081, com o ~/.financas/cofre.db.

set "JAVA_EXE=C:\Users\Dell\.jdks\temurin-25.0.2\bin\java.exe"
set "JAR=%~dp0back\target\financas.jar"
set "PORT=8081"

if not exist "%JAVA_EXE%" (
    echo JDK 25 não encontrado em "%JAVA_EXE%".
    echo Ajuste o caminho no topo deste arquivo se o JDK foi movido ou reinstalado.
    pause
    exit /b 1
)

if not exist "%JAR%" (
    echo Jar não encontrado em "%JAR%".
    echo Rode "mvn install" dentro de back\ antes de usar este atalho.
    pause
    exit /b 1
)

netstat -ano | findstr ":%PORT%" | findstr "LISTENING" >nul
if %errorlevel%==0 (
    echo O Cofre já está rodando na porta %PORT%.
) else (
    echo Subindo o Cofre...
    start "cofre" "%JAVA_EXE%" --enable-native-access=ALL-UNNAMED -jar "%JAR%"
    echo Aguardando o servidor subir...
    timeout /t 6 /nobreak >nul
)

start "" http://localhost:%PORT%/
