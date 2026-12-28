@echo off
chcp 65001 >nul
cd /d "%~dp0"
title TCL Glass 1.5.0
echo === Instalador do TCL Glass 1.5.0 ===
echo.
set "ADB="
if exist "%~dp0platform-tools\adb.exe" set "ADB=%~dp0platform-tools\adb.exe"
if exist "%~dp0adb.exe" set "ADB=%~dp0adb.exe"
if defined ADB goto temadb
for /f "delims=" %%a in ('where adb 2^>nul') do if not defined ADB set "ADB=%%a"
if defined ADB goto temadb
echo Procurando o programa que fala com a TV (adb). Pode levar um minuto...
for /f "delims=" %%a in ('where /r "%USERPROFILE%" adb.exe 2^>nul') do if not defined ADB set "ADB=%%a"
if defined ADB goto temadb
echo Nao encontrei. Tecle Enter para baixar do site oficial do Google, ou feche a janela.
pause >nul
curl -L -o "%~dp0platform-tools.zip" https://dl.google.com/android/repository/platform-tools-latest-windows.zip
if errorlevel 1 goto falha
tar -xf "%~dp0platform-tools.zip"
set "ADB=%~dp0platform-tools\adb.exe"
if not exist "%ADB%" goto falha

:temadb
echo Usando: %ADB%
echo.
set "IP="
set "CHAVE="
set "CIDADE="
set /p "IP=IP da TV: "
echo.
echo Cole a chave e a cidade. Se ja fez isso nesta TV, tecle Enter para manter.
set /p "CHAVE=Chave de API do TMDB (a curta): "
set /p "CIDADE=Cidade para o clima: "
"%ADB%" connect %IP%:5555
echo.
echo Se aparecer um aviso na TV, escolha PERMITIR. Depois tecle Enter aqui.
pause >nul
"%ADB%" connect %IP%:5555
"%ADB%" -s %IP%:5555 install -r "%~dp0TclGlass.apk"
if errorlevel 1 goto falha
rem A TCL bloqueia apps em segundo plano; isto libera so este
"%ADB%" -s %IP%:5555 shell "appops set br.ricardo.tv AUTO_START allow || appops set br.ricardo.tv APP_AUTO_START allow" >nul 2>&1
echo Preparando o app para rodar mais rapido. Leva ate um minuto...
"%ADB%" -s %IP%:5555 shell "cmd package compile -m speed -f br.ricardo.tv"
rem Volume e menu rapido em vidro: entra na lista sem tirar outros servicos
"%ADB%" -s %IP%:5555 shell "S=br.ricardo.tv/br.ricardo.tv.Overlay; E=$(settings get secure enabled_accessibility_services); case $E in *$S*) ;; null) E=$S;; '') E=$S;; *) E=$E:$S;; esac; settings put secure enabled_accessibility_services $E; settings put secure accessibility_enabled 1"
rem Descanso de tela: o mar de pontos no lugar das fotos do Google. Guarda o antigo para o voltar.bat
"%ADB%" -s %IP%:5555 shell "S=br.ricardo.tv/br.ricardo.tv.Rest; O=$(settings get secure screensaver_components); case $O in $S) ;; *) settings put global tclglass_descanso $O;; esac; settings put secure screensaver_components $S; settings put secure screensaver_enabled 1; settings put secure screensaver_activate_on_sleep 1"
set "EXTRA="
if defined CHAVE set "EXTRA=--es tmdb '%CHAVE%'"
if defined CIDADE set "EXTRA=%EXTRA% --es city '%CIDADE%'"
"%ADB%" -s %IP%:5555 shell "am start -n br.ricardo.tv/.MainActivity %EXTRA%" >nul
echo.
echo Versao que esta na TV agora (tem que ser 1.5.0):
"%ADB%" -s %IP%:5555 shell "dumpsys package br.ricardo.tv | grep versionName"
echo.
echo Gravando a ficha da TV em ficha.txt, para usar se algo falhar...
"%ADB%" -s %IP%:5555 shell "getprop ro.product.model; getprop ro.board.platform; getprop ro.build.display.id; wm size; wm density; echo MODOS; dumpsys display | grep -iE 'supportedModes|mActiveMode|fps=' | head -20; echo PLACA; dumpsys SurfaceFlinger | grep -i GLES | head -3; echo SOM; dumpsys media.audio_flinger | grep -iE 'effect|session' | head -40; echo AJUSTES; for n in system secure global; do echo $n; settings list $n | grep -iE 'picture|backlight|sharp|contrast|satur|color|hdr|memc|motion|sound|audio|dolby|refresh|vrr'; done; echo TELAS; cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME; echo APPS; pm list packages -s; echo INSTALADOS; pm list packages -3; echo DESLIGADOS; pm list packages -d; echo ALEXA; for n in system secure global; do settings list $n | grep -iE 'standby|wol|wake|quick|fast_?(boot|start)|sleep'; done; getprop | grep -iE 'wol|wowl|standby|quick|fastboot|str_|suspend'; for p in com.tcl.smartalexa com.tcl.assistant; do echo [$p]; appops get $p | grep -iE 'start|background'; am get-standby-bucket $p; pidof $p; done; dumpsys deviceidle whitelist | grep -iE 'tcl|ricardo'; echo PAINEIS; settings get secure enabled_accessibility_services; dumpsys accessibility | grep -iE 'ricardo|crashed' | head; echo IMAGEM; service list | grep -i tcl; ls /system/framework /system_ext/framework /product/framework /vendor/framework 2>/dev/null | grep -iE 'tcl|tvos'; dumpsys package com.tcl.settings | grep -iE 'com.tcl.settings/|Action:|versionName' | sort -u | head -60; CLASSPATH=$(pm path br.ricardo.tv | head -1 | cut -d: -f2) timeout 15 app_process /system/bin br.ricardo.tv.Picture 2>&1 | head -60; echo CONTROLE; id; ls -lZ /dev/uinput /dev/input; timeout 3 getevent -i | grep -E 'add device|name:'; ps -A | grep tclglass; dumpsys window windows | grep -E 'Window #' | head -30; echo DESCANSO; settings get secure screensaver_components; settings get global tclglass_descanso; echo TROCA; getprop ro.product.manufacturer; logcat -d -s TclGlass | tail -60; cmd wifi list-networks | cut -c1-3; dumpsys wifi | grep -oE 'ID: [0-9]+ SSID|cname=[^ ]*' | tail -40; cmd wifi help | grep -c connect-network; cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME" > "%~dp0ficha.txt" 2>&1
echo Pronto.
echo.
pause
exit /b 0

:falha
echo.
echo NAO INSTALOU. Copie a mensagem acima e abra uma issue no GitHub.
pause
exit /b 1
