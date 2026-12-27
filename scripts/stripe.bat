@echo off
setlocal

rem ===== Impostazioni da modificare =====
set "PORT=8083"
set "WEBHOOK_PATH=/api/payments/payment-complete"
set "EVENTS=checkout.session.completed,checkout.session.async_payment_succeeded,checkout.session.async_payment_failed,checkout.session.expired"
rem ======================================

set "FIND=$p = @(Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'stripe.exe' -and $_.CommandLine -like '*listen*' })"

if /i "%~1"=="start" goto start
if /i "%~1"=="stop" goto stop
if /i "%~1"=="status" goto status

:menu
echo.
echo  1) Avvia   2) Stato   3) Ferma   4) Esci
choice /c 1234 /n /m "Scelta: "
if errorlevel 4 exit /b
if errorlevel 3 (call :stop & goto menu)
if errorlevel 2 (call :status & goto menu)
call :start
goto menu

:start
call :status >nul
if not errorlevel 1 (
    echo Stripe listen e' gia' attivo.
    exit /b
)
start "Stripe listen" cmd /k stripe.exe listen --device-name stripe-cli --events "%EVENTS%" --forward-to localhost:%PORT%%WEBHOOK_PATH%
echo Avviato in una nuova finestra: localhost:%PORT%%WEBHOOK_PATH%
echo Usa lo stesso device-name "stripe-cli" del docker-compose: il signing secret e' stabile.
echo Verifica che .env contenga lo stesso STRIPE_WEBHOOK_SECRET stampato da Stripe CLI (stripe.exe listen --device-name stripe-cli --print-secret)
exit /b

:status
powershell -NoProfile -Command "%FIND%; if ($p.Count) { $p | ForEach-Object { Write-Host ('ATTIVO - PID ' + $_.ProcessId + ': ' + $_.CommandLine) }; exit 0 } else { Write-Host 'NON ATTIVO'; exit 1 }"
exit /b

:stop
powershell -NoProfile -Command "%FIND%; if ($p.Count) { $p | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }; Write-Host 'Fermato.' } else { Write-Host 'Non era attivo.' }"
exit /b