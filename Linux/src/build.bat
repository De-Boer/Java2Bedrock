@echo off
rem Builds releases\Java2Bedrock.exe: one file with the app, ViaProxy and Java inside.
setlocal
cd /d "%~dp0.."
where javac >nul 2>nul || (echo Please install a Java JDK 21 or newer first. & goto fail)

if not exist engine mkdir engine
if not exist engine\ViaProxy.jar (
    echo Downloading ViaProxy from github.com/ViaVersion, about 53 MB...
    curl -L --fail -o engine\ViaProxy.jar https://github.com/ViaVersion/ViaProxy/releases/download/v3.5.1/ViaProxy-3.5.1.jar || goto fail
)
certutil -hashfile engine\ViaProxy.jar SHA256 | findstr /i "d2e5a69bea90e3b5d9e1c8be182070f9af22b008d1ba2ddae998bd3961be660c" >nul || (echo ViaProxy.jar does not match. Delete the engine folder and try again. & goto fail)

echo Building, this takes a minute...
if exist build rmdir /s /q build
mkdir build\classes build\input
javac --release 21 -encoding UTF-8 -cp engine\ViaProxy.jar -d build\classes src\Java2Bedrock.java src\XboxSession.java src\NoncePlugin.java || goto fail
copy /y src\viaproxy.yml build\classes\viaproxy.yml >nul
jar --create --file build\input\Java2Bedrock.jar --main-class Java2Bedrock -C build\classes . || goto fail
echo Class-Path: ViaProxy.jar> build\manifest.txt
jar --update --file build\input\Java2Bedrock.jar --manifest build\manifest.txt || goto fail
copy /y engine\ViaProxy.jar build\input\ViaProxy.jar >nul
jpackage --type app-image --name Java2Bedrock --input build\input --main-jar Java2Bedrock.jar --main-class Java2Bedrock --dest build\app --jlink-options "--strip-debug --no-man-pages --no-header-files" || goto fail
"%SystemRoot%\System32\tar.exe" -a -c -f build\payload.zip -C build\app Java2Bedrock || goto fail

if not exist releases mkdir releases
"%SystemRoot%\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:winexe /out:releases\Java2Bedrock.exe /resource:build\payload.zip,payload.zip /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll src\Launcher.cs || goto fail
rmdir /s /q build

echo Done: releases\Java2Bedrock.exe
exit /b 0

:fail
echo Build failed.
exit /b 1
