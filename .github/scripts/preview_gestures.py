#!/usr/bin/env python3
"""Touches screens of the demo on a running emulator, QA mode off, and says what looks wrong.

    preview_gestures.py <demo ids> <gestures> <debug.apk> <out folder>
    preview_gestures.py <demo ids> <gestures>                             only checks what is asked

preview.yml calls it. Gestures are `auto` (AUTO below) or a list. A comma waits for the screen to come
to rest, a `+` does not. Places are percents of the screen, a pinch above 1 spreads the fingers:

    tap 50 43, drag 50 43 80 43 + drag 50 43 20 43, pinch 2

QA mode stops the simulations, so its captures cannot show a scene that never calms down. Here each
gesture is followed by a wait: three seconds without a change, and the screen is at rest. The out
folder gets <demo>.png (every gesture, before, during and after), <demo>.webm (the film) and
summary.md. What looks wrong is a warning, for a person to judge on the film: the software GPU draws a
few frames per second. Only a crash, or an emulator that went away, fails the run.
"""

from datetime import datetime, timedelta
import math
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time

AUTO = ("tap 50 33, tap 50 43, tap 50 53, drag 50 43 80 43, drag 50 43 80 43 + drag 50 43 20 43, "
        "drag 10 62 45 62, pinch 2, pinch 0.5")
PACKAGE = "io.github.sceneview.demo.qa"
WIDTH, HEIGHT = 360, 800  # The screen of the emulator. At the size of a phone, a frame takes two seconds.
OPENING = 45  # Seconds before the first gesture: a first Filament frame on a software GPU.
REST = 3.0  # Seconds without a change.
# How long a scene may move after the finger left. The software GPU draws a few frames per second, and a
# simulation advances by some 50 ms per frame at most: a hundred frames are five seconds of a phone.
PATIENCE, FRAMES, LIMIT = 15.0, 100, 45.0
DRAG_MS = 1500
# Squares of 4 x 4 pixels, out of 18,000, that change by more than 6 levels out of 255. A scene at rest that
# is drawn again sparkles by hundreds of lone pixels, and by no square. A small ball that moves changes 20.
CHANGED = 2


def parse(text):
    """'tap 50 43, pinch 2 + pinch 0.5' -> [[('tap', 50, 43)], [('pinch', 2), ('pinch', 0.5)]]"""
    steps = []
    for step in (AUTO if text.strip() == "auto" else text).split(","):
        moves = []
        for move in step.split("+"):
            match = re.fullmatch(r"\s*(tap|drag|pinch|wait|dark|font|land|port|home|app|lock|ltap|ldrag)((?:\s+\d+(?:\.\d+)?)+)\s*", move)
            name, numbers = (match[1], [float(n) for n in match[2].split()]) if match else ("", [])
            top = 5 if name == "pinch" else 100
            if len(numbers) != {"tap": 2, "drag": 4, "pinch": 1, "wait": 1, "dark": 1, "font": 1, "land": 1, "port": 1, "home": 1, "app": 1, "lock": 1, "ltap": 2, "ldrag": 4}.get(name) or not all(0 < n < top for n in numbers):
                raise ValueError(f"`{move.strip()}` is not a gesture: tap X Y, drag X Y X Y (percents) or pinch SCALE")
            moves.append((name, *numbers))
        steps.append(moves)
    return steps


def write(step):
    return " + ".join(" ".join([name, *(f"{n:g}" for n in numbers)]) for name, *numbers in step)


