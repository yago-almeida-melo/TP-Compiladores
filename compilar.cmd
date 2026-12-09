@echo off
setlocal

if not exist "%~dp0build" (
    mkdir "%~dp0build"
    if errorlevel 1 exit /b 1
)

javac -encoding UTF-8 -d "%~dp0build" "%~dp0Main.java" "%~dp0tests\InterpreterTest.java"
exit /b %errorlevel%
