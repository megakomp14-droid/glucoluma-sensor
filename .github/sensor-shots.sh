#!/bin/bash
# Screenshots of the GlucoLuma Sensor module on an emulator (no sensor attached).
set -x
OUT=shots; mkdir -p $OUT
adb root; sleep 5; adb wait-for-device
APK=$(find Common/build/outputs/apk -name "*.apk" | head -1)
adb install -r -g "$APK" || adb install -r "$APK"
PKG=$(adb shell pm list packages | tr -d '\r' | grep -i glucoluma | head -1 | cut -d: -f2)
echo "PKG=$PKG"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell settings put global window_animation_scale 0
adb shell cmd uimode night no || true
shot(){ sleep "${2:-6}"; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1 $(stat -c%s $OUT/$1.png)"; }
ACTS="Setup Menu Sensors Sounds Settings Stats Gs1 Companion Expert"
for L in en-US ru-RU uk-UA; do
  adb shell setprop persist.sys.locale $L; adb shell setprop ctl.restart zygote; sleep 40; adb wait-for-device
  adb shell input keyevent 82 || true
  adb shell am force-stop $PKG
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1; shot "$L-0-home" 10
  for A in $ACTS; do
    adb shell am start -n $PKG/tk.glucodata.glucoluma.GlucoLuma${A}Activity; shot "$L-$A" 5
    adb shell input keyevent 4; sleep 1
  done
done
adb logcat -d | grep -iE "AndroidRuntime|FATAL" | tail -40 > $OUT/crash.txt || true
ls -la $OUT
