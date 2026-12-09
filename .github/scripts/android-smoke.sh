#!/usr/bin/env bash
# Instala o APK no emulador, abre o app, navega pelas abas e imprime qualquer crash.
set -u
APK="android/app/build/outputs/apk/debug/app-debug.apk"
PKG="br.com.mangaq"

adb install -r "$APK"
adb logcat -c

adb shell am start -W -n "$PKG/.MainActivity"
sleep 25   # carrega a tela inicial (rede)

# Barra inferior: Início, Explorar, Biblioteca, Ajustes (coordenadas para 1080x2400)
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | cut -dx -f1)
H=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | cut -dx -f2)
Y=$((H - H / 25))
for i in 3 5 7 1; do
  adb shell input tap $((W * i / 8)) "$Y"
  sleep 6
done

adb exec-out screencap -p > screen.png || true

echo "================ CRASHES ================"
adb logcat -d -b crash
echo "================ FATAL / AndroidRuntime ================"
adb logcat -d | grep -E "AndroidRuntime|FATAL EXCEPTION|$PKG" -A 40 | head -400
echo "========================================="

if adb logcat -d -b crash | grep -q "FATAL EXCEPTION"; then
  echo "CRASH DETECTADO"
  exit 1
fi
echo "Sem crash"
