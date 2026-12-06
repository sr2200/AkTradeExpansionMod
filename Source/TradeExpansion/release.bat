@echo off
rem AK Trade Expansion: release build.
rem   release.bat patch   bug fixes only (1.2.0 -> 1.2.1)
rem   release.bat minor   added or changed features, worlds and settings still work (1.2.1 -> 1.3.0)
rem   release.bat major   worlds, settings or data pack formats change (1.3.0 -> 2.0.0)
rem   release.bat nobump  build the version in gradle.properties again (after a failed build)
rem   1. tools\version\bump.ps1: "version" in gradle.properties (the last published version), and the
rem      "unreleased" heading in Docs\release\CHANGES.md and CHANGES-short.md becomes "## <version> (<date>)"
rem   2. Runs "gradlew build releaseZip -Prelease": tests, the mod jar (build\libs) and the distribution zip (build\distributions)
rem   3. Redraws the download page thumbnail with the new version (docs\release\thumbnail.png, needs pwsh)
rem   4. Updates the version and the numbers in the download page draft (docs\release\post-draft.md, needs node)
rem   5. Takes the screenshots for the download page (shots.bat: opens a game window for a few minutes, do not touch
rem      it; docs\release\Screenshot\auto)
rem   Other arguments go to Gradle (e.g. release.bat minor --offline)
setlocal
cd /d "%~dp0"

set "PART=%~1"
if /i "%PART%"=="patch" goto bump
if /i "%PART%"=="minor" goto bump
if /i "%PART%"=="major" goto bump
if /i "%PART%"=="nobump" goto shifted
echo Usage: release.bat patch ^| minor ^| major ^| nobump
echo   patch  bug fixes only
echo   minor  added or changed features (worlds and settings still work)
echo   major  worlds, settings or data pack formats change
echo   nobump build the version in gradle.properties again
exit /b 1

:bump
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\version\bump.ps1" -Part %PART%
if errorlevel 1 (
  echo Version update failed.
  exit /b 1
)

:shifted
shift
rem Full path: some environments do not run programs from the current folder (NoDefaultCurrentDirectoryInExePath).
call "%~dp0gradlew.bat" build releaseZip -Prelease %1 %2 %3 %4
if errorlevel 1 (
  echo Build failed.
  exit /b 1
)

rem Thumbnail for the download page (has the version on it). Needs PowerShell 7 (pwsh): Windows PowerShell 5 garbles the Japanese text.
where pwsh >nul 2>nul
if errorlevel 1 (
  echo pwsh not found: thumbnail not updated. Run tools\thumbnail\genthumb.ps1 with PowerShell 7.
) else (
  pwsh -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\thumbnail\genthumb.ps1"
  if errorlevel 1 echo Thumbnail update failed.
)

rem Download page draft: version in the file names, numbers of goods, buildings and advancements.
node "%~dp0tools\release\postdraft.js"
if errorlevel 1 echo Download page draft update failed.

rem Screenshots for the download page (a game window opens for a few minutes).
call "%~dp0shots.bat" %1 %2 %3 %4
if errorlevel 1 echo Screenshots failed: run shots.bat again (see the log above).

echo.
echo Mod jar:          %~dp0build\libs
echo Distribution zip: %~dp0build\distributions
rem Publishing on GitHub: tag the version (Actions makes the release when the repository has release.yml).
for /f "tokens=2 delims==" %%v in ('findstr /b "version=" "%~dp0gradle.properties"') do set "VER=%%v"
echo.
echo To publish v%VER%: commit and push, then
echo   git tag v%VER%
echo   git push origin v%VER%
endlocal
