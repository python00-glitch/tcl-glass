@echo off
chcp 65001 >nul
cd /d "%~dp0"
title Voltar ao Google TV
echo === Voltar ao Google TV ===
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
set "IP="
set /p "IP=IP da TV: "
"%ADB%" connect %IP%:5555
echo Se aparecer um aviso na TV, escolha PERMITIR. Depois tecle Enter aqui.
pause >nul
"%ADB%" connect %IP%:5555
rem A tela do Google volta primeiro e a configuracao dela por ultimo. Nao mude a ordem.
"%ADB%" -s %IP%:5555 shell "pm enable com.google.android.apps.tv.launcherx" | find "enabled" >nul
if errorlevel 1 goto falha
"%ADB%" -s %IP%:5555 shell "cmd package set-home-activity --user 0 com.google.android.apps.tv.launcherx/.home.HomeActivity"
"%ADB%" -s %IP%:5555 shell "pm enable com.google.android.tungsten.setupwraith"
"%ADB%" -s %IP%:5555 shell "cmd package set-home-activity --user 0 com.google.android.apps.tv.launcherx/.home.HomeActivity"
"%ADB%" -s %IP%:5555 shell "for p in com.google.android.youtube.tvmusic com.google.android.play.games com.tcl.messagebox com.tcl.usercenter com.tcl.esticker com.tcl.ocean.instructions com.tcl.logkit com.tcl.miracast; do pm enable $p; done"
"%ADB%" -s %IP%:5555 shell "E=$(settings get secure enabled_accessibility_services | tr ':' '\n' | grep -v br.ricardo.tv | tr '\n' ':'); E=${E%%:}; if [ ${#E} -gt 4 ]; then settings put secure enabled_accessibility_services $E; else settings delete secure enabled_accessibility_services; fi"
"%ADB%" -s %IP%:5555 shell "O=$(settings get global tclglass_descanso); case $O in null|'') settings delete secure screensaver_components;; *) settings put secure screensaver_components $O;; esac"
"%ADB%" -s %IP%:5555 shell "input keyevent KEYCODE_HOME"
echo.
echo Pronto. O Google TV e todos os apps desligados pelo TCL Glass voltaram.
pause
exit /b 0

:falha
echo.
echo NAO CONSEGUI VOLTAR. Confira se a TV esta ligada e no mesmo Wi-Fi.
pause
exit /b 1
