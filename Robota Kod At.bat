@echo off
rem ------------------------------------------------------------------
rem  Robota Kod At: onbotjava klasorundeki kodu robota yukler ve derler.
rem  Once bilgisayari robotun Wi-Fi agina bagla, sonra buna cift tikla.
rem  Tarayicida sayfa acilir; "Degisenleri At + Derle" ye bas.
rem ------------------------------------------------------------------
cd /d "%~dp0"
where python >nul 2>nul
if errorlevel 1 (
    echo Python bulunamadi. python.org'dan Python kur.
    pause
    exit /b 1
)
python "%~dp0robota-kod-at.py"
pause
