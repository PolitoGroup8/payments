@echo off
setlocal EnableDelayedExpansion

REM Move to the repository root (parent of the scripts folder)
pushd "%~dp0.."

set "MODE=%~1"
if "%MODE%"=="" set "MODE=local"

echo === Modalita selezionata: %MODE% ===

REM Docker deve essere in esecuzione
docker info >nul 2>&1
if %errorlevel% neq 0 (
    echo [ERRORE] Docker non e' in esecuzione. Avvia Docker Desktop e riprova.
    goto ERROR
)

if /i "%MODE%"=="local" goto CHECK_ENV
if /i "%MODE%"=="prod"  goto CHECK_ENV
if /i "%MODE%"=="down"  goto RUN_DOWN

echo [ERRORE] Parametro non valido: "%MODE%"
echo Uso corretto: deploy.bat [local^|prod^|down]
goto ERROR


:CHECK_ENV
if not exist ".env" (
    echo [ERRORE] File .env mancante. Copia .env.example in .env e compila i valori.
    goto ERROR
)
if /i "%MODE%"=="local" goto RUN_LOCAL
goto RUN_PROD


:RUN_LOCAL
call :SYNC_STRIPE_WEBHOOK_SECRET
echo.
echo [LOCAL] Avvio dell'infrastruttura di sviluppo (PostgreSQL, PgAdmin e Stripe CLI)...
docker compose up -d
if %errorlevel% neq 0 (
    echo [ERRORE] Errore durante l'avvio di Docker Compose!
    goto ERROR
)

echo.
echo === Infrastruttura LOCALE avviata con successo! ===
echo - Database pronto su: localhost:5432
echo - PgAdmin disponibile su: http://localhost:5050
echo Ora puoi avviare l'applicazione Spring Boot da IntelliJ.
goto END


:RUN_PROD
echo.
echo [PROD] Build dell'immagine e avvio dei container...
echo        (la compilazione Gradle avviene dentro il Dockerfile)
docker compose -f docker-compose.prod.yaml up -d --build
if %errorlevel% neq 0 (
    echo [ERRORE] Errore durante il deploy in produzione con Docker Compose!
    goto ERROR
)

echo.
echo === Completato! Ambiente di PRODUZIONE avviato ===
echo - Applicazione su: http://localhost:8080
echo - Stop:            scripts\deploy.bat down
goto END


:RUN_DOWN
echo.
echo [DOWN] Arresto dei container prod e local ed eliminazione dei volumi...
docker compose -f docker-compose.prod.yaml down -v
docker compose down -v
echo.
echo Container fermati e volumi eliminati.
goto END


:ERROR
popd
pause
exit /b 1

:END
popd
endlocal
exit /b 0


:SYNC_STRIPE_WEBHOOK_SECRET
set "STRIPE_KEY="
for /f "usebackq eol=# tokens=1,* delims==" %%A in (".env") do (
    if "%%A"=="STRIPE_SECRET_KEY" set "STRIPE_KEY=%%B"
)
if not defined STRIPE_KEY exit /b 0

echo.
echo [LOCAL] Recupero automatico STRIPE_WEBHOOK_SECRET da stripe-cli...
set "WHSEC="
for /f "delims=" %%W in ('docker run --rm stripe/stripe-cli:latest listen --api-key "!STRIPE_KEY!" --device-name stripe-cli --print-secret 2^>nul') do (
    set "WHSEC=%%W"
)
if not defined WHSEC (
    echo [ATTENZIONE] Impossibile recuperare STRIPE_WEBHOOK_SECRET da stripe-cli.
    exit /b 0
)

powershell -NoProfile -Command "$f='.env'; $c=Get-Content $f; if ($c -match '^STRIPE_WEBHOOK_SECRET=') { $c=$c -replace '^STRIPE_WEBHOOK_SECRET=.*$', ('STRIPE_WEBHOOK_SECRET=' + $env:WHSEC) } else { $c += ('STRIPE_WEBHOOK_SECRET=' + $env:WHSEC) }; Set-Content $f $c"
echo [LOCAL] STRIPE_WEBHOOK_SECRET aggiornato in .env.
exit /b 0