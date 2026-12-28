@echo off
cd /d "%~dp0"
set JAR=
if exist clipper.jar set JAR=clipper.jar
if not defined JAR if exist Clipper-listo\clipper.jar set JAR=Clipper-listo\clipper.jar
if not defined JAR (
  echo ERROR: no encuentro clipper.jar.
  echo Ejecuta primero compilar.bat y usa el iniciar-clipper.bat de la carpeta Clipper-listo.
  pause
  exit /b 1
)
echo Abriendo Clipper... espera unos segundos.
start "" /min cmd /c "timeout /t 10 /nobreak >nul & start http://localhost:8080"
java -jar %JAR%
pause
