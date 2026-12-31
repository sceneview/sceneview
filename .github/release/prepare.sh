#!/usr/bin/env bash
# Puts the version and its changelog on a release branch. Commits here, pushes nothing.
#
#   prepare.sh <X.Y.Z> <commit>
#
# The branch release/X.Y.Z starts from <commit>. When it already exists on GitHub, <commit> must be what
# it holds: the commit it was made from, or, once a fix was added to it, its last one. The changelog
# fragments of the fixes join the section of the version.
source "$(dirname "$0")/../checks/lib.sh"
version="$1"
branch="${RELEASE_BRANCH:-release/$version}"
[[ "$version" =~ ^4\.[0-9]+\.[0-9]+$ ]] || { echo "::error::The version must look like 4.84.0; major 4 is frozen."; exit 1; }
commit="$(git rev-parse --verify --quiet "${2:-none}^{commit}")" \
  || { echo "::error::Name the commit to release: '${2:-}' is not one."; exit 1; }

if git fetch --quiet origin "refs/heads/$branch" 2>/dev/null; then
  tip="$(git rev-parse FETCH_HEAD)"
  made_from="$(git log -1 --format=%P --grep="^release: $version$" "$tip^!")"
  if [ "$commit" != "$tip" ] && [ "$commit" != "$made_from" ]; then
    echo "::error::$branch already exists and ends at $tip, not at $commit. Release that one, or delete the branch."
    exit 1
  fi
  git checkout --quiet -B "$branch" "$tip"
else
  if git ls-remote --exit-code --tags origin "v$version" >/dev/null; then
    echo "::error::v$version is already released."; exit 1
  fi
  git checkout --quiet -B "$branch" "$commit"
fi
echo "$branch starts at $(git log -1 --format='%h %s')"

if [ -n "${GITHUB_ACTIONS:-}" ]; then
  git config user.name 'github-actions[bot]'
  git config user.email '41898282+github-actions[bot]@users.noreply.github.com'
fi

# A fix added after the version was prepared brings its own fragment. Put back the ones that the
# version already collected, so that the section is written once, with everything in it.
prepared="$(git log -1 --format=%H --grep="^release: $version$")"
fragments() { find changelog.d -name '*.md' ! -name README.md; }
if [ -n "$prepared" ] && [ -n "$(fragments)" ]; then
  late="$(mktemp -d)"
  fragments | xargs -I{} cp {} "$late/"
  git rm -rq --ignore-unmatch "samples/android-demo/whatsnew/$version"
  git checkout "$prepared^" -- changelog.d CHANGELOG.md samples/android-demo/whatsnew
  cp "$late"/*.md changelog.d/
fi

sed -i.bak "s/^VERSION_NAME=.*/VERSION_NAME=$version/" gradle.properties && rm gradle.properties.bak
if [ -z "$prepared" ] || [ -n "$(fragments)" ]; then bash .claude/scripts/collate-changelog.sh "$version"; fi

# sceneview-mcp has its own version. One that is not on npm yet goes out as it is; otherwise the next
# one, minor or patch as for the SDK.
if [ -z "$prepared" ]; then node .github/release/mcp-version.mjs "$version"; fi
mcp="$(node -p 'require("./mcp/package.json").version')"

bash .claude/scripts/sync-versions.sh --fix >/dev/null || true
node mcp/packages/shared/generate-sceneview-version.mjs
versions="$(bash .claude/scripts/sync-versions.sh || true)"
grep -q 'Errors (MISMATCH): 0' <<<"$versions" || {
  grep -i mismatch <<<"$versions"
  echo "::error::sync-versions.sh cannot align every version."
  exit 1
}
node tools/api-surface/generate.mjs --ref HEAD --version "$version"

git add -A
git diff --cached --quiet || git commit --quiet -m "release: $version"
git show --stat --format='%h %s' HEAD | tail -40
{
  echo "version=$version"
  echo "mcp=$mcp"
  echo "branch=$branch"
  echo "sha=$(git rev-parse HEAD)"
} | tee -a "${GITHUB_OUTPUT:-/dev/null}"
