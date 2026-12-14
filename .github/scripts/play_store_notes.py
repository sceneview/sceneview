"""Build the Play Store notes, preferring versioned copy for demo users."""

import argparse
import os
from pathlib import Path
import re


LOCALE_FILE = re.compile(r"[a-z]{2,3}(?:-[A-Z]{2})?\.txt")


def _cap(text: str) -> str:
    text = text.strip()
    utf16 = text.encode("utf-16-le")
    if len(utf16) > 1000:
        # Reserve one unit for the ellipsis; ignore a split surrogate pair.
        text = utf16[:998].decode("utf-16-le", errors="ignore").rstrip() + "…"
    return text


def curated_source(root: Path, version: str):
    """The curated en-US file a version reads, or None (CHANGELOG fallback)."""
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:\.[0-9]+)?(?:-[A-Za-z0-9.-]+)?", version):
        raise ValueError(f"Invalid release version: {version}")
    base_version, _, suffix = version.partition("-")
    whatsnew = root / "samples/android-demo/whatsnew"
    # A tagged release reads its own directory, which collate-changelog.sh
    # creates by renaming `unreleased/` in the release PR. A snapshot
    # (`4.69.7-abcd1234`) is built from commits AFTER that tag, so it reads the
    # notes being written for the next release first.
    candidates = [whatsnew / base_version / "en-US.txt"]
    if len(base_version.split(".")) == 4:
        # Weekly builds prefer their own copy, then upcoming demo changes,
        # then the underlying SDK release's curated notes / changelog.
        base_version = ".".join(base_version.split(".")[:3])
        candidates.extend([
            whatsnew / "unreleased" / "en-US.txt",
            whatsnew / base_version / "en-US.txt",
        ])
    if suffix:
        candidates.insert(0, whatsnew / "unreleased" / "en-US.txt")
    return next((c for c in candidates if c.is_file()), None)


def release_notes(root: Path, version: str) -> str:
    """Read curated notes or the legacy changelog, capped at 500 UTF-16 units."""
    source = curated_source(root, version)
    base_version = version.partition("-")[0]
    if len(base_version.split(".")) == 4:
        base_version = ".".join(base_version.split(".")[:3])
    if source is not None:
        print(f"Play Store notes source: {source}")
        text = source.read_text(encoding="utf-8")
    else:
        changelog = root / "CHANGELOG.md"
        if not changelog.is_file():
            return ""
        print(f"Play Store notes source: {changelog} (## v{base_version})")
        lines = []
        found = False
        heading = re.compile(rf"^## v{re.escape(base_version)}(?: |$)")
        for line in changelog.read_text(encoding="utf-8").splitlines():
            if not found:
                found = bool(heading.match(line))
            elif re.match(r"^## v[0-9]", line):
                break
            else:
                lines.append(line)
        text = "\n".join(lines)
        # Preserve the previous workflow's Markdown-to-plain-text fallback.
        text = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", text)
        text = re.sub(r"\*\*([^*]+)\*\*", r"\1", text)
        text = re.sub(r"`([^`]+)`", r"\1", text)
        text = re.sub(r"^#{1,6}\s*", "", text, flags=re.M)
        text = re.sub(r"\n{3,}", "\n\n", text)
    return _cap(text)


def translated_notes(root: Path, version: str) -> dict:
    """Other Play locales written next to the curated en-US file, e.g. fr-FR.txt.

    Only curated notes have translations: the CHANGELOG fallback is English only.
    """
    source = curated_source(root, version)
    if source is None:
        return {}
    notes = {}
    for path in sorted(source.parent.iterdir()):
        if path.name == "en-US.txt" or not LOCALE_FILE.fullmatch(path.name):
            continue
        text = _cap(path.read_text(encoding="utf-8"))
        if text:
            notes[path.name[:-4]] = text
    return notes


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version")
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--output-dir", type=Path, default=Path("whatsnew"))
    args = parser.parse_args()
    missing_notes_reason = f"No release notes for {args.version}"
    try:
        text = release_notes(args.root, args.version)
    except ValueError as error:
        missing_notes_reason = str(error)
        text = ""
    output = args.output_dir / "whatsnew-en-US"
    if text:
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(text, encoding="utf-8")
        units = len(text.encode("utf-16-le")) // 2
        print(f"What's new payload ({units} UTF-16 code units):\n{text}")
        for locale, translated in translated_notes(args.root, args.version).items():
            (args.output_dir / f"whatsnew-{locale}").write_text(translated, encoding="utf-8")
            units = len(translated.encode("utf-16-le")) // 2
            print(f"What's new payload, {locale} ({units} UTF-16 code units):\n{translated}")
    else:
        output.unlink(missing_ok=True)
        print(f"::warning::{missing_notes_reason} — Play Store 'What's new' will be left empty")
    if github_output := os.environ.get("GITHUB_OUTPUT"):
        with open(github_output, "a", encoding="utf-8") as stream:
            stream.write(f"extracted={str(bool(text)).lower()}\n")


if __name__ == "__main__":
    main()
