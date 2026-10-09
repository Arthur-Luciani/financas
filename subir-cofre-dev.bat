@echo off
chcp 65001 >nul
setlocal

rem Arquivo em UTF-8 (chcp 65001), para os acentos das mensagens.
rem App novo (CofreApplication, reescrita em partida dobrada) em desenvolvimento, na porta 8082
rem com o ~/.financas/cofre.db. Usa o mesmo jar do app atual: o PropertiesLauncher do Spring Boot
rem sobe outra classe de entrada (loader.main) sem mudar o jar.

set "JAVA_EXE=C:\Users\Dell\.jdks\temurin-25.0.2\bin\java.exe"
set "JAR=%~dp0back\target\financas.jar"
set "PORT=8082"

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
    echo Algo já está rodando na porta %PORT%.
) else (
    echo Subindo o Cofre novo na porta %PORT%...
    start "cofre-dev" "%JAVA_EXE%" --enable-native-access=ALL-UNNAMED -cp "%JAR%" -Dloader.main=dev.financas.boot.CofreApplication org.springframework.boot.loader.launch.PropertiesLauncher
    echo Aguardando o servidor subir...
    timeout /t 6 /nobreak >nul
)

start "" http://localhost:%PORT%/api/health
