@echo off
REM 构建后端 jar + 精简 JRE + 前端产物
cd /d %~dp0..\backend
call gradle bootJar --no-daemon
if errorlevel 1 exit /b 1
if exist build\jre rmdir /s /q build\jre
"%JAVA_HOME%\bin\jlink" --add-modules java.base,java.logging,java.sql,java.naming,java.management,java.instrument,java.security.jgss,java.security.sasl,java.xml,java.desktop,java.net.http,java.transaction.xa,java.scripting,jdk.unsupported,jdk.crypto.ec,jdk.zipfs,jdk.localedata,jdk.charsets --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output build\jre
if errorlevel 1 exit /b 1
cd /d %~dp0..\frontend
call npx vite build
exit /b %errorlevel%