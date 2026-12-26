#!/usr/bin/env bash
# The settings of the repository that the workflows need. An administrator runs it, from anywhere:
#
#   bash .github/settings.sh                    shows what is not as it should be
#   bash .github/settings.sh --apply            changes it
#   bash .github/settings.sh --apply --queue    and adds a merge queue
#   bash .github/settings.sh --undo             shows how to go back to the ten checks of before `verdict`;
#                                               with --apply, goes back
#
#   required check   `verdict` of ci.yml, and no other
#   merge queue      a pull request is tested on top of the ones before it, then merged. Optional: it
#                    keeps main greener and doubles the wait. GitHub may start no check for a pull
#                    request that a workflow queues, so try it on one of release.yml first.
#
# It can run again at any time.
set -euo pipefail
apply=false queue=false undo=false
for option in "$@"; do
  case "$option" in
    --apply) apply=true ;;
    --queue) queue=true ;;
    --undo) undo=true ;;
    *) echo "Unknown option: $option"; exit 2 ;;
  esac
done
repo=repos/sceneview/sceneview
checks="$repo/branches/main/protection/required_status_checks"
change() { # <what> <command>...
  echo "- $1"
  shift
  if $apply; then "$@" >/dev/null; fi
}

if $undo; then
  # Then revert the pull request that brought `verdict`: the old workflows run on the revert.
  echo "Required checks: $(gh api "$checks" -q '[.contexts[]] | join(", ")')"
  change "require the ten checks of before" gh api -X PATCH "$checks" --input - <<'JSON'
{"strict": false, "checks": [
  {"context": "Path filter completed", "app_id": 15368}, {"context": "Build libraries & samples", "app_id": 15368},
  {"context": "Lint", "app_id": 15368}, {"context": "Unit tests", "app_id": 15368},
  {"context": "API compatibility", "app_id": 15368}, {"context": "Build web targets", "app_id": 15368},
  {"context": "Flutter plugin + demo APK", "app_id": 15368}, {"context": "Compile KMP core", "app_id": 15368},
  {"context": "KMP native unit tests (iOS sim)", "app_id": 15368}, {"context": "AR replay on the emulator", "app_id": 15368}
]}
JSON
  $apply || echo "Nothing was changed. Run it again with --apply."
  exit
fi

echo "Required checks: $(gh api "$checks" -q '[.contexts[]] | join(", ")')"
if [ "$(gh api "$checks" -q '.contexts | join(",")')" != verdict ]; then
  change "require verdict only" gh api -X PATCH "$checks" --input - <<'JSON'
{"strict": false, "checks": [{"context": "verdict", "app_id": 15368}]}
JSON
fi

echo "Rulesets: $(gh api "$repo/rulesets" -q '[.[].name] | join(", ")')"
if $queue && [ -z "$(gh api "$repo/rulesets" -q '.[] | select(.name == "Merge queue") | .id')" ]; then
  change "create the merge queue" gh api -X POST "$repo/rulesets" --input - <<'JSON'
{
  "name": "Merge queue", "target": "branch", "enforcement": "active",
  "conditions": {"ref_name": {"include": ["~DEFAULT_BRANCH"], "exclude": []}},
  "bypass_actors": [{"actor_id": 5, "actor_type": "RepositoryRole", "bypass_mode": "always"}],
  "rules": [{"type": "merge_queue", "parameters": {
    "merge_method": "SQUASH", "grouping_strategy": "HEADGREEN",
    "min_entries_to_merge": 1, "min_entries_to_merge_wait_minutes": 0,
    "max_entries_to_build": 3, "max_entries_to_merge": 5, "check_response_timeout_minutes": 60
  }}]
}
JSON
fi

$apply || echo "Nothing was changed. Run it again with --apply."
