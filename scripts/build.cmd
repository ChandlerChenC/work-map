@echo off
setlocal
set ROOT=%~dp0..

echo ==^> [1/2] 构建前端
cd /d "%ROOT%\frontend"
call npm install --no-audit --no-fund
if errorlevel 1 exit /b 1
call npm run build
if errorlevel 1 exit /b 1

echo ==^> [2/2] 打包后端（含前端静态资源）
cd /d "%ROOT%\backend"
call mvn -s "%ROOT%\maven-settings.xml" clean package -DskipTests
if errorlevel 1 exit /b 1

echo.
echo 构建完成: %ROOT%\backend\target\workmap.jar
echo 运行: java -Xms64m -Xmx256m -jar backend\target\workmap.jar
endlocal