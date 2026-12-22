@echo off
REM Run automation without PowerShell script execution policy issues.
cd /d "%~dp0"
node omniroute-automation.js %*
