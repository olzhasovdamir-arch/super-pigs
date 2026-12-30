@echo off
setlocal
where java >nul 2>nul || (echo Java 25 is required. & exit /b 1)
where gradle >nul 2>nul || (echo Gradle 9.8.0 is required. & exit /b 1)
echo Building Super Pigs for Minecraft 26.4.1...
gradle build
if errorlevel 1 exit /b %errorlevel%
echo.
echo Build output: build\libs\
