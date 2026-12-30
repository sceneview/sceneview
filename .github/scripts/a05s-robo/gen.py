"""Generates the Robo scripts (essai-c/s/r.json) from p.sh. One command per action, spaces as ${IFS}."""
from __future__ import annotations

import base64
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
PKG_DBG = "io.github.sceneview.demo.a05s489"
PKG_REL = "io.github.sceneview.demo"
CLS_PREFIX = "io.github.sceneview.demo."


def one(s: str) -> str:
    return "sh -c " + s.replace(" ", "${IFS}")


class RoboScript:
    def __init__(self, script_id: int, desc: str) -> None:
        self.d = {
            "id": script_id,
            "description": desc,
            "crawlStage": "crawl",
            "priority": 100,
            "maxNumberOfRuns": 1,
            "contextDescriptor": {"condition": "app_under_test_shown"},
            "actions": [],
        }

    def add(self, desc: str, **kwargs: object) -> None:
        self.d["actions"].append({"description": desc, **kwargs})

    def sh(self, desc: str, cmd: str) -> None:
        tag = desc.split(" ")[0]
        self.add(desc, eventType="ADB_SHELL_COMMAND", command=one(f"echo ETAPE {tag};" + cmd))

    def pose(self, path: Path, remote_name: str) -> None:
        b = base64.b64encode(path.read_bytes()).decode()
        assert len(b) < 6800, f"base64 too large: {len(b)}"
        self.add(
            "P0 poser le script",
            eventType="ADB_SHELL_COMMAND",
            command=one(f"echo {b}|base64 -d>/data/local/tmp/{remote_name};wc -c /data/local/tmp/{remote_name}"),
        )

    def shot(self, name: str) -> None:
        self.add("capture " + name, eventType="TAKE_SCREENSHOT", screenshotName=name)

    def wait(self, ms: int) -> None:
        self.add("laisser peindre", eventType="WAIT", delayTime=ms)

    def write(self, letter: str) -> None:
        self.add("fin", eventType="TERMINATE_CRAWL")
        out = HERE / f"essai-{letter}.json"
        out.write_text(json.dumps([self.d], indent=0) + "\n")
        print(letter, len(self.d["actions"]), "actions ->", out.name)


