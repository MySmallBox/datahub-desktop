# npm install 后重建 7za 包装器
# 背景：Windows 非管理员进程无创建符号链接权限，electron-builder 解压 winCodeSign
#       中的 macOS 符号链接会失败。包装器在解压时排除 darwin 目录（Windows 构建不需要）。
# 用法：powershell -ExecutionPolicy Bypass -File scripts\fix-7za.ps1
$dir = Join-Path $PSScriptRoot "..\frontend\node_modules\7zip-bin\win\x64"
$real = Join-Path $dir "7za-real.exe"
$wrapper = Join-Path $dir "7za.exe"
if (Test-Path $real) {
    Write-Host "7za wrapper already installed"
    exit 0
}
if (-not (Test-Path $wrapper)) {
    Write-Host "7za.exe not found; run npm install first"
    exit 1
}
Rename-Item $wrapper "7za-real.exe"
Add-Type -Path (Join-Path $PSScriptRoot "..\frontend\build-tools\7za-wrapper.cs") `
         -OutputAssembly $wrapper -OutputType ConsoleApplication
Write-Host "7za wrapper installed"