@echo off
setlocal EnableExtensions
REM ==========================================================================
REM  Tachyon starten (Windows) / start Tachyon (Windows)
REM
REM  Startet den Tachyon-Launcher (tachyon.jar). Er erledigt den Rest:
REM   - jede Minecraft-Version ab 1.8 (Tachyon, Paper oder Spigot)
REM   - laedt das passende Java und baut/laedt die Server-Jar selbst
REM   - Absturz-/Haenger-Erkennung mit automatischem Neustart
REM   - Welten beim Stoppen verlustfrei verdichten
REM   - Version umstellen: im Spiel/Konsole  /launcher set 1.20.4
REM
REM  Einstellungen: tachyon-launcher.properties (wird beim ersten Start angelegt)
REM  Fehlt Java oder tachyon.jar, werden sie automatisch heruntergeladen.
REM ==========================================================================

cd /d "%~dp0"
title Tachyon Server
set "LAUNCHER_URL=https://github.com/Balanceakt/tachyon/releases/download/launcher/tachyon.jar"

if not exist tachyon.jar (
  echo [Tachyon] Lade tachyon.jar ...
  curl.exe -fsSL -o tachyon.jar "%LAUNCHER_URL%" || powershell -NoProfile -Command "Invoke-WebRequest -UseBasicParsing '%LAUNCHER_URL%' -OutFile tachyon.jar"
  if not exist tachyon.jar ( echo [FEHLER] tachyon.jar konnte nicht geladen werden. & pause & exit /b 1 )
)

REM ---- Java fuer den Launcher finden (8 oder neuer; die Server-Version bekommt ihr eigenes Java) ----
set "JAVA="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
if not defined JAVA for /f "delims=" %%J in ('where java 2^>nul') do if not defined JAVA set "JAVA=%%J"
if not defined JAVA for /d %%D in ("tachyon-launcher\java\java-*") do for /d %%E in ("%%D\*") do if exist "%%E\bin\java.exe" set "JAVA=%%E\bin\java.exe"
if not defined JAVA for /d %%D in ("%USERPROFILE%\.jdks\*") do if exist "%%D\bin\java.exe" set "JAVA=%%D\bin\java.exe"
if not defined JAVA (
  echo [Tachyon] Kein Java gefunden - lade Java 21 ^(Eclipse Temurin^) ...
  mkdir "tachyon-launcher\java\java-21" 2>nul
  curl.exe -fsSL -o "tachyon-launcher\java\java-21.zip" "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse" ^
    || powershell -NoProfile -Command "Invoke-WebRequest -UseBasicParsing 'https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse' -OutFile 'tachyon-launcher\java\java-21.zip'"
  powershell -NoProfile -Command "Expand-Archive -Force 'tachyon-launcher\java\java-21.zip' 'tachyon-launcher\java\java-21'"
  del "tachyon-launcher\java\java-21.zip" 2>nul
  for /d %%E in ("tachyon-launcher\java\java-21\*") do if exist "%%E\bin\java.exe" set "JAVA=%%E\bin\java.exe"
)
if not defined JAVA ( echo [FEHLER] Java konnte nicht gefunden oder geladen werden. & pause & exit /b 1 )

"%JAVA%" -Xmx128m -XX:+UseSerialGC -jar tachyon.jar %*
set RC=%ERRORLEVEL%
if not "%RC%"=="0" pause
exit /b %RC%
