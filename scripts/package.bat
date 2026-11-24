@echo off
REM 构建并打包 Windows 安装包
call %~dp0build.bat
if errorlevel 1 exit /b 1
cd /d %~dp0..\frontend
set ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/
set ELECTRON_BUILDER_BINARIES_MIRROR=https://npmmirror.com/mirrors/electron-builder-binaries/
call npx electron-builder --win nsis
exit /b %errorlevel%