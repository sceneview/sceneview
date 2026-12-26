#!/usr/bin/env bash
# Builds and signs every Maven publication into <folder>, laid out as a Maven repository.
# The release uploads this folder, and the consumer check builds a new app against it.
#
#   maven-bundle.sh <folder>
#
# Signs with ORG_GRADLE_PROJECT_signingInMemoryKey, or with a throwaway key when it is not set.
source "$(dirname "$0")/../checks/lib.sh"
mkdir -p "$1"
MAVEN_BUNDLE="$(cd "$1" && pwd)"
export MAVEN_BUNDLE

if [ -z "${ORG_GRADLE_PROJECT_signingInMemoryKey:-}" ]; then
  GNUPGHOME="$(mktemp -d)"
  export GNUPGHOME
  gpg --batch --quiet --passphrase '' --quick-gen-key 'Throwaway <ci@invalid>' rsa2048 sign 1d
  ORG_GRADLE_PROJECT_signingInMemoryKey="$(gpg --batch --armor --export-secret-keys)"
  export ORG_GRADLE_PROJECT_signingInMemoryKey ORG_GRADLE_PROJECT_signingInMemoryKeyPassword=
fi

gradle --init-script .github/release/bundle.init.gradle publishAllPublicationsToBundleRepository --no-configuration-cache

# Maven Central wants each file, its signature, and the md5 and sha1 of the file. Nothing else.
find "$MAVEN_BUNDLE" -type f \( -name 'maven-metadata*' -o -name '*.asc.*' -o -name '*.sha256' -o -name '*.sha512' \) -delete

missing=0
while IFS= read -r file; do
  for side in asc md5 sha1; do
    [ -s "$file.$side" ] || { echo "::error::$file.$side is missing"; missing=1; }
  done
done < <(find "$MAVEN_BUNDLE" -type f ! -name '*.asc' ! -name '*.md5' ! -name '*.sha1')
[ "$missing" = 0 ]
count="$(find "$MAVEN_BUNDLE" -name '*.pom' | wc -l)"
[ "$count" -ge 13 ] || { echo "::error::$count publications, expected at least the 13 of 4.82.1"; exit 1; }
echo "$count publications in $MAVEN_BUNDLE"
