@echo off
chcp 65001 >nul
cd /d "%~dp0"
powershell -NoProfile -Command "$name=(Split-Path -Leaf (Get-Location)); $out=$name+'_dump.txt'; Remove-Item $out -ErrorAction SilentlyContinue; Get-ChildItem -Recurse -File -Include *.java,*.json | Where-Object { $_.FullName -notmatch '\\(build|\.gradle|\.git|run|out|node_modules)\\' -and $_.Name -ne $out } | ForEach-Object { Add-Content $out ('===== ' + $_.FullName.Substring((Get-Location).Path.Length+1) + ' =====') -Encoding UTF8; Add-Content $out (Get-Content $_.FullName -Raw -Encoding UTF8) -Encoding UTF8; Add-Content $out '' }; Write-Host ('Done: ' + $out)"
pause