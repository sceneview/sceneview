#!/usr/bin/env python3
"""Render a demo on Android, encode each part once and join the parts in playback order."""

import json
from pathlib import Path
import shutil
import subprocess
import sys

WIDTH, HEIGHT, FPS = 1080, 1350, 60
LOOKS = ("day", "dusk")
PARTS = 4
PACKAGE = "io.github.sceneview.demo.film"
TEST = "io.github.sceneview.demo.render.DemoFilmTest"
CLIPS = Path("clips")
OUTPUT = Path("film")


def capture(look, part):
    """Run on a fresh emulator. Keep the large RGBA file local to this job."""
    for apk in ("android-demo-debug.apk", "android-demo-debug-androidTest.apk"):
        subprocess.run(["adb", "install", "-t", f"apk/{apk}"], check=True)
    command = [
        "adb", "shell", "am", "instrument", "-w", "-r", "-e", "class", TEST,
        "-e", "filmLook", look, "-e", "part", str(part), "-e", "parts", str(PARTS),
        "-e", "width", str(WIDTH), "-e", "height", str(HEIGHT), "-e", "fps", str(FPS),
        f"{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner",
    ]
    log = subprocess.Popen(["adb", "logcat", "-s", "DemoFilm:I", "FirstFrameState:I", "AndroidRuntime:E"])
    try:
        result = subprocess.check_output(command, text=True)
        print(result)
        # am instrument also exits with status zero on assertion failures and native crashes.
        if "OK (1 test)" not in result:
            subprocess.run(["adb", "logcat", "-b", "crash", "-d"])
            raise RuntimeError(f"Android failed to render {look} part {part}")
    finally:
        log.terminate()
        log.wait()

    read = ["adb", "exec-out", "run-as", PACKAGE, "cat"]
    first, end, total = map(int, subprocess.check_output([*read, "files/film.txt"]).split())
    if (first, end) != (part * total // PARTS, (part + 1) * total // PARTS) or end <= first:
        raise ValueError(f"Unexpected interval [{first}, {end}) of {total}")
    raw = Path("film.rgba")
    with raw.open("wb") as target:
        subprocess.run([*read, "files/film.rgba"], stdout=target, check=True)
    encode(raw, look, part, first, end, total)
    # Fail the responsible emulator job so that a retry only renders the bad part.
    check_motion(CLIPS / f"{look}-{part}.mp4", end - first)


def ffmpeg(*args, **kwargs):
    return subprocess.run(["ffmpeg", "-v", "error", "-xerror", "-y", *args], check=True, **kwargs)


def encode(raw, look, part, first, end, total):
    frame_bytes = WIDTH * HEIGHT * 4
    if raw.stat().st_size != (end - first) * frame_bytes:
        raise ValueError(f"Incomplete RGBA transfer for {look} frames [{first}, {end})")
    CLIPS.mkdir(exist_ok=True)
    name = CLIPS / f"{look}-{part}"
    source = ["-f", "rawvideo", "-pixel_format", "rgba", "-video_size", f"{WIDTH}x{HEIGHT}",
              "-framerate", str(FPS)]
    # The first gate is flaring and the first arch is ahead. Save the original RGB pixels.
    poster = min(round(0.75 * FPS), total - 1)
    if first <= poster < end:
        with raw.open("rb") as frames:
            frames.seek((poster - first) * frame_bytes)
            ffmpeg(*source, "-i", "pipe:0", "-frames:v", "1", "-pix_fmt", "rgb24",
                   CLIPS / f"{look}.png", input=frames.read(frame_bytes))
    # The input clock is the only clock. No output rate conversion, interpolation or scaling.
    ffmpeg(*source, "-i", raw, "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p",
           "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
           "-c:v", "libx264", "-preset", "slow", "-crf", "15", "-g", str(2 * FPS),
           "-video_track_timescale", str(FPS), name.with_suffix(".mp4"))
    name.with_suffix(".txt").write_text(f"{total}\n")
    print(f"{look} part {part} covers frames [{first}, {end}) of {total}")


def verify(path, count):
    """Check actual presentation timestamps after concatenation, including every join."""
    probe = json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "v", "-show_entries",
        "stream=codec_name,width,height,pix_fmt,time_base,avg_frame_rate:frame=pts", "-of", "json", path,
    ]))
    stream, = probe["streams"]
    if (stream["codec_name"], stream["width"], stream["height"], stream["pix_fmt"],
            stream["time_base"], stream["avg_frame_rate"]) != (
            "h264", WIDTH, HEIGHT, "yuv420p", f"1/{FPS}", f"{FPS}/1"):
        raise ValueError(f"Unexpected video format in {path}: {stream}")
    if [frame["pts"] for frame in probe["frames"]] != list(range(count)):
        raise ValueError(f"Expected {count} consecutive timestamps in {path}")
    print(f"{path}: {count} frames, {WIDTH}x{HEIGHT}, {FPS} fps, {count / FPS:g} s")


def check_motion(path, count):
    # Check decoded pictures, too. Area averaging suppresses dithering on a stuck frame.
    size = 72 * 90 * 3
    data = ffmpeg("-i", path, "-vf", "scale=72:90:flags=area,format=rgb24", "-fps_mode", "passthrough",
                  "-f", "rawvideo", "pipe:1", stdout=subprocess.PIPE).stdout
    if len(data) != count * size:
        raise ValueError(f"Could not decode every frame in {path}")
    previous = None
    for index in range(count):
        frame = data[index * size:(index + 1) * size]
        # A uniformly colored frame is blank. Two colors can have the same luminance.
        if all(max(channel) - min(channel) < 8 for channel in (frame[c::3] for c in range(3))):
            raise ValueError(f"Blank frame {index} in {path}")
        if previous is not None and not any(abs(a - b) >= 6 for a, b in zip(previous, frame)):
            raise ValueError(f"No motion at frame {index} in {path}")
        previous = frame


def assemble():
    OUTPUT.mkdir(exist_ok=True)
    totals = {int((CLIPS / f"{look}-{part}.txt").read_text())
              for look in LOOKS for part in range(PARTS)}
    if len(totals) != 1:
        raise ValueError(f"Inconsistent lap lengths: {totals}")
    total = totals.pop()
    playlist = CLIPS / "order.txt"

    def join(looks, filename):
        playlist.write_text("".join(f"file '{look}-{part}.mp4'\n"
                                    for look in looks for part in range(PARTS)))
        path = OUTPUT / filename
        ffmpeg("-f", "concat", "-i", playlist, "-c", "copy", "-video_track_timescale", str(FPS),
               "-movflags", "+faststart", path)
        verify(path, len(looks) * total)
        return path

    for look in LOOKS:
        join([look], f"canyon-{look}.mp4")
        shutil.copyfile(CLIPS / f"{look}.png", OUTPUT / f"canyon-{look}.png")
    combined = join(LOOKS, "canyon-flight.mp4")
    check_motion(combined, len(LOOKS) * total)


if __name__ == "__main__":
    if sys.argv[1:] == ["matrix"]:
        print(json.dumps({"look": LOOKS, "part": list(range(PARTS))}))
    elif sys.argv[1:] == ["assemble"]:
        assemble()
    elif len(sys.argv) == 4 and sys.argv[1] == "capture" and sys.argv[2] in LOOKS:
        capture(sys.argv[2], int(sys.argv[3]))
    else:
        sys.exit("usage: film.py matrix | capture <day|dusk> <part> | assemble")
