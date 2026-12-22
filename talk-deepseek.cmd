@echo off
REM Run a simple DeepSeek chat prompt without PowerShell permission issues.
cd /d "%~dp0"
node omniroute-request.js %*
