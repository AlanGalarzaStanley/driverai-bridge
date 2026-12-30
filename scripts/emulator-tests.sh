#!/usr/bin/env bash
# Pruebas en emulador: instala, concede permisos de prueba vía adb (equivalente a que el usuario
# los active a mano) y corre las pruebas instrumentadas. Guarda capturas y logcat como evidencia.
# Si la primera pasada falla, reintenta UNA vez: los logs de los runs 300, 306 y 307 muestran
# fallos intermitentes de UI/proceso con el emulador ya arrancado.
set -x
OUT=emulator-artifacts; mkdir -p $OUT
PKG=ar.driverai.bridge

adb wait-for-device
boot_deadline=$((SECONDS + 120))
until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
  if [ "$SECONDS" -ge "$boot_deadline" ]; then
    echo "El emulador no completó el arranque a tiempo" | tee $OUT/boot.txt
    exit 1
  fi
  sleep 2
done
adb shell input keyevent 82 || true

adb install -r app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell getprop ro.build.version.release > $OUT/android-version.txt
adb logcat -c
# Permisos de prueba: superposición y servicio de accesibilidad
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.capture.DriverAccessibilityService
adb shell settings put secure accessibility_enabled 1
sleep 3
adb shell dumpsys accessibility | grep -i driverai > $OUT/a11y-dumpsys.txt || true

run_instrument() {
  local dest="$1"
  adb shell am instrument -w -r $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee "$dest"
  local rc=0
  grep -q "FAILURES!!!" "$dest" && rc=1
  grep -q "Process crashed" "$dest" && rc=1
  grep -q "OK (" "$dest" || rc=1
  return $rc
}

if run_instrument $OUT/instrument.txt; then
  RC=0
else
  echo "Primera pasada instrumentada falló; reintento único" | tee $OUT/retry.txt
  cp $OUT/instrument.txt $OUT/instrument-intento1.txt
  adb shell am force-stop $PKG || true
  adb shell am force-stop $PKG.test || true
  sleep 2
  if run_instrument $OUT/instrument.txt; then
    RC=0
    echo "Reintento OK" | tee -a $OUT/retry.txt
  else
    RC=1
    echo "Reintento también falló" | tee -a $OUT/retry.txt
  fi
fi

# Evidencia visual tomada por las pruebas (UiDevice.takeScreenshot)
mkdir -p $OUT/screens
for f in $(adb shell run-as $PKG ls files | tr -d '\r' | grep '\.png$'); do
  adb exec-out run-as $PKG cat files/$f > $OUT/screens/$f
done
adb shell am start -n $PKG/.ui.MainActivity
sleep 3
adb exec-out screencap -p > $OUT/inicio.png
adb shell dumpsys meminfo $PKG | head -30 > $OUT/meminfo.txt
adb shell dumpsys batterystats $PKG | head -60 > $OUT/batterystats.txt || true
adb logcat -d | grep -iE "driverai|AndroidRuntime|FATAL" > $OUT/logcat.txt || true
exit $RC
