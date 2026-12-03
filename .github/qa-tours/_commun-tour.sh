# Fonctions communes des tours complets (sourcé, jamais lancé seul).
# Taps par libellé (dump uiautomator), pas par coordonnées. Une étape introuvable est notée, le tour continue.
OUT=${SORTIE:-/tmp/tour}; mkdir -p "$OUT"
a() { adb shell "$@"; }
pause() { sleep "$1"; }
# An "isn't responding" dialog (slow CI emulator) is noted then dismissed with Wait, so the tour goes on.
anr_wait() { local xy; xy=$(center_of "Wait" 2>/dev/null) || return 0; [ -n "$xy" ] || return 0
  a uiautomator dump /sdcard/tour-ui.xml >/dev/null 2>&1; a cat /sdcard/tour-ui.xml 2>/dev/null | grep -q "responding" || return 0
  echo "ANR : Wait"; a input tap $xy; sleep 2; }
shot() { anr_wait; adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null; echo "shot $1"; }
read -r W H < <(a wm size | sed -E 's/.* ([0-9]+)x([0-9]+).*/\1 \2/')
center_of() {
  a uiautomator dump /sdcard/tour-ui.xml >/dev/null 2>&1
  a cat /sdcard/tour-ui.xml 2>/dev/null | python3 -c '
import re, sys, html
want = sys.argv[1]
for m in re.finditer(r"<node [^>]*>", sys.stdin.read()):
    n = m.group(0)
    t = re.search(r"\btext=\"([^\"]*)\"", n); d = re.search(r"content-desc=\"([^\"]*)\"", n)
    if want in (html.unescape(t.group(1) if t else ""), html.unescape(d.group(1) if d else "")):
        x1, y1, x2, y2 = map(int, re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", n).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2); break' "$1"
}
tap_text() {  # tap_text "Texte" [essais]
  local xy tries=${2:-3}
  for _ in $(seq "$tries"); do
    xy=$(center_of "$1"); [ -n "$xy" ] && { a input tap $xy; echo "tap « $1 » ($xy)"; return 0; }
    pause 1
  done
  echo "introuvable : « $1 »"; return 1
}
up()   { a input swipe $((W/2)) $((H*75/100)) $((W/2)) $((H*30/100)) "${1:-350}"; }
down() { a input swipe $((W/2)) $((H*30/100)) $((W/2)) $((H*75/100)) "${1:-350}"; }
back() { a input keyevent KEYCODE_BACK; }
night() { a cmd uimode night "$1" >/dev/null; }
