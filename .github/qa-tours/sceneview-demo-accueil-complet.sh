#!/usr/bin/env bash
# Tour complet, partie 1 : la coquille de la démo SceneView (~170 s, filmé). Premier lancement, carrousel,
# défilement de la vitrine, recherche (résultat, vide), What's new, Support, menu ⋮, onglets AR et About,
# crédits, puis passages d'onglet en sombre (le flash blanc AR → 3D du 01/12 se voit sur fond sombre).
# Écrit le 03/12 par l'audit UX à l'écran (plans/audit-ux-2026-12/sceneview-demo.md).
set -u
P=${SV_PACKAGE:-io.github.sceneview.demo.qa}
source "$(dirname "$0")/_commun-tour.sh"
[ -n "${APK:-}" ] && [ -f "$APK" ] && adb install -r "$APK" >/dev/null && echo "installé : $APK"
night no; a am force-stop "$P"; a pm clear "$P" >/dev/null; pause 1
a monkey -p "$P" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; pause 8
shot 01-premier-lancement
for _ in 1 2 3; do a input swipe $((W*85/100)) $((H*28/100)) $((W*15/100)) $((H*28/100)) 300; pause 3; done
shot 02-carrousel
for _ in 1 2 3 4 5; do up; pause 1.5; done; shot 03-vitrine-bas
for _ in 1 2 3 4 5 6; do down 250; pause 0.6; done; pause 2
tap_text "Search demos"; pause 2; a input text shadow; pause 2; shot 04-recherche
a input keyevent KEYCODE_MOVE_END; for _ in 1 2 3 4 5 6; do a input keyevent 67; done; a input text zzzz; pause 2; shot 05-recherche-vide
tap_text "Close search"; pause 2; back; pause 1
tap_text "What's new"; pause 3; shot 06-whatsnew; up; pause 2; up; pause 2; back; pause 3
tap_text "More options"; pause 2; shot 07-menu; back; pause 1
tap_text "Support SceneView"; pause 3; shot 08-support; back; pause 2
tap_text "AR"; pause 4; shot 09-ar; up; pause 2; up; pause 2
tap_text "About"; pause 3; shot 10-about; up; pause 2; up; pause 2
tap_text "Credits & model attribution"; pause 3; shot 11-credits; back; pause 2
tap_text "3D"; pause 4
night yes; pause 4; shot 12-sombre-vitrine
tap_text "AR"; pause 4; tap_text "3D"; pause 4; tap_text "About"; pause 3; tap_text "3D"; pause 4
shot 13-sombre-retour
night no
echo "tour terminé"