def command(step):
    """One line for `adb shell`, so that nothing waits between the gestures of a step."""
    lines = []
    for name, *n in step:
        at = [round(v * (HEIGHT if i % 2 else WIDTH) / 100) for i, v in enumerate(n)]
        lines.append({
            "tap": lambda: f"input tap {at[0]} {at[1]}",
            "wait": lambda: f"sleep {n[0]:g}",
            "home": lambda: f"input keyevent 3; sleep {n[0]:g}",
            "app": lambda: f"am start -f 0x30000000 -n {PACKAGE}/io.github.sceneview.demo.MainActivity >/dev/null; sleep 3",
            "lock": lambda: f"input keyevent 223; sleep {n[0]:g}",
            "port": lambda: "settings put system user_rotation 0; sleep 6; input keyevent 224; wm dismiss-keyguard",
            "ltap": lambda: f"input tap {round(n[0] * HEIGHT / 100)} {round(n[1] * WIDTH / 100)}",
            "ldrag": lambda: f"input swipe {round(n[0] * HEIGHT / 100)} {round(n[1] * WIDTH / 100)} "
                             f"{round(n[2] * HEIGHT / 100)} {round(n[3] * WIDTH / 100)} {DRAG_MS}",
            "dark": lambda: "cmd uimode night yes; sleep 3",
            "font": lambda: f"settings put system font_scale {n[0]:g}; sleep 6",
            "land": lambda: "settings put system accelerometer_rotation 0; settings put system user_rotation 1; sleep 6",
            "drag": lambda: f"input swipe {at[0]} {at[1]} {at[2]} {at[3]} {DRAG_MS}",
            # `input` has one finger: the debug app plays the second one (QaGestures.kt).
            "pinch": lambda: f"am broadcast -p {PACKAGE} -a io.github.sceneview.demo.QA_GESTURE --es gesture pinch "
                             f"--ef scale {n[0]} --el ms {DRAG_MS} >/dev/null; sleep {DRAG_MS / 1000 + 0.2}",
        }[name]())
    return "; ".join(lines)


def verdict(changes, up, now, lively=False):
    """'calm' once nothing moved for REST seconds, 'moving' once it had time to, else nothing yet."""
    if now - max([up, *changes]) >= REST:
        return "calm"
    since = now - up
    if since > REST if lively else since > LIMIT or since > PATIENCE and sum(at > up for at in changes) >= FRAMES:
        return "moving"
    return ""


def judge(step, changes, up, now, calm, buzzes, lively=False, restless=False):
    """What looks wrong at `now`. `changes`: when the picture changed; `up`: when the finger left; `calm`:
    whether the screen came to rest; `buzzes`: vibrations after the finger left; `lively`: it moved before
    anyone touched it; `restless`: the gesture before did not let it rest."""
    alerts = []
    slides = any(name in ("drag", "ldrag", "pinch") for name, *_ in step)
    if slides and not changes:
        alerts.append("nothing on the screen answers this gesture")
    elif slides and changes[0] > up + 1:
        alerts.append(f"frozen under the finger: the first change comes {changes[0] - up:.0f} s after it left")
    if not calm and not lively:
        alerts.append(f"still moving {now - up:.0f} s and {sum(at > up for at in changes)} frames after the finger left"
                      + (", as after the gesture before" if restless else ""))
    if buzzes >= (4 if calm or lively else 2):
        alerts.append(f"{buzzes} vibrations with nobody touching")
    return alerts


def cause(log):
    """The exception, or the signal of native code, that closed the app."""
    name = re.escape(PACKAGE)
    found = (re.search(rf"Process: {name}, PID.*\n.*?AndroidRuntime: (.*)", log)
             or re.search(rf">>> {name} <<<(?:.*\n)*?.*?(signal \d.*)", log))
    return found[1].strip() if found else ""


def adb(*args, timeout=60):
    try:
        return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout).stdout.strip()
    except subprocess.TimeoutExpired:
        return ""


def picture():
    """The screen, read on the host: a capture by the guest can take the emulator down."""
    from PIL import Image
    for _ in range(3):
        with tempfile.TemporaryDirectory() as folder:
            adb("emu", "screenrecord", "screenshot", folder)
            for file in Path(folder).glob("*.png"):
                return Image.open(file).convert("RGB")
    raise Lost


