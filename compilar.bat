@echo off
cd /d "%~dp0"
echo Compilando Clipper...
call mvnw.cmd clean package -DskipTests
if errorlevel 1 (
  echo.
  echo La compilacion fallo. Revisa los mensajes de arriba.
  pause
  exit /b 1
)
if exist Clipper-listo rmdir /s /q Clipper-listo
mkdir Clipper-listo
copy /y target\clipper-0.0.1-SNAPSHOT.jar Clipper-listo\clipper.jar
xcopy scripts Clipper-listo\scripts /E /I /Y
copy /y iniciar-clipper.bat Clipper-listo\iniciar-clipper.bat
echo.
echo LISTO. Tu programa esta en la carpeta Clipper-listo.
echo Haz doble clic en iniciar-clipper.bat para usarlo.
pause
