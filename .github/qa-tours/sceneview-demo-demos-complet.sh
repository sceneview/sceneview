#!/usr/bin/env bash
# Tour complet, partie 2 : Model Viewer de bout en bout puis une démo de chaque famille 3D (~175 s, filmé).
# Ouvre les démos par lien profond (extra « demo », variante debug), pour que le film montre l'arrivée de chacune.
# Écrit le 03/12 par l'audit UX à l'écran (plans/audit-ux-2026-12/sceneview-demo.md).
set -u
P=${SV_PACKAGE:-io.github.sceneview.demo.qa}
source "$(dirname "$0")/_commun-tour.sh"
ACT="$P/io.github.sceneview.demo.MainActivity"
[ -n "${APK:-}" ] && [ -f "$APK" ] && adb install -r "$APK" >/dev/null && echo "installé : $APK"
night no; a am force-stop "$P"
demo() { a am start -W -n "$ACT" --es telemetry_consent denied --es demo "$1" >/dev/null 2>&1; pause "${2:-7}"; shot "demo-$1"; }
demo model-viewer 9
a input swipe $((W*25/100)) $((H*45/100)) $((W*75/100)) $((H*45/100)) 600; pause 2
tap_text "Models"; pause 3; up; pause 2; shot mv-models; back; pause 2
tap_text "Lighting"; pause 3; shot mv-lighting; back; pause 2
tap_text "Demo settings"; pause 3; shot mv-settings; back; pause 2
tap_text "Full screen"; pause 3; tap_text "Exit full screen"; pause 2
for d in materials lighting contact-shadow-preview geometry rolling-balls camera-gestures camera-path \
         two-d-in-three-d matter cosmos animation-physics model-thumbnails; do demo "$d" 7; done
back; pause 3
echo "tour terminé"
