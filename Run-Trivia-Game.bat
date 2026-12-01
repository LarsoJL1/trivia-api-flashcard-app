@echo off
setlocal
cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
    echo Java could not be found. Please install Java 11 or newer.
    pause
    exit /b 1
)

javac Main.java
if errorlevel 1 (
    echo.
    echo The game could not be compiled.
    pause
    exit /b 1
)

start "" javaw Main
