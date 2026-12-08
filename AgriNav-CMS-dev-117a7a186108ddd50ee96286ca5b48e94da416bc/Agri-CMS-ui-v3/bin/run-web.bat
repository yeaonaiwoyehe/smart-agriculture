@echo off
echo.
echo [信息] 使用 Vue3 + Vite 启动 Web 工程。
echo.

%~d0
cd %~dp0

cd ..
npm run dev

pause