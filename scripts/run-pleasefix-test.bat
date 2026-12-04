@echo off
rem PDD 0.6.1-pleaseFix3 test launcher for Windows (IDS 1.0.16 section 46, 1.0.17 section 47, 1.0.18 section 48).
rem
rem   scripts\run-pleasefix-test.bat verify                  Gradle clean test + build
rem   scripts\run-pleasefix-test.bat args                    print the JVM arguments (paste into the launcher)
rem   scripts\run-pleasefix-test.bat install ^<instanceDir^>   put the JAR into ^<instanceDir^>\mods
rem   scripts\run-pleasefix-test.bat server  ^<serverDir^>     install + start a NeoForge 21.1.228 server
rem   scripts\run-pleasefix-test.bat summary ^<latest.log^>    count pleaseFix evidence lines
rem
rem Rollback of single features: set PDD_ROLLBACK=gls,regionIsolation,capArmedRetention,partialComponents,routeMerge,glsRearm,normalSeparation,capOmission
rem LEGACY comparison:           set PDD_LEGACY=1
rem Older physical-destroy-deform-*.jar files are MOVED to mods\.pdd-disabled\ (never deleted).
setlocal EnableExtensions EnableDelayedExpansion

set "RELEASE=0.6.1-pleaseFix3"
set "NEOFORGE=21.1.228"
set "ROOT=%~dp0.."
for %%I in ("%ROOT%") do set "ROOT=%%~fI"
set "JAR=%ROOT%\build\libs\physical-destroy-deform-%RELEASE%.jar"
set "ARGS_FILE=%ROOT%\scripts\pleasefix-jvm-args.txt"

set "CMD=%~1"
if /I "%CMD%"=="verify"  goto :verify
if /I "%CMD%"=="args"    goto :args
if /I "%CMD%"=="install" goto :install
if /I "%CMD%"=="server"  goto :server
if /I "%CMD%"=="summary" goto :summary
findstr /B /C:"rem " "%~f0"
exit /b 2

:build_args
rem Builds EFFECTIVE (one line) and writes %1 (one argument per line, no comments).
set "EFFECTIVE="
if not "%~1"=="" type nul > "%~1"
for /f "usebackq delims=" %%L in ("%ARGS_FILE%") do (
  set "LINE=%%L"
  if "%PDD_LEGACY%"=="1" if "!LINE:~0,22!"=="-Dpdd.rootfix3.mode=EX" set "LINE=-Dpdd.rootfix3.mode=LEGACY"
  if defined PDD_ROLLBACK (
    for %%F in (%PDD_ROLLBACK:,= %) do (
      if /I "!LINE!"=="-Dpdd.pleasefix.%%F=true" set "LINE=-Dpdd.pleasefix.%%F=false"
    )
  )
  set "EFFECTIVE=!EFFECTIVE! !LINE!"
  if not "%~1"=="" >> "%~1" echo !LINE!
)
set "EFFECTIVE=%EFFECTIVE:~1%"
exit /b 0

:ensure_jar
if exist "%JAR%" exit /b 0
echo [pleasefix] JAR not found, building...
pushd "%ROOT%" & call gradlew.bat build --no-daemon & popd
if not exist "%JAR%" (echo [pleasefix] ERROR: build did not produce %JAR% & exit /b 1)
exit /b 0

:install_jar
set "MODS=%~1\mods"
if not exist "%MODS%" mkdir "%MODS%"
for %%J in ("%MODS%\physical-destroy-deform-*.jar") do (
  if /I not "%%~nxJ"=="physical-destroy-deform-%RELEASE%.jar" (
    if not exist "%MODS%\.pdd-disabled" mkdir "%MODS%\.pdd-disabled"
    move /Y "%%~fJ" "%MODS%\.pdd-disabled\" >nul
    echo [pleasefix] moved old PDD JAR to mods\.pdd-disabled\: %%~nxJ
  )
)
copy /Y "%JAR%" "%MODS%\" >nul
echo [pleasefix] installed physical-destroy-deform-%RELEASE%.jar -^> %MODS%
exit /b 0

:verify
pushd "%ROOT%"
call gradlew.bat clean test --no-daemon || (popd & exit /b 1)
call gradlew.bat build --no-daemon || (popd & exit /b 1)
popd
dir "%JAR%"
exit /b 0

:args
call :build_args
echo %EFFECTIVE%
exit /b 0

:install
if "%~2"=="" (echo usage: %~nx0 install ^<instanceDir^> & exit /b 1)
call :ensure_jar || exit /b 1
call :install_jar "%~2" || exit /b 1
call :build_args
echo [pleasefix] add these JVM arguments in the launcher (instance settings -^> JVM arguments):
echo %EFFECTIVE%
echo [pleasefix] after the test: %~nx0 summary "%~2\logs\latest.log"
exit /b 0

:server
if "%~2"=="" (echo usage: %~nx0 server ^<serverDir^> & exit /b 1)
set "SERVER=%~f2"
set "WIN_ARGS=libraries\net\neoforged\neoforge\%NEOFORGE%\win_args.txt"
if not exist "%SERVER%\%WIN_ARGS%" (echo [pleasefix] ERROR: %SERVER% is not a NeoForge %NEOFORGE% server ^(missing %WIN_ARGS%^) & exit /b 1)
call :ensure_jar || exit /b 1
call :install_jar "%SERVER%" || exit /b 1
call :build_args "%SERVER%\pdd-pleasefix-jvm-args.txt"
if not exist "%SERVER%\user_jvm_args.txt" > "%SERVER%\user_jvm_args.txt" echo -Xmx6G
echo [pleasefix] JVM: %EFFECTIVE%
pushd "%SERVER%"
java @user_jvm_args.txt @pdd-pleasefix-jvm-args.txt @%WIN_ARGS% nogui
set "RC=%ERRORLEVEL%"
echo [pleasefix] server exited with code %RC%
if exist "logs\latest.log" call :do_summary "logs\latest.log"
popd
exit /b %RC%

:summary
if "%~2"=="" (echo usage: %~nx0 summary ^<latest.log^> & exit /b 1)
call :do_summary "%~2"
exit /b 0

:do_summary
if not exist "%~1" (echo [pleasefix] log not found: %~1 & exit /b 1)
echo ================ PDD %RELEASE% log summary: %~1
findstr /C:"[PDD-SESSION] phase=START" "%~1"
findstr /C:"[PDD-PLEASEFIX] phase=START" "%~1" || echo (no [PDD-PLEASEFIX] start line: wrong JAR?)
for %%K in (PLEASEFIX_GLS_PROVED PLEASEFIX_CAP_ARMED_RETAINED PLEASEFIX_PARTIAL_COMPONENT COMPONENT_DISCARDED PLEASEFIX_ROUTE_MERGED PLEASEFIX_GLS_REARM PLEASEFIX_GLS_REARM_REJECTED CANDIDATE_GLS_REARM_PROVED ROUTE_AMBIGUOUS PROVED_CAP_OMITTED_FIRST_RECORD PROVED_REARM_CAP_OMITTED NORMAL_AXIS_SEPARATION_1_32 CONTACT_BEGAN_PREVIOUS_TICK) do (
  set "N=0"
  for /f %%C in ('findstr /C:"%%K" "%~1" ^| find /c /v ""') do set "N=%%C"
  echo   %%K !N!
)
set "N=0"
for /f %%C in ('findstr /C:"[PDD-ROOTFIX3-ACTUAL]" "%~1" ^| find /c /v ""') do set "N=%%C"
echo   [PDD-ROOTFIX3-ACTUAL] !N!
set "N=0"
for /f %%C in ('findstr /C:"[PDD-ROOTFIX3-ACTUAL]" "%~1" ^| findstr /C:"actualCredit=true" ^| find /c /v ""') do set "N=%%C"
echo     ... actualCredit=true !N!
echo --- GLS refusal lines (^|GLS_^<reason^>)
findstr /C:"|GLS_" "%~1" | find /c /v ""
echo ================
exit /b 0
