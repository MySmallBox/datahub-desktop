@echo off
REM 构建并打包 Windows 安装包
call %~dp0build.bat
if errorlevel 1 exit /b 1
cd /d %~dp0..\frontend
set ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/
set ELECTRON_BUILDER_BINARIES_MIRROR=https://npmmirror.com/mirrors/electron-builder-binaries/
REM 解包目录放 workspace 外，避免 IDE 索引进程锁住 app.asar 导致重打包失败
call npx electron-builder --win nsis -c.directories.output=%TEMP%\datahub-dist
if errorlevel 1 exit /b 1
copy /y "%TEMP%\datahub-dist\DataHub Desktop Setup 1.0.0.exe" "release\DataHub Desktop Setup 1.0.0.exe"
exit /b %errorlevel%