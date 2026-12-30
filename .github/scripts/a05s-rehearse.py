"""Rehearses the Firebase Test Lab Robo scripts (essai-s/a/c.json) on the CI emulator."""
from __future__ import annotations

import json
import shlex
import subprocess
import sys
import time
from pathlib import Path

PKG = "io.github.sceneview.demo.a05s489"
MAIN_ACTIVITY = f"{PKG}/io.github.sceneview.demo.MainActivity"
ROBO_DIR = Path(__file__).resolve().parent / "a05s-robo"

RUNS = [
    ("s", ROBO_DIR / "essai-s.json"),
    ("a", ROBO_DIR / "essai-a.json"),
    ("c", ROBO_DIR / "essai-c.json"),
]


def adb(*args: str, check: bool = True, capture: bool = True) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["adb", *args],
        check=check,
        text=True,
        capture_output=capture,
    )


def run_robo_shell(cmd: str) -> tuple[int, str, float]:
    t0 = time.monotonic()
    # Firebase Test Lab executes ADB_SHELL_COMMAND by tokenizing on ASCII spaces and passing
    # `argv` directly to UiAutomation.executeShellCommand (where `one(s)` puts `${IFS}` between args).
    if cmd.startswith("sh -c ") and " " not in cmd[6:]:
        body = cmd[6:]
        proc = subprocess.run(
            ["adb", "shell", "sh", "-c", shlex.quote(body)],
            text=True,
            capture_output=True,
        )
    else:
        proc = subprocess.run(["adb", "shell", cmd], text=True, capture_output=True)
    dt = time.monotonic() - t0
    out = (proc.stdout or "") + (proc.stderr or "")
    return proc.returncode, out, dt


def verify_run(key: str, stdout_text: str, logcat_text: str, captures: Path) -> list[str]:
    errs: list[str] = []
    if key == "s":
        if "SPLAT_PROP=VERBOSE" not in stdout_text:
            errs.append("s: SPLAT_PROP=VERBOSE missing in shell stdout")
        if "SplatDetailVerbose=true" not in logcat_text:
            errs.append("s: SplatDetailVerbose=true missing in SplatWalk log")
        if "SPLATDETAIL_LINES=0" in stdout_text or "SPLATDETAIL_LINES=" not in stdout_text:
            errs.append("s: SPLATDETAIL_LINES==0 or missing")
        for marker in ("PREMIERS_POINTS", "SCENE_PRETE", "SETTINGS_BTN_MISSING", "SLIDER_MISSING", "SPLAT-WALK-FIN"):
            if marker.endswith("MISSING"):
                if marker in logcat_text:
                    errs.append(f"s: {marker} logged")
            elif marker not in logcat_text:
                errs.append(f"s: {marker} missing")
        if "SPLAT-WALK-FIN ok=true" not in logcat_text:
            errs.append("s: SPLAT-WALK-FIN ok=true missing (an etape drew 0 frames)")
        for shot in ("01_froid", "02_planche_bilan"):
            p = captures / f"s-{shot}.png"
            if not p.exists() or p.stat().st_size < 10_000:
                errs.append(f"s: missing or tiny screenshot {p.name}")
    elif key == "a":
        if "ADAPTATIF-FIN ok=true" not in logcat_text:
            errs.append("a: ADAPTATIF-FIN ok=true missing")
        if "strips=9" not in logcat_text:
            errs.append("a: expected strips=9 in ADAPTATIF-FIN")
        for subj in ("car", "casque", "oiseau", "scan"):
            if f"PRET {subj} ready=true" not in logcat_text:
                errs.append(f"a: PRET {subj} ready=true missing")
            if f"BILAN {subj} " not in logcat_text or "NO_FRAMES_DRAWN" in logcat_text:
                errs.append(f"a: subject {subj} missing BILAN or had NO_FRAMES_DRAWN")
        for shot in ("01_tableau", "02_bandes_1", "03_bandes_2", "04_bandes_3", "05_bandes_4", "06_bandes_5"):
            p = captures / f"a-{shot}.png"
            if not p.exists() or p.stat().st_size < 10_000:
                errs.append(f"a: missing or tiny screenshot {p.name}")
    elif key == "c":
        for marker in ("FIRST_FRAME", "SCENE_READY", "DUSK_SWAP", "CADENCE jour ", "CADENCE nuit ", "MEM ", "CANYON-FIN ok=true"):
            if marker not in logcat_text:
                errs.append(f"c: {marker} missing")
        for shot in ("01_jour", "02_nuit", "03_tableau"):
            p = captures / f"c-{shot}.png"
            if not p.exists() or p.stat().st_size < 10_000:
                errs.append(f"c: missing or tiny screenshot {p.name}")
    return errs


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit("Usage: a05s-rehearse.py <emu_apk> <captures_dir>")
    apk = Path(sys.argv[1])
    captures = Path(sys.argv[2])
    captures.mkdir(parents=True, exist_ok=True)

    print(f"Installing {apk} ...")
    subprocess.run(["adb", "install", "-r", "-g", str(apk)], check=True)
    adb("shell", "wm", "size", "1080x2400")
    adb("shell", "wm", "density", "450")
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    time.sleep(2)

    all_errors: list[str] = []
    for key, json_path in RUNS:
        print(f"\n=== REHEARSAL {key}: {json_path.name} ===")
        spec = json.loads(json_path.read_text())[0]
        actions = spec["actions"]

        adb("shell", "logcat", "-c", check=False)
        adb("shell", "am", "start", "-S", "-W", "-n", MAIN_ACTIVITY)
        time.sleep(2.5)

        run_stdout: list[str] = []
        t_run = time.monotonic()
        for idx, act in enumerate(actions):
            desc = act.get("description", f"step-{idx}")
            et = act["eventType"]
            print(f"[{key} #{idx}] {et}: {desc}", flush=True)
            if et == "ADB_SHELL_COMMAND":
                rc, out, dt = run_robo_shell(act["command"])
                header = f"--- [{idx}] {desc} (rc={rc}, {dt:.2f}s) ---\n"
                run_stdout.append(header + out + "\n")
                if rc != 0:
                    all_errors.append(f"{key}[{idx}] {desc} exited rc={rc}: {out.strip()}")
                if out.strip():
                    print(out.strip(), flush=True)
            elif et == "WAIT":
                time.sleep(act["delayTime"] / 1000.0)
            elif et == "TAKE_SCREENSHOT":
                out_png = captures / f"{key}-{act['screenshotName']}.png"
                data = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, check=True).stdout
                out_png.write_bytes(data)
                print(f"  saved {out_png.name} ({len(data)} bytes)", flush=True)
            elif et == "TERMINATE_CRAWL":
                print(f"  TERMINATE_CRAWL after {time.monotonic() - t_run:.1f}s", flush=True)
            else:
                raise SystemExit(f"Unsupported eventType {et}")

        stdout_text = "".join(run_stdout)
        (captures / f"{key}-robo-stdout.txt").write_text(stdout_text)
        lc = subprocess.run(["adb", "logcat", "-d", "-v", "time"], text=True, capture_output=True, errors="replace").stdout
        (captures / f"{key}-logcat.txt").write_text(lc)

        run_errs = verify_run(key, stdout_text, lc, captures)
        all_errors.extend(run_errs)
        print(f"=== END {key} ({time.monotonic() - t_run:.1f}s, errors={len(run_errs)}) ===", flush=True)

    summary = "\n".join(all_errors) if all_errors else "ALL_REHEARSALS_OK"
    (captures / "rehearsal-summary.txt").write_text(summary + "\n")
    print("\n" + summary)
    if all_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