def main() -> None:
    p_sh = HERE / "p.sh"
    P = "sh /data/local/tmp/p.sh "

    # r : Ouverture a froid en version Release (R8, non debuggable), 6 ouvertures dont la 1re apres install a part.
    r = RoboScript(4890, "Ouverture a froid Release R8")
    r.pose(p_sh, "p.sh")
    r.sh("W0 attendre install", P + "attend LaunchQa LAUNCH_HOME_3D_READY 50")
    r.sh("W0b attendre install", P + "attend LaunchQa LAUNCH_HOME_3D_READY 40")
    r.wait(400)
    r.shot("01_install_accueil")
    for k in (1, 2, 3):
        r.sh(f"L{k} froid {k}", P + f"cold {PKG_REL} {PKG_REL}/{CLS_PREFIX}MainActivity")
        r.sh(f"W{k} attendre froid {k}", P + f"attendn LaunchQa LAUNCH_HOME_3D_READY {k + 1} 50")
    r.wait(400)
    r.shot("02_froid_3")
    r.sh("L4 pm_clear", P + f"neuf {PKG_REL} {PKG_REL}/{CLS_PREFIX}MainActivity")
    r.sh("W4 attendre pm_clear", P + "attendn LaunchQa LAUNCH_HOME_3D_READY 5 50")
    r.sh("W4b attendre pm_clear", P + "attendn LaunchQa LAUNCH_HOME_3D_READY 5 40")
    r.wait(400)
    r.shot("03_apres_pm_clear")
    r.sh("L5 froid 4", P + f"cold {PKG_REL} {PKG_REL}/{CLS_PREFIX}MainActivity")
    r.sh("W5 attendre froid 4", P + "attendn LaunchQa LAUNCH_HOME_3D_READY 6 50")
    r.wait(400)
    r.shot("04_froid_final")
    r.sh("T table", P + "rtable")
    r.write("r")

    # c : Canyon Flight (canyon-wow 5ddb2cb143) jour a froid + crepuscule a froid + photos roche & ombres.
    c = RoboScript(6323, "Canyon Flight jour et crepuscule a froid")
    c.pose(p_sh, "p.sh")
    c.sh("L0 depart jour", P + f"neuf {PKG_DBG} {PKG_DBG}/{CLS_PREFIX}CanyonQaActivity --ez dark false --ez qa_step_wait true")
    c.sh("W1 jour gorge", P + "attend CanyonQa SHOT_READY.01_jour_gorge 55")
    c.sh("W1b jour gorge", P + "attend CanyonQa SHOT_READY.01_jour_gorge 35")
    c.shot("01_jour_gorge")
    c.sh("S1 suite", P + f"step {PKG_DBG}")
    c.sh("W2 jour mur", P + "attend CanyonQa SHOT_READY.02_jour_mur 30")
    c.shot("02_jour_mur")
    c.sh("S2 suite", P + f"step {PKG_DBG}")
    c.sh("W3 jour fin", P + "attend CanyonQa CANYON-JOUR-FIN 30")
    c.sh("L1 depart crepuscule", P + f"canyon2 {PKG_DBG} {PKG_DBG}/{CLS_PREFIX}CanyonQaActivity --ez dark true --ez qa_step_wait true")
    c.sh("W4 crepuscule gorge", P + "attend CanyonQa SHOT_READY.03_crepuscule_gorge 55")
    c.sh("W4b crepuscule gorge", P + "attend CanyonQa SHOT_READY.03_crepuscule_gorge 35")
    c.shot("03_crepuscule_gorge")
    c.sh("S3 suite", P + f"step {PKG_DBG}")
    c.sh("W5 crepuscule mur", P + "attend CanyonQa SHOT_READY.04_crepuscule_mur 30")
    c.shot("04_crepuscule_mur")
    c.sh("S4 suite", P + f"step {PKG_DBG}")
    c.sh("W6 attendre fin", P + "attend CanyonQa CANYON-FIN 45")
    c.wait(1200)
    c.shot("05_tableau")
    c.sh("T table", P + "table CanyonQa")
    c.write("c")

    # s : Scans entiers (#6265, #6331, voile leve) sur SplatPreviewDemo: voile, tourner puis zoomer, reglages.
    s = RoboScript(6265, "Scans entiers 6265 et 6331")
    s.pose(p_sh, "p.sh")
    s.sh("L0 depart froid", P + f"splat {PKG_DBG} {PKG_DBG}/{CLS_PREFIX}MainActivity --es demo splat-preview --ez qa_splat_walk true --ez qa_step_wait true")
    s.sh("W0 voile leve", P + "attend SplatWalk SHOT_READY.01_voile_leve 50")
    s.sh("W0b voile leve", P + "attend SplatWalk SHOT_READY.01_voile_leve 35")
    s.shot("01_voile_leve")
    s.sh("S0 suite", P + f"step {PKG_DBG}")
    s.sh("W1 orbite", P + "attend SplatWalk SHOT_READY.02_orbite 50")
    s.shot("02_orbite")
    s.sh("S1 suite", P + f"step {PKG_DBG}")
    s.sh("W2 zoom moyen", P + "attend SplatWalk SHOT_READY.03_zoom_moyen 40")
    s.shot("03_zoom_moyen")
    s.sh("S2 suite", P + f"step {PKG_DBG}")
    s.sh("W3 zoom pres", P + "attend SplatWalk SHOT_READY.04_zoom_pres 40")
    s.shot("04_zoom_pres")
    s.sh("S3 suite", P + f"step {PKG_DBG}")
    s.sh("W4 zoom orbite", P + "attend SplatWalk SHOT_READY.05_zoom_orbite 40")
    s.shot("05_zoom_orbite")
    s.sh("S4 suite", P + f"step {PKG_DBG}")
    s.sh("W5 attendre fin", P + "attend SplatWalk SPLAT-WALK-FIN 55")
    s.sh("W5b attendre fin", P + "attend SplatWalk SPLAT-WALK-FIN 45")
    s.wait(1000)
    s.shot("06_planche_bilan")
    s.sh("N1 vues", P + f"next {PKG_DBG}")
    s.wait(900)
    s.shot("07_planche_vues")
    s.sh("T table", P + "table SplatWalk")
    s.sh("V splatdetail", P + "splatlog")
    s.write("s")


if __name__ == "__main__":
    main()
