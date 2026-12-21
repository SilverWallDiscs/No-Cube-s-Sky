@echo off
setlocal
set "GRADLE_VERSION=8.7"
where gradle >nul 2>nul
if not errorlevel 1 (
    gradle %*
    exit /b %ERRORLEVEL%
)
set "CACHE_ROOT=%USERPROFILE%\.gradle\wrapper\dists\no-cubes-sky-gradle-%GRADLE_VERSION%"
set "INSTALL_DIR=%CACHE_ROOT%\gradle-%GRADLE_VERSION%"
set "ZIP_FILE=%CACHE_ROOT%\gradle-%GRADLE_VERSION%-bin.zip"
if not exist "%INSTALL_DIR%\bin\gradle.bat" (
    if not exist "%CACHE_ROOT%" mkdir "%CACHE_ROOT%"
    echo Downloading Gradle %GRADLE_VERSION%...
    powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $v='%GRADLE_VERSION%'; $root='%CACHE_ROOT%'; $zip='%ZIP_FILE%'; $url='https://services.gradle.org/distributions/gradle-' + $v + '-bin.zip'; Invoke-WebRequest -Uri $url -OutFile $zip; $expected=(Invoke-WebRequest -Uri ($url + '.sha256')).Content.Trim().Split(' ')[0].ToLower(); $actual=(Get-FileHash -Path $zip -Algorithm SHA256).Hash.ToLower(); if ($expected -ne $actual) { Remove-Item $zip -Force; throw 'Gradle checksum verification failed.' }; Expand-Archive -Path $zip -DestinationPath $root -Force; Remove-Item $zip -Force"
    if errorlevel 1 exit /b %ERRORLEVEL%
)
call "%INSTALL_DIR%\bin\gradle.bat" %*
exit /b %ERRORLEVEL%
