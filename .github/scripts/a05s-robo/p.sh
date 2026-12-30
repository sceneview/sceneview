# Seance du 31/12 sur l'A05s, cote telephone.
c=$1; shift
case $c in
neuf) svc power stayon true; logcat -G 16M; pm clear $1; echo "DEPART $(date +%T) $(dumpsys battery | grep temperature) $(cat /proc/meminfo | grep MemAvailable)"; shift; am start -S -W -n "$@";;
cold) svc power stayon true; logcat -G 16M; am force-stop $1; sleep 2; echo "DEPART $(date +%T) $(dumpsys battery | grep temperature) $(cat /proc/meminfo | grep MemAvailable)"; shift; am start -S -W -n "$@";;
splat) svc power stayon true; logcat -G 16M; setprop log.tag.SplatDetail VERBOSE; echo "SPLAT_PROP=$(getprop log.tag.SplatDetail)"; pm clear $1; echo "DEPART $(date +%T) $(dumpsys battery | grep temperature) $(cat /proc/meminfo | grep MemAvailable)"; shift; am start -S -W -n "$@";;
canyon2) p=$(logcat -d -s CanyonQa:I | sed -n 's/.*JOUR_PACK=//p' | tail -n 1); pm clear $1; echo "DEPART2 $(date +%T) $(dumpsys battery | grep temperature) $(cat /proc/meminfo | grep MemAvailable)"; shift; if [ -n "$p" ]; then am start -S -W -n "$@" --es day_pack "$p"; else am start -S -W -n "$@"; fi;;
attend) svc power stayon true >/dev/null 2>&1 || true; timeout $3 logcat -v raw -s $1:V | { grep -m 1 -E "$2"; pkill -f "logcat -v raw -s $1:V" || true; }; echo "$(date +%T) $(dumpsys battery | grep temperature)";;
attendn) timeout $4 logcat -v raw -s $1:V | { n=$3; while IFS= read -r l; do case "$l" in *"$2"*) n=$((n-1)); [ "$n" -le 0 ] && { echo "$l"; break; };; esac; done; pkill -f "logcat -v raw -s $1:V" || true; }; echo "$(date +%T) $(dumpsys battery | grep temperature)";;
step) am broadcast -p $1 -a io.github.sceneview.demo.QA_NEXT >/dev/null;;
next) am broadcast -p $1 -a io.github.sceneview.demo.QA_NEXT_PAGE >/dev/null;;
table) logcat -d -v time -s $1:V | grep -E "TABLE|FIN|OUVERT|CADENCE|MEM|ETAPE|PHOTO|SHOT_READY|SPLAT_JUMP|PREMIERS|COUVERTURE|SCENE_PRETE|SplatDetailVerbose|VERDICT|FIRST_FRAME|COVER_LIFTED|SCENE_READY|CANYON_BUILT|SKY_LOADED|DRONE_LOADED|JOUR_PACK|WALK_ERROR|NO_FRAMES_DRAWN" || true;;
splatlog) echo "SPLATDETAIL_LINES=$(logcat -d -s SplatDetail:V | grep -c 'SplatDetail' || true)"; logcat -d -v time -s SplatDetail:V | head -n 50; echo "---"; logcat -d -v time -s SplatDetail:V | tail -n 50; echo "ADRENO_GSL=$(logcat -d | grep -c 'Adreno-GSL' || true)"; echo "OOM_ERR=$(logcat -d | grep -cE 'OutOfMemoryError|onMemoryLimit' || true)";;
rtable) echo "=== LAUNCH_TIMING ==="; logcat -d -v time -s LaunchQa:V || true; echo "=== ANDROID_DISPLAYED ==="; logcat -d -v time | grep -E "(Displayed|Fully drawn).*io\.github\.sceneview\.demo" || true; echo "=== BG_LOAD ==="; echo "VENDING_LINES=$(logcat -d | grep -c 'com.android.vending' || true) DEX2OAT_LINES=$(logcat -d | grep -c 'dex2oat' || true)"; dumpsys cpuinfo | head -n 20 || true;;
esac
