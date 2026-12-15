@echo off
rem ------------------------------------------------------------------
rem  Robotu USB kablosuyla bilgisayardan kontrol etmek icin:
rem  robottaki kontrol sayfasini bu bilgisayarin 8091 portuna yonlendirir
rem  ve tarayicida acar. Control Hub USB-C ile takili olmali.
rem ------------------------------------------------------------------
setlocal
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"

echo Robot araniyor (USB)...
"%ADB%" wait-for-device
"%ADB%" forward tcp:8091 tcp:8091
if errorlevel 1 (
    echo Yonlendirme yapilamadi. Kabloyu kontrol et.
    pause
    exit /b 1
)
echo Tamam: http://127.0.0.1:8091
start "" http://127.0.0.1:8091
echo.
echo Kabloyu cikarip takarsan ya da robotu yeniden baslatirsan bu dosyayi tekrar calistir.
timeout /t 5 >nul
