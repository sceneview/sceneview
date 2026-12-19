"""Promote an existing Play release; AAB fallback is opt-in for tag releases."""

import json
import os
import re
import sys


def validate_version_code(value):
    if not re.fullmatch(r"[0-9]+", value) or not 0 < int(value) <= 2100000000:
        raise ValueError("VERSION_CODE must be a positive Play versionCode (at most 2100000000)")
    return int(value)


def main():
    PACKAGE = os.environ["PACKAGE_NAME"]
    SOURCE  = os.environ["SOURCE_TRACK"]
    TARGET  = os.environ["TARGET_TRACK"]
    CODE    = validate_version_code(os.environ["VERSION_CODE"])
    NAME    = os.environ.get("VERSION_NAME", "")

    from google.oauth2 import service_account
    from google.auth.transport.requests import AuthorizedSession

    creds = service_account.Credentials.from_service_account_info(
        json.loads(os.environ["SERVICE_ACCOUNT_JSON"]),
        scopes=["https://www.googleapis.com/auth/androidpublisher"],
    )
    sess = AuthorizedSession(creds)
    BASE = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"

    # 1. Create an edit.
    r = sess.post(f"{BASE}/edits", json={})
    r.raise_for_status()
    edit_id = r.json()["id"]
    print(f"[promote] edit_id={edit_id}")

    try:
        # 2. Read the source track to confirm the versionCode is there.
        r = sess.get(f"{BASE}/edits/{edit_id}/tracks/{SOURCE}")
        r.raise_for_status()
        source_track = r.json()
        releases = source_track.get("releases", [])
        hit = next(
            (rel for rel in releases
             if str(CODE) in [str(c) for c in rel.get("versionCodes", [])]),
            None,
        )
        if not hit and os.environ.get("ALLOW_AAB_FALLBACK", "false") != "true":
            # Every demo merge to main replaces the internal release, so the
            # reviewed build has usually left the track. Its bundle stays in
            # the app's library and can be promoted from there.
            r = sess.get(f"{BASE}/edits/{edit_id}/bundles")
            r.raise_for_status()
            if CODE not in [int(b["versionCode"]) for b in r.json().get("bundles", [])]:
                raise ValueError(f"versionCode {CODE} was never uploaded to {PACKAGE}; nothing to promote")
            if not NAME:
                raise ValueError(f"versionCode {CODE} left {SOURCE}; VERSION_NAME is required to name the release")
            print(f"[promote] versionCode {CODE} left {SOURCE}; promoting its bundle from the library")
            hit = {"name": NAME, "versionCodes": [str(CODE)], "releaseNotes": []}
            if os.path.isfile("whatsnew/whatsnew-en-US"):
                # en-US first, then any translation play_store_notes.py wrote.
                for name in ["whatsnew-en-US"] + sorted(
                        n for n in (os.listdir("whatsnew") if os.path.isdir("whatsnew") else [])
                        if n.startswith("whatsnew-") and n != "whatsnew-en-US"):
                    with open(os.path.join("whatsnew", name), encoding="utf-8") as fh:
                        hit["releaseNotes"].append({"language": name[len("whatsnew-"):], "text": fh.read()})

        if not hit:
            # Internal upload failed (transient Play Edits error).
            # Fall back to a direct upload of the AAB to the target track
            # so the deployment still lands.
            print(f"[promote] versionCode {CODE} not on {SOURCE} — internal upload "
                  f"failed. Falling back to direct {TARGET} upload.")
            for rel in releases:
                print(f"  - codes={rel.get('versionCodes')} status={rel.get('status')}")

            # Abandon the current edit (no changes made yet).
            sess.delete(f"{BASE}/edits/{edit_id}")

            # Open a fresh edit for the direct upload.
            r = sess.post(f"{BASE}/edits", json={})
            r.raise_for_status()
            edit_id = r.json()["id"]
            print(f"[promote/fallback] new edit_id={edit_id}")

            import glob
            aab_files = sorted(glob.glob("aab/*.aab"))
            if not aab_files:
                print("[promote/fallback] ERROR: no AAB in aab/*.aab", file=sys.stderr)
                sys.exit(1)
            aab_path = aab_files[0]
            aab_size = os.path.getsize(aab_path)
            print(f"[promote/fallback] uploading {aab_path} ({aab_size // 1024 // 1024} MB)…")

            upload_url = (
                f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3"
                f"/applications/{PACKAGE}/edits/{edit_id}/bundles?uploadType=media"
            )
            with open(aab_path, "rb") as fh:
                r = sess.post(upload_url, data=fh,
                              headers={"Content-Type": "application/octet-stream"},
                              timeout=(30, 600))  # 30s connect, 600s read for large AAB
            r.raise_for_status()
            vc = int(r.json()["versionCode"])
            print(f"[promote/fallback] uploaded versionCode={vc}")

            r = sess.put(
                f"{BASE}/edits/{edit_id}/tracks/{TARGET}",
                json={"releases": [{"name": NAME, "versionCodes": [str(vc)],
                                    "status": "completed",
                                    # See r0adkll/upload-google-play step
                                    # above for the priority rationale (#2209).
                                    "inAppUpdatePriority": 3}]},
            )
            r.raise_for_status()

            # Commit — triggers review, the desired end-state.
            r = sess.post(f"{BASE}/edits/{edit_id}:commit")
            if r.status_code == 200:
                print(f"[promote/fallback] direct upload to {TARGET} committed — submitted for review.")
                sys.exit(0)

            body = r.text
            print(f"[promote/fallback] commit HTTP {r.status_code}: {body[:300]}", file=sys.stderr)
            r.raise_for_status()  # clean up via except
            sys.exit(0)

        print(f"[promote] source release codes={hit.get('versionCodes')} status={hit.get('status')} name={hit.get('name')}")

        # 3. PATCH the target track with the same release reference. This
        #    is the promotion — no new AAB upload, just a track-membership
        #    change for the existing versionCode.
        promoted = {
            "name": hit.get("name") or NAME,
            "versionCodes": [str(CODE)],
            "status": "completed",
            "releaseNotes": hit.get("releaseNotes", []),
            # inAppUpdatePriority does NOT inherit from the source track
            # on promote — it defaults back to 0 ("Google's discretion")
            # unless explicitly carried over. Without this, AppUpdateManager
            # consumers on the v_prev release never see UPDATE_AVAILABLE
            # for v_new and the in-app UpdateBanner silently stays
            # dormant for days (#2209). 3 = "high — surface within a day".
            "inAppUpdatePriority": 3,
        }
        # The target track name is in the URL path; including it
        # in the body too is redundant but accepted by the API.
        # Dropping it keeps the request minimal.
        r = sess.put(
            f"{BASE}/edits/{edit_id}/tracks/{TARGET}",
            json={"releases": [promoted]},
        )
        r.raise_for_status()
        print(f"[promote] target track {TARGET} now carries versionCode {CODE}")

        # 4. Commit the edit (track-membership change only — no new AAB).
        # No changesNotSentForReview: submit for review normally.
        r = sess.post(f"{BASE}/edits/{edit_id}:commit")
        # Surface the response body BEFORE raise_for_status so a 4xx is
        # actionable. v4.15.3 production commit 403'd and the previous
        # swallow-then-traceback flow lost the Play Console error
        # message (#2211). v4.15.4 attempt: dumping `r.text[:600]`
        # showed `[promote] commit HTTP 403: ***` — GitHub Actions
        # redacted the body because it matched a substring of
        # `PLAY_STORE_SERVICE_ACCOUNT_JSON` (likely `project_id` /
        # `client_email`). Extract only the structured fields that
        # cannot match a secret: status code, error.code, error.status,
        # the list of error.details `@type` / `reason` pairs, and the
        # first ~80 chars of error.message stripped of identifiers
        # (project ids, emails, edit ids) so the redactor leaves them
        # alone (#2211 follow-up).
        if r.status_code >= 400:
            print(f"[promote] commit HTTP {r.status_code}", file=sys.stderr)
            try:
                err = r.json().get("error", {})
                print(f"[promote] error.code={err.get('code')} "
                      f"status={err.get('status')}", file=sys.stderr)
                msg = str(err.get("message", ""))[:80]
                # Strip emails (anything@domain), project ids
                # (lowercase-with-dashes), and 16+ digit ids — these
                # are the substrings most likely to hit the secret
                # redactor and blank out the whole line.
                import re
                msg = re.sub(r"\S+@\S+", "<email>", msg)
                msg = re.sub(r"[a-z0-9-]{12,}", "<id>", msg)
                msg = re.sub(r"\d{12,}", "<num>", msg)
                print(f"[promote] error.message (sanitized): {msg}",
                      file=sys.stderr)
                details = err.get("details", [])
                print(f"[promote] error.details count: {len(details)}",
                      file=sys.stderr)
                for i, det in enumerate(details[:4]):
                    atype = str(det.get("@type", ""))[-50:]
                    reason = det.get("reason", "")
                    fail = det.get("failingComponent", "")
                    print(f"[promote] detail[{i}]: type=...{atype} "
                          f"reason={reason} failing={fail}",
                          file=sys.stderr)
                print(f"[promote] error.keys: {list(err.keys())}",
                      file=sys.stderr)
                # Special-case the 16KB page size rejection with a clear fix note.
                raw_msg = str(err.get("message", "")).lower()
                if "16kb" in raw_msg or "16 kb" in raw_msg or "page size" in raw_msg:
                    print(
                        "\n[16KB] *** ACTION REQUIRED — AAB rejected by Play Store ***\n"
                        f"[16KB] The AAB (versionCode {CODE}) does not meet Google Play's\n"
                        "[16KB] 16 KB page-size alignment requirement (enforced Jan 2026+).\n"
                        "[16KB] Fix: add to samples/android-demo/build.gradle:\n"
                        "[16KB]   android { packaging { jniLibs { pageAlignSharedLibraries = true } } }\n"
                        "[16KB] Then rebuild and re-release. See docs/docs/16kb-page-size.md.\n",
                        file=sys.stderr,
                    )
            except Exception as parse_err:
                print(f"[promote] could not parse error body: {parse_err}",
                      file=sys.stderr)
                print(f"[promote] raw text length: {len(r.text)}",
                      file=sys.stderr)
        r.raise_for_status()
        print(f"[promote] commit OK — {SOURCE}@{CODE} → {TARGET}")
    except Exception:
        # Best-effort rollback so a failed promote doesn't leave a dangling
        # edit. Errors during cleanup are non-fatal.
        try:
            sess.delete(f"{BASE}/edits/{edit_id}")
        except Exception:
            pass
        raise


if __name__ == "__main__":
    main()
