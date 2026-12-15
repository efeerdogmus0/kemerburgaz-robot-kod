@echo off
rem ------------------------------------------------------------------
rem  Kodu derler, Control Hub'a USB ile yukler ve kontrol sayfasini acar.
rem  Control Hub USB-C kablosuyla bilgisayara takili olmali.
rem ------------------------------------------------------------------
chcp 65001 >nul
setlocal
cd /d "%~dp0"

set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
rem Kullanici adindaki Turkce karakter yuzunden Java gecici klasorde soket acamiyor;
rem ASCII bir klasor kullan.
if not exist C:\ftc-tmp mkdir C:\ftc-tmp
set "JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:\ftc-tmp"

echo [1/4] Control Hub araniyor...
"%ADB%" wait-for-device

echo [2/4] Derleniyor...
call gradlew.bat assembleDebug --console=plain -q
if errorlevel 1 (
    echo DERLEME HATASI. Yukaridaki hatayi oku.
    pause
    exit /b 1
)

echo [3/4] Robota yukleniyor...
"%ADB%" install -r TeamCode\build\outputs\apk\debug\TeamCode-debug.apk
if errorlevel 1 (
    echo YUKLEME HATASI.
    pause
    exit /b 1
)
"%ADB%" push robot-config\Kemerburgaz.xml /sdcard/FIRST/Kemerburgaz.xml >nul
"%ADB%" shell monkey -p com.qualcomm.ftcrobotcontroller -c android.intent.category.LAUNCHER 1 >nul 2>&1

echo [4/4] Kontrol sayfasi aciliyor...
"%ADB%" forward tcp:8090 tcp:8090 >nul
timeout /t 8 /nobreak >nul
start "" http://localhost:8090

echo.
echo Tamam. USB ile: http://localhost:8090   Wi-Fi ile: http://192.168.43.1:8090
pause
