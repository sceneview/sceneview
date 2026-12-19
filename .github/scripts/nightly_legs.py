#!/usr/bin/env python3
"""Tell a nightly leg that failed from a leg GitHub never started (#5328).

Eleven macOS legs over nine nights (2026-11-18 to 2026-12-16) ended
`cancelled` after 15 minutes with no runner, no step and the annotation "The
job was not acquired by Runner of type hosted even after multiple attempts".
GitHub had no macOS runner to give. Nothing was tested, yet the night read as
a failure like any other.

Usage:
  nightly_legs.py legs RUN_ID    markdown bullets naming every bad leg of a run
  nightly_legs.py rerun RUN_ID   rerun the night when its only bad legs never
                                 started; a leg that ran and failed is never
                                 rerun, so this cannot turn a real red green

Needs `gh` with GH_TOKEN, and REPO set to owner/name. RETRY_WAIT is the number
of seconds to let a shortage clear before each rerun after the first.
"""
import json
import os
import subprocess
import sys
import time

NOT_ACQUIRED = "was not acquired by Runner"
# The first run plus three reruns: about 90 minutes of asking in all.
MAX_ATTEMPTS = 4
GOOD = ("success", "skipped", "neutral")


def gh_api(path):
    out = subprocess.run(["gh", "api", path], check=True, capture_output=True, text=True).stdout
    return json.loads(out)


def bad_jobs(jobs):
    return [job for job in jobs if job.get("conclusion") and job["conclusion"] not in GOOD]


def never_started(job, annotations_of):
    """True only when GitHub itself says no runner picked the job up.

    A leg cancelled by hand or by the next night also has no runner and no
    step, so the annotation decides.
    """
    if job.get("conclusion") != "cancelled" or job.get("runner_id") or job.get("steps"):
        return False
    return any(NOT_ACQUIRED in (note.get("message") or "") for note in annotations_of(job["id"]))


def describe(jobs, annotations_of):
    lines = []
    for job in bad_jobs(jobs):
        if never_started(job, annotations_of):
            lines.append(f"- {job['name']}: **never started** (GitHub had no "
                         f"`{', '.join(job.get('labels') or ['?'])}` runner; nothing was tested)")
        else:
            lines.append(f"- {job['name']}: **{job['conclusion']}**")
    return lines


def rerun_decision(run, jobs, annotations_of):
    """(should rerun, reason) for a completed nightly run."""
    bad = bad_jobs(jobs)
    if run.get("conclusion") == "success" or not bad:
        return False, "nothing to rerun"
    real = [job["name"] for job in bad if not never_started(job, annotations_of)]
    if real:
        return False, "a leg ran and did not pass: " + "; ".join(real)
    if run.get("run_attempt", 1) >= MAX_ATTEMPTS:
        return False, f"still no runner after {MAX_ATTEMPTS} attempts"
    return True, "legs that never started: " + "; ".join(job["name"] for job in bad)


def another_night_running(run, runs):
    """Every night shares one concurrency group that cancels the run in progress,
    so a rerun would kill a night that is under way."""
    return any(other["id"] != run["id"] and other.get("status") != "completed" for other in runs)


def wait_before(run, step):
    """The other legs gave the shortage half an hour to clear before the first
    rerun. The next ones wait one step, then two."""
    return (run.get("run_attempt", 1) - 1) * step


def main(argv):
    if len(argv) != 3 or argv[1] not in ("legs", "rerun"):
        print(__doc__)
        return 2
    repo, run_id = os.environ["REPO"], argv[2]
    jobs = gh_api(f"repos/{repo}/actions/runs/{run_id}/jobs?per_page=100&filter=latest")["jobs"]

    def annotations_of(job_id):
        return gh_api(f"repos/{repo}/check-runs/{job_id}/annotations")

    if argv[1] == "legs":
        print("\n".join(describe(jobs, annotations_of)))
        return 0
    run = gh_api(f"repos/{repo}/actions/runs/{run_id}")
    again, reason = rerun_decision(run, jobs, annotations_of)
    print(f"{'Rerunning' if again else 'Not rerunning'} {run.get('html_url', run_id)}: {reason}")
    if again and os.environ.get("DRY_RUN") != "1":
        time.sleep(wait_before(run, int(os.environ.get("RETRY_WAIT", "0"))))
        nights = gh_api(f"repos/{repo}/actions/workflows/{run['workflow_id']}/runs?per_page=20")
        if another_night_running(run, nights["workflow_runs"]):
            print("Left alone after all: another night is running, and a rerun would cancel it.")
            return 0
        subprocess.run(["gh", "run", "rerun", run_id, "--failed", "--repo", repo], check=True)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
