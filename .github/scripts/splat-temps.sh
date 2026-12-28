#!/usr/bin/env bash
# The same package as the slim one, with the emulator's own code in it.
set -u
P=io.github.sceneview.demo.$1; mkdir -p captures
adb shell wm density 210
# What the phone gets, plus x86_64: the assets left out must not be missed.
cp full/app.apk emu.zip
zip -q -d emu.zip 'assets/models/*' 'assets/audio/*' 'assets/mediapipe/*' 'assets/rerun/*' 'assets/procedural/*' 'assets/augmented_images/*' 'assets/environments/*' 'assets/ar-recordings/*' 'assets/mlkit*' 'assets/CHANGELOG.md' 'lib/*/libmediapipe*' 'lib/*/libmlkit*' 'lib/*/libLiteRt*' 'assets/previews/*' 'assets/*.task' 'META-INF/*.SF' 'META-INF/*.RSA' 'META-INF/MANIFEST.MF' -x 'assets/environments/neutral/*' || true
rm -rf dex && mkdir dex && (cd dex && unzip -q ../emu.zip '*.dex' && zip -q -9 ../emu.zip *.dex)
T=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1)
$T/zipalign -f -P 16 4 emu.zip emu.apk
$T/apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey emu.apk
adb install -r emu.apk
adb logcat -c
adb shell setprop log.tag.SplatDetail VERBOSE
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1
for i in $(seq 1 90); do
  sleep 4
  [ $((i % 3)) = 0 ] && [ $i -lt 50 ] && adb exec-out screencap -p > captures/$(printf %02d $i).png
  adb logcat -d -s SplatTemps | grep -q SPLAT-TEMPS-FIN && break
done
sleep 15; adb exec-out screencap -p > captures/fin.png
adb logcat -d -s SplatTemps SplatDetail AndroidRuntime Filament Sceneview > captures/log.txt; tail -90 captures/log.txt
adb logcat -d -s SplatTemps | grep -q SPLAT-TEMPS-FIN || exit 1
# A process killed in the middle of a step: the next opening goes on after it.
adb logcat -c; A=$P/io.github.sceneview.demo.SplatTempsQaActivity
adb shell am start -S -W -n $A; sleep 45; adb shell am force-stop $P; adb shell am start -W -n $A
for i in $(seq 1 60); do sleep 4; adb logcat -d -s SplatTemps | grep -q SPLAT-TEMPS-FIN && break; done
sleep 8; adb exec-out screencap -p > captures/reprise.png
adb logcat -d -s SplatTemps AndroidRuntime > captures/reprise.txt; grep -E "OUVERT|TABLE|FIN" captures/reprise.txt
grep -q "ARRET DU PROCESSUS" captures/reprise.txt && grep -q SPLAT-TEMPS-FIN captures/reprise.txt
