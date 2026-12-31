"""Rehearses the Firebase Test Lab Robo scripts (essai-r/c/s.json) on the CI emulator."""
from __future__ import annotations

import json
import shlex
import subprocess
import sys
import time
from pathlib import Path

PKG_DBG = "io.github.sceneview.demo.a05s489"
PKG_REL = "io.github.sceneview.demo"
CLS_MAIN = "io.github.sceneview.demo.MainActivity"
ROBO_DIR = Path(__file__).resolve().parent / "a05s-robo"

RUNS = [
    ("r", PKG_REL, ROBO_DIR / "essai-r.json"),
    ("c", PKG_DBG, ROBO_DIR / "essai-c.json"),
    ("s", PKG_DBG, ROBO_DIR / "essai-s.json"),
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
    if key == "r":
        starts = [l for l in logcat_text.splitlines() if "LAUNCH_START " in l]
        uis = [l for l in logcat_text.splitlines() if "LAUNCH_UI_DRAWN " in l]
        readies = [l for l in logcat_text.splitlines() if "LAUNCH_HOME_3D_READY " in l]
        mems = [l for l in logcat_text.splitlines() if "LAUNCH_MEM " in l]
        if len(starts) < 6:
            errs.append(f"r: expected >=6 LAUNCH_START lines, got {len(starts)}")
        if len(uis) < 6:
            errs.append(f"r: expected >=6 LAUNCH_UI_DRAWN lines, got {len(uis)}")
        if len(readies) < 6:
            errs.append(f"r: expected >=6 LAUNCH_HOME_3D_READY lines, got {len(readies)}")
        if len(mems) < 6:
            errs.append(f"r: expected >=6 LAUNCH_MEM lines, got {len(mems)}")
        if not any("debuggable=false" in l for l in starts):
            errs.append("r: debuggable=false missing in LAUNCH_START")
        if "Displayed io.github.sceneview.demo/" not in logcat_text:
            errs.append("r: ActivityTaskManager Displayed missing")
        if "Fully drawn io.github.sceneview.demo/" not in logcat_text:
            errs.append("r: ActivityTaskManager Fully drawn missing")
        if "NO_FRAMES_DRAWN" in logcat_text:
            errs.append("r: NO_FRAMES_DRAWN found in logcat")
        for shot in ("01_install_accueil", "02_froid_3", "03_apres_pm_clear", "04_froid_final"):
            p = captures / f"r-{shot}.png"
            if not p.exists() or p.stat().st_size < 10_000:
                errs.append(f"r: missing or tiny screenshot {p.name}")
    elif key == "c":
        for marker in (
            "CANYON_BUILT",
            "SKY_LOADED",
            "DRONE_LOADED",
            "FIRST_FRAME",
            "COVER_LIFTED",
            "SCENE_READY",
            "CADENCE jour status=OK",
            "CADENCE nuit status=OK",
            "PHOTO 01_jour_gorge status=OK",
            "PHOTO 02_jour_mur status=OK",
            "PHOTO 03_crepuscule_gorge status=OK",
            "PHOTO 04_crepuscule_mur status=OK",
            "JOUR_PACK=",
            "CANYON-JOUR-FIN ok=true",
            "CANYON-FIN ok=true",
        ):
            if marker not in logcat_text:
                errs.append(f"c: {marker} missing")
        if "NO_FRAMES_DRAWN" in logcat_text:
            errs.append("c: NO_FRAMES_DRAWN found in logcat")
        for shot in ("01_jour_gorge", "02_jour_mur", "03_crepuscule_gorge", "04_crepuscule_mur", "05_tableau"):
            p = captures / f"c-{shot}.png"
            if not p.exists() or p.stat().st_size < 10_000:
                errs.append(f"c: missing or tiny screenshot {p.name}")
    elif key == "s":
        if "SPLAT_PROP=VERBOSE" not in stdout_text:
            errs.append("s: SPLAT_PROP=VERBOSE missing in shell stdout")
        if "SplatDetailVerbose=true" not in logcat_text:
            errs.append("s: SplatDetailVerbose=true missing in SplatWalk log")
        if "SPLATDETAIL_LINES=0" in stdout_text or "SPLATDETAIL_LINES=" not in stdout_text:
            errs.append("s: SPLATDETAIL_LINES==0 or missing")
        for marker in (
            "PREMIERS_POINTS",
            "COUVERTURE_LEVEE",
            "SCENE_PRETE",
            "FROID_FIN",
            "SPLAT-WALK-FIN ok=true",
        ):
            if marker not in logcat_text:
                errs.append(f"s: {marker} missing")
        for bad in ("SETTINGS_BTN_MISSING", "SLIDER_MISSING", "WALK_ERROR", "NO_FRAMES_DRAWN"):
            if bad in logcat_text:
                errs.append(f"s: {bad} logged")
        for shot in (
            "01_voile_leve",
            "02_orbite",
            "03_zoom_moyen",
            "04_zoom_pres",
            "05_zoom_orbite",
            "06_planche_bilan",
            "07_planche_vues",
        ):
            p = captures / f"s-{shot}.png"
            if not p.exists() or p.stat().st_size < 10_000:
                errs.append(f"s: missing or tiny screenshot {p.name}")
    return errs


def main() -> None:
    if len(sys.argv) not in (4, 5):
        raise SystemExit("Usage: a05s-rehearse.py <debug_emu_apk> <release_emu_apk> <captures_dir> [keys]")
    dbg_apk = Path(sys.argv[1])
    rel_apk = Path(sys.argv[2])
    captures = Path(sys.argv[3])
    only_keys = set(sys.argv[4].split(",")) if len(sys.argv) == 5 else None
    captures.mkdir(parents=True, exist_ok=True)

    apks = {PKG_DBG: dbg_apk, PKG_REL: rel_apk}
    installed: set[str] = set()

    adb("shell", "wm", "density", "450")
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    time.sleep(2)

    all_errors: list[str] = []
    for key, pkg, json_path in RUNS:
        if only_keys is not None and key not in only_keys:
            continue
        if pkg not in installed:
            print(f"Installing {apks[pkg]} ...", flush=True)
            subprocess.run(["adb", "install", "-r", "-g", str(apks[pkg])], check=True)
            installed.add(pkg)
            time.sleep(1.5)

        print(f"\n=== REHEARSAL {key}: {json_path.name} ({pkg}) ===")
        spec = json.loads(json_path.read_text())[0]
        actions = spec["actions"]

        adb("shell", "logcat", "-c", check=False)
        adb("shell", "am", "start", "-S", "-W", "-n", f"{pkg}/{CLS_MAIN}")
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
        sys.exit(1)
    if all_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
