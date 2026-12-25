#!/usr/bin/env bash
# qa-keys.sh — is the demo's ARCore Cloud key available, and is the APK built with it?
#
#   source "$SCRIPT_DIR/lib/qa-keys.sh"
#   qa_keys_resolve_arcore || true        # sets QA_ARCORE_KEY_PRESENT, exports ARCORE_API_KEY
#   qa_keys_force_fresh_build_if_present <apk>
#   qa_keys_banner_if_absent
#
# Never print a key: log its presence only. Same lookup as samples/android-demo/build.gradle, the
# environment first, then ARCORE_API_KEY in the repo-root local.properties.
# Sourced: no `set -e` here, it would leak into the caller.

QA_KEYS_REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")/../../.." && pwd)"

_qa_keys_read_local_property() {
  local file="$QA_KEYS_REPO_ROOT/local.properties" line value
  [[ -f "$file" ]] || return 0
  line="$(grep -E "^[[:space:]]*${1//./\\.}[[:space:]]*=" "$file" 2>/dev/null | tail -n1 || true)"
  value="${line#*=}"
  value="${value#"${value%%[![:space:]]*}"}"
  echo "${value%"${value##*[![:space:]]}"}"
}

qa_keys_resolve_arcore() {
  local key="${ARCORE_API_KEY:-}"
  [[ -n "${key//[[:space:]]/}" ]] || key="$(_qa_keys_read_local_property ARCORE_API_KEY)"
  if [[ -n "${key//[[:space:]]/}" ]]; then
    export ARCORE_API_KEY="$key" QA_ARCORE_KEY_PRESENT=true
  else
    export QA_ARCORE_KEY_PRESENT=false
    return 1
  fi
}

# With a key present, delete the APK: qa-android-demos.sh installs an existing APK as it is, and a
# keyless one built earlier would be tested instead of a keyed one (#2343).
qa_keys_force_fresh_build_if_present() {
  local apk="${1:?qa_keys_force_fresh_build_if_present needs the APK path}"
  if [[ "${QA_ARCORE_KEY_PRESENT:-false}" == "true" && -f "$apk" ]]; then
    rm -f "$apk"
    echo "[qa-keys] a key is present — removed the existing demo APK to force a keyed build: $apk" >&2
  fi
}

qa_keys_banner_if_absent() {
  [[ "${QA_ARCORE_KEY_PRESENT:-false}" == "true" ]] && return 0
  cat >&2 <<BANNER

  QA INCOMPLETE — ARCORE_API_KEY absent. Cloud Anchors, Geospatial and Streetscape cannot
  start in this build (ERROR_NOT_AUTHORIZED). Set ARCORE_API_KEY in the environment or in
  $QA_KEYS_REPO_ROOT/local.properties.

BANNER
}
