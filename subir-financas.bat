@echo off
setlocal

set "JAVA_EXE=C:\Users\Dell\.jdks\temurin-25.0.2\bin\java.exe"
set "JAR=%~dp0back\target\financas.jar"
set "PORT=8081"

if not exist "%JAVA_EXE%" (
    echo JDK 25 nao encontrado em "%JAVA_EXE%".
    echo Ajuste o caminho no topo deste arquivo se o JDK foi movido/reinstalado.
    pause
    exit /b 1
)

if not exist "%JAR%" (
    echo Jar nao encontrado em "%JAR%".
    echo Rode "mvn clean install" dentro de back\ antes de usar este atalho.
    pause
    exit /b 1
)

netstat -ano | findstr ":%PORT%" | findstr "LISTENING" >nul
if %errorlevel%==0 (
    echo Para onde foi ja esta rodando na porta %PORT%.
) else (
    echo Subindo o Para onde foi...
    start "financas" "%JAVA_EXE%" --enable-native-access=ALL-UNNAMED -jar "%JAR%"
    echo Aguardando o servidor subir...
    timeout /t 6 /nobreak >nul
)

start "" http://localhost:%PORT%
