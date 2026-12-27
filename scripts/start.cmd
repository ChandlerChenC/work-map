@echo off
rem 前台启动 WorkMap（生产环境建议使用 WinSW / systemd 托管）
setlocal
set BASE=%~dp0..
if not exist "%BASE%\data" mkdir "%BASE%\data"
java -Xms64m -Xmx256m -jar "%BASE%\backend\target\workmap.jar"
endlocal