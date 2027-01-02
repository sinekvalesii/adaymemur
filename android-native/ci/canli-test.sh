#!/usr/bin/env bash
# 1) Canlı eşitleme testi (debug)  2) Yayın sürümü (küçültülmüş, imzalı) açılıyor mu
PKG=com.selcukyus.adaymemur
adb logcat -c
./gradlew --no-daemon connectedDebugAndroidTest; SONUC=$?
adb logcat -d -s AMTEST:I TestRunner:E AndroidRuntime:E | tail -60
[ $SONUC -eq 0 ] || exit 1
adb uninstall $PKG >/dev/null 2>&1; adb uninstall $PKG.test >/dev/null 2>&1
adb install app/build/outputs/apk/release/app-release.apk || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity; sleep 15
for i in 1 2 3; do
  adb shell uiautomator dump /sdcard/u.xml >/dev/null; echo "EKRAN$i: $(adb shell cat /sdcard/u.xml | grep -o 'text="[^"]\+"' | head -14 | tr '\n' ' ')"
  T=$(adb shell cat /sdcard/u.xml | grep -oE 'text="(Atla|Başla|Devam|Geç)"[^>]*bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+,[0-9]+' | tr ',\n' '  ')
  set -- $T; [ $# -ge 4 ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 6
done
adb shell monkey -p $PKG --pct-syskeys 0 --throttle 250 -s 7 150 | tail -2
adb logcat -d -s AndroidRuntime:E | tail -40 | tee /tmp/cokme.txt
grep -q "FATAL EXCEPTION" /tmp/cokme.txt && { echo "::error::Yayın sürümü çöktü"; exit 1; }
adb shell pidof $PKG && echo "YAYIN SURUMU CALISIYOR"
