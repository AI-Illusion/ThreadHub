@echo off
cd /d "%~dp0"
python docker\build-api.py || goto fail
pushd frontend || goto fail
if not exist node_modules call npm.cmd ci
if errorlevel 1 goto fail
set VITE_PASSWORD_LOGIN=true
call npm.cmd run build -- --outDir ../docker/web/dist --emptyOutDir
if errorlevel 1 goto fail
popd
docker compose build elasticsearch backend frontend || goto fail
call start-docker.cmd
exit /b
:fail
echo Build failed, check the messages above.
pause
exit /b 1
