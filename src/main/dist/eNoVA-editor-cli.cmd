@echo off
setlocal

rem Kein Wechsel ins Programmverzeichnis: Relative Dateiangaben gelten ab dem Verzeichnis des Aufrufers.
set "ENOVA_HOME=%~dp0"

"%~dp0app\bin\java.exe" ^
    -cp "%~dp0app\app-libs\*" ^
    de.muenchen.enovaeditor.cli.EnovaCli %*

exit /b %ERRORLEVEL%
