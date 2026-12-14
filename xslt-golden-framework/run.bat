@echo off
REM ---------------------------------------------------------------------------
REM  XSLT golden-file framework - Windows runner
REM    run.bat                      L1: self-tests + all stylesheets vs golden
REM    run.bat l1 ShipmentStatusSample        one flow only
REM    run.bat l2 "" sit            L2 on OCP using config\sit.properties
REM ---------------------------------------------------------------------------
setlocal
set LEVEL=%~1
if "%LEVEL%"=="" set LEVEL=l1
set FLOW=%~2
set ENVNAME=%~3

where java >nul 2>nul || (echo [ERROR] Java not found. Install JDK 25 or later and add it to PATH. & exit /b 1)
where mvn  >nul 2>nul || (echo [ERROR] Maven not found. Install Maven 3.8+ and add it to PATH. & exit /b 1)

set ARGS=-B test -Dsuite=testng-%LEVEL%.xml
if not "%FLOW%"=="" set ARGS=%ARGS% -Dflow=%FLOW%
if not "%ENVNAME%"=="" set ARGS=%ARGS% -Denv=%ENVNAME%

echo Running: mvn %ARGS%
call mvn %ARGS%
set RC=%ERRORLEVEL%
echo.
echo Summary report: %~dp0target\xslt-results\summary.html
echo Evidence:       %~dp0target\xslt-results\
exit /b %RC%