def difference(before, after):
    from PIL import ImageChops
    before, after = (image.crop((0, HEIGHT // 25, WIDTH, HEIGHT)).reduce(4) for image in (before, after))  # No clock.
    return sum(ImageChops.difference(before, after).convert("L").histogram()[7:])


def vibrations(since):
    """How many times the app asked the phone to vibrate since then."""
    times = re.findall(rf"startTime: (.+?[AP]M), .*opPkg: {re.escape(PACKAGE)}", adb("shell", "dumpsys", "vibrator"))
    return sum(datetime.strptime(t.replace("\u202f", " "), "%b %d, %Y, %I:%M:%S %p") > since for t in times)


def clock():
    return datetime.strptime(adb("shell", "date", "+%F_%T"), "%Y-%m-%d_%H:%M:%S")


class Lost(Exception):
    """The emulator or its Android went away: says nothing about the screen."""


class Screen:
    def __init__(self, demo, out):
        self.demo, self.out = demo, out
        self.rows, self.films, self.last = [], [], None
        adb("shell", "am", "force-stop", PACKAGE)
        adb("logcat", "-c")
        self.android = adb("shell", "pidof", "system_server")
        which = [] if demo == "home" else ["--es", "demo", demo]
        adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/io.github.sceneview.demo.MainActivity", *which,
            "--es", "telemetry_consent", "denied")
        time.sleep(OPENING)

    def film(self):
        """The emulator stops a film after three minutes: a new one starts before that."""
        if self.films and time.time() - self.started < 140:
            return
        if self.films:
            adb("emu", "screenrecord", "stop")
        self.films.append(self.out / f"{self.demo}{'-' + str(len(self.films) + 1) if self.films else ''}.webm")
        # Small on purpose: the film is encoded by the processor that also draws the scene.
        adb("emu", "screenrecord", "start", "--size", f"{WIDTH}x{HEIGHT}", "--fps", "10", "--bit-rate", "400000",
            "--time-limit", "178", str(self.films[-1]))
        self.started = time.time()

    def play(self, step, lively=False):
        """Plays one step, watches until the screen rests, and keeps what it saw."""
        self.film()
        begun, up, looks = time.time(), None, []
        before = self.last or picture()
        hand = subprocess.Popen(["adb", "shell", command(step)], stdout=subprocess.DEVNULL) if step else None
        while True:
            if up is None and (hand is None or hand.poll() is not None):
                up, left = time.time() - begun, clock()
            image, now = picture(), time.time() - begun
            looks.append((now, difference(self.last or before, image), image))
            self.last = image
            changes = [at for at, changed, _ in looks if changed > CHANGED]
            if up is not None and (end := verdict(changes, up, now, lively)):
                break
        # The answer to the finger itself may come with the frame after it left.
        buzzes = vibrations(left + timedelta(seconds=1))
        self.sound(step)
        calm, restless = end == "calm", bool(self.rows) and not self.rows[-1]["calm"]
        alerts = judge(step, changes, up, now, calm, buzzes, lively, restless) if step else []
        during = [look for look in looks if look[0] <= up] or looks[:1]
        after = [look for look in looks if look[0] > up][:-1] or looks[-1:]
        # After the finger left, the two pictures that differ most from the one before them: a scene that
        # shakes shows it there.
        shaken = sorted(sorted(after, key=lambda look: -look[1])[:2], key=lambda look: look[0])
        self.rows.append({
            "step": step, "film": begun - self.started, "calm": calm, "buzzes": buzzes, "alerts": alerts, "up": up,
            "rest": f"{max([up, *changes]) - up:.0f} s after" if step and calm else "yes" if calm else "keeps moving",
            "motion": [look[:2] for look in looks],
            "tiles": [("before", before), ("finger up", during[-1][2]),
                      *((f"+ {at - up:.1f} s", image) for at, _, image in (*shaken, looks[-1]))],
        })
        print(f"[gestures] {self.demo} {write(step) or 'opened'}: {self.rows[-1]['rest']}, {len(looks)} looks, "
              f"{len(changes)} changes, {now:.0f} s {alerts or ''}", flush=True)
        return calm

    def sound(self, step):
        """What the players of the app do, as the system sees them."""
        uid = re.search(r"userId=(\d+)", adb("shell", "dumpsys", "package", PACKAGE))
        lines = [l.strip() for l in adb("shell", "dumpsys", "audio").splitlines()
                 if uid and f"u/pid:{uid[1]}/" in l and "AudioPlaybackConfiguration" in l]
        with open(self.out / f"{self.demo}-audio.txt", "a") as f:
            f.write(f"{write(step) or 'opened'}: {lines}\n")

    def crash(self):
        """What closed the app, or nothing. An app that only stopped answering is a warning: this GPU is slow."""
        log = adb("logcat", "-d")
        found = cause(log)
        if f"ANR in {PACKAGE}" in log and self.rows:
            self.rows[-1]["alerts"].append("Android says that the app does not answer")
            adb("logcat", "-c")
        if not found and adb("shell", "pidof", PACKAGE):
            return ""
        if adb("get-state") != "device" or adb("shell", "pidof", "system_server") != self.android:
            raise Lost
        (self.out / f"{self.demo}-logcat.txt").write_text(log)
        return f"The app crashed: {found}" if found else "The app is gone"


def board(rows, path):
    """Two gestures per line: five pictures each, then how much moved over time, in red when the finger left."""
    from PIL import Image, ImageDraw
    width, height, head, foot = 180, 400, 38, 46
    block, line = 5 * width + 20, head + height + foot
    sheet = Image.new("RGB", (2 * block, -(-len(rows) // 2) * line), (13, 17, 23))
    draw = ImageDraw.Draw(sheet)
    for n, row in enumerate(rows):
        x, y = n % 2 * block, n // 2 * line
        draw.text((x + 4, y + 2), f"{n}. {write(row['step']) or 'before any gesture'}   at rest: {row['rest']}",
                  (230, 237, 243), font_size=15)
        draw.text((x + 4, y + 20), "; ".join(row["alerts"]), (255, 123, 114), font_size=14)
        for i, (label, image) in enumerate(row["tiles"]):
            tile = image.resize((width, height))
            pen = ImageDraw.Draw(tile)
            for name, *place in [m for m in row["step"] if m[0] in ("tap", "drag")] if i == 0 else []:
                spots = [(place[j] * width / 100, place[j + 1] * height / 100) for j in range(0, len(place) - 1, 2)]
                pen.line(spots, (255, 60, 60), 3)
                for spot in spots[:1]:
                    pen.circle(spot, 8, outline=(255, 60, 60), width=3)
            pen.rectangle((0, 0, 62, 15), (13, 17, 23))  # Over the clock, which nobody needs.
            pen.text((4, 0), label, (230, 237, 243), font_size=12)
            sheet.paste(tile, (x + i * width, y + head))
        floor, scale = y + line - 6, (5 * width - 12) / row["motion"][-1][0]
        for at, changed in row["motion"]:
            tall = min(40, 3 * math.log2(changed / CHANGED) + 3) if changed > CHANGED else 1
            draw.line((x + 4 + at * scale, floor, x + 4 + at * scale, floor - tall), (88, 166, 255), 4)
        draw.line((x + 4 + row["up"] * scale, floor, x + 4 + row["up"] * scale, floor - 40), (255, 60, 60), 1)
    sheet.save(path)


def main(demos, gestures, apk=None, out=None):
    try:
        steps = parse(gestures)
    except ValueError as wrong:
        sys.exit(f"::error::{wrong}")
    demos = [demo for demo in re.split(r"[,\s]+", demos) if demo]
    if wrong := [demo for demo in demos if not re.fullmatch(r"[a-z0-9-]+", demo)]:
        sys.exit(f"::error::With gestures, a demo is an id alone: {', '.join(wrong)}")
    if not apk:
        return False
    out = Path(out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    subprocess.run(["adb", "install", "-r", "-g", apk], check=True, timeout=300)
    for line in ("wm density 140", "cmd uimode night no",
                 # The emulator starts without animations, and the demo keeps still when they are off.
                 *(f"settings put global {name} 1" for name in
                   ("animator_duration_scale", "transition_animation_scale", "window_animation_scale"))):
        adb("shell", line)

    summary, failed = [], False
    for demo in demos:
        crash, screen = "", Screen(demo, out)
        try:
            lively = not screen.play([])
            for step in steps:
                if crash := screen.crash():
                    break
                screen.play(step, lively)
            crash = crash or screen.crash()
        except Lost:
            crash = "The emulator went away, which says nothing about the screen: run it again"
        adb("emu", "screenrecord", "stop")
        time.sleep(2)  # The film is closed.
        if screen.rows:
            board(screen.rows, out / f"{demo}.png")
        alerts = [f"{n}. {write(row['step'])}: {'; '.join(row['alerts'])}"
                  for n, row in enumerate(screen.rows) if row["alerts"]]
        summary += [f"### {demo}", ""] + ([f"**{crash}**", ""] if crash else [])
        if screen.rows and not screen.rows[0]["calm"]:
            alive = "Moves before anyone touches it: whether it comes to rest is for you to see on the film."
            summary += [alive, ""]
            print(f"::notice title={demo}::{alive}")
        summary += ["| | Gesture | Film | At rest | Vibrations after | Looks wrong |", "|---|---|---|---|---|---|"]
        summary += [f"| {n} | {write(row['step']) or 'none'} | {int(row['film'] // 60)}:{int(row['film'] % 60):02d} | "
                    f"{row['rest']} | {row['buzzes']} | "
                    f"{'; '.join(row['alerts'])} |" for n, row in enumerate(screen.rows)] + [""]
        if crash:
            failed = True
            print(f"::error title={demo}::{crash}")
        if alerts:
            print(f"::warning title={demo}::{'%0A'.join(alerts)}")
    text = "\n".join(summary)
    print(text)
    (out / "summary.md").write_text(text)
    if page := os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(page, "a") as file:
            file.write(text)
    return failed


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))
