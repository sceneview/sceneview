# CI dependency resolution

## Repository ownership

`settings.gradle` shares one list of Google Maven namespaces between plugin and
dependency resolution. Plugin repositories use matching includes/excludes;
dependency repositories use `exclusiveContent`, which also excludes those groups
from `mavenLocal()`. A Google miss cannot fall through to Central or the plugin
portal. Plugin management uses symmetric filters because `exclusiveContent`
there forbids plugins from adding `buildscript.repositories` (see
[Gradle's filtering documentation](https://docs.gradle.org/current/userguide/filtering_repository_content.html)).

Both the foojay convention marker group and its implementation module
`org.gradle.toolchains:foojay-resolver` are excluded from Central. Google excludes
them through its include filter, leaving only the Gradle Plugin Portal. The
[marker POM](https://plugins.gradle.org/m2/org/gradle/toolchains/foojay-resolver-convention/org.gradle.toolchains.foojay-resolver-convention.gradle.plugin/1.0.0/org.gradle.toolchains.foojay-resolver-convention.gradle.plugin-1.0.0.pom)
identifies that implementation. Their versions are unchanged.

**Do not make every `com.google.*` group exclusive to Google Maven.** That would
break this SDK's Filament dependency and build-tool transitives such as Guava,
Gson and Protobuf. The list covers the Google-hosted families used by this build,
including ARCore, Firebase, Play Services, Data Transport, Material, ML Kit,
MediaPipe, LiteRT and Android test tooling. Extend it when introducing a new
Google-hosted family; a publisher's name alone does not establish repository
ownership. `PREFER_PROJECT` remains necessary for Kotlin/JS's Node/Yarn repositories;
standalone builds under the bridge/sample directories retain their own settings.

## CI network settings (Gradle 9.9.4)

`plugins.gradle.org` redirects some files to `repo.maven.apache.org`, where they can meet the same
HTTP 429. The CI mirror below therefore also goes before the portal, and an empty plugin repository
list is made explicit (`gradlePluginPortal()`, Gradle's own default) so the mirror can sit in front
of it. `flutter build` hides Gradle's lifecycle output, so the mirror line does not appear in that
job's log.

### One cache writer

The composite action's `cache-write` input defaults to `false`. Only `ci.yml`'s
**Build libraries & samples** job opts in, and the action additionally requires
a hosted runner, `push`, and `refs/heads/main`. The job runs on every main push
that starts CI, even when the Android path filter is false. PRs, nightly runs,
deploys, tags and all other callers restore only; the Robolectric caches are
unchanged.

Before building, `warm-gradle-cache.gradle` resolves every resolvable project
and buildscript configuration in the root build and the standalone Flutter
Android build. It downloads external module artifacts without building project
outputs, and fails on resolution errors. Flutter SDK setup and `pub get` make
its separate plugin graph available. The same warm-up steps run read-only on
PRs so CI validates them before they can populate main's cache. The existing
assemblies still have to succeed. The writer has a 40-minute budget including
warm-up and cache upload. This populates the **Linux x64** home; native macOS
jobs retain their existing self-hosted home, and other OS/architecture keys
remain read-only.

The [Basic Caching documentation](https://github.com/gradle/actions/blob/main/docs/setup-gradle.md#basic-caching)
does **not** promise success-only saves. The
[v6 action](https://github.com/gradle/actions/blob/v6/setup-gradle/action.yml)
declares `post-if: '!cancelled()'`, so post-processing also runs after failure.
Its [basic provider](https://github.com/gradle/actions/blob/v6/sources/src/cache-service-basic.ts)
ignores `_buildResults` when saving; an exact restored key skips saving, but a
miss can save after a failed build. `cache-cleanup: on-success` is an enhanced
provider feature, not a save-on-success guard for basic.

`purge-failed-gradle-cache` waits for the writer **including its post-actions**.
On an unsuccessful writer it lists the exact key in `refs/heads/main` and uses
`gh cache delete` for the matching IDs. No match is a successful no-op; API and
deletion errors fail the purge job. The key is recorded before setup or Flutter
can generate files, using the basic provider's OS, Node architecture and hash
patterns. Only the purge job has `actions: write` inside CI; the reusable nightly
call must also grant that permission ceiling, although its purge is skipped.
A failed writer can evict an existing healthy entry with the same key; the next
successful writer repopulates it. Concurrent readers can restore an entry
before the purge, but cannot save it again.

Basic entries are immutable, have no restore-key fallback, and bundle `caches`
and `wrapper` into one entry without cleanup. The new CI `.gradle` init scripts
are included in its build-file hash, so this change rotates away from the
poisoned key without deleting live caches locally. Subsequent build-file
changes create fresh keys; old entries remain subject to GitHub eviction.

### Hosted CI Central mirror

The shared action installs `ci-maven-mirror.gradle` into hosted jobs' Gradle
`init.d`, alongside the existing diagnostics. It inserts
`https://maven-central.storage-download.googleapis.com/maven2/` immediately
before each Central repository, retaining `repo.maven.apache.org` as fallback
when a release is absent from the mirror. Google's own
[mirror page](https://storage-download.googleapis.com/maven-central/index.html)
documents that endpoint; the
[Google Cloud announcement](https://cloudplatform.googleblog.com/2015/11/faster-builds-for-Java-developers-with-Maven-Central-mirror.html)
describes the service. The mirror page explicitly says it is not an officially
supported Google product. Repository fallback handles missing content; it is
not a failover guarantee for mirror network errors or HTTP 5xx.

`beforeSettings` covers **pluginManagement**, including settings-plugin markers,
as well as dependency repositories. Project and buildscript Central repositories
are covered too, including `buildSrc` and standalone builds. Original repository
objects and their content filters remain intact. Mirrors reuse the root settings'
`googleMavenGroups` exclusions and exclude both foojay coordinates; Google-only
groups still resolve from Google Maven and foojay still resolves from the portal.
Standalone builds retain their own settings policy. No SDK repository declaration
or `settings.gradle` changes, and no mirror init script is installed on the
shared self-hosted Mac.

### Retries and evidence

The Gradle distribution itself is downloaded by the wrapper, before any of the
settings below apply. With the wrapper's defaults (10 s timeout, no retry) one
slow response fails the job: main's build of 2026-12-18 stopped on
`gradle-9.9.3-bin.zip failed: timeout (10000ms)` after "Attempt 1/1".
`gradle-wrapper.properties` therefore sets `networkTimeout=30000`, `retries=3`
and `retryBackOffMs=2000` (the delay doubles: 2 + 4 + 8 s), on every machine.
[Gradle documents these keys](https://docs.gradle.org/current/userguide/gradle_wrapper.html).

For dependencies, the shared `setup-gradle` action appends JVM
system properties to `GRADLE_OPTS` through `GITHUB_ENV`, preserving existing
options. All its callers, including the reusable CI called by `nightly-ci.yml`,
inherit them. No user-home or project `gradle.properties` is written, so a
self-hosted runner's interactive builds keep their defaults.

| System property | Gradle default | CI value |
|---|---:|---:|
| `org.gradle.internal.repository.max.tentatives` | 3 attempts total | 5 attempts total |
| `org.gradle.internal.repository.initial.backoff` | 1,000 ms | 2,000 ms |
| `org.gradle.internal.http.connectionTimeout` | 30,000 ms | 60,000 ms |
| `org.gradle.internal.http.socketTimeout` | 30,000 ms | 60,000 ms |

Verified against the pinned version's sources:
[ErrorHandlingModuleComponentRepository](https://github.com/gradle/gradle/blob/v9.9.4/platforms/software/dependency-management/src/main/java/org/gradle/api/internal/artifacts/ivyservice/ivyresolve/ErrorHandlingModuleComponentRepository.java),
[JavaSystemPropertiesHttpTimeoutSettings](https://github.com/gradle/gradle/blob/v9.9.4/platforms/software/resources-http/src/main/java/org/gradle/internal/resource/transport/http/JavaSystemPropertiesHttpTimeoutSettings.java),
and [NetworkingIssueVerifier](https://github.com/gradle/gradle/blob/v9.9.4/platforms/software/dependency-management/src/main/java/org/gradle/api/internal/artifacts/repositories/transport/NetworkingIssueVerifier.java).
`max.retries` is not the retry setting read by this Gradle version. Backoff doubles
between attempts (2 + 4 + 8 + 16 = 30 seconds total sleep). Retryable failures
include timeouts, HTTP 408/429 and 5xx; missing artifacts and authentication failures
are not repaired by waiting. These are internal properties: recheck the sources
when upgrading the wrapper.

Whole-command reruns stay narrow. `retry-on-429.sh` reruns a command only on
Gradle's own HTTP 429 failure line, or when a plugin could not be resolved
before any project task ran (`could not resolve plugin artifact`, no
`> Task :` line outside `:buildSrc:`). That plugin failure happens while
configuring, so a rerun cannot hide a compilation or test failure (#5584:
`org.jetbrains.kotlin.android` 2.4.21, twice on 2026-12-09, both green on a
plain rerun). Any other output is returned at once, and so is a run whose log
also shows an independent failure (a Kotlin `e:` line, `Compilation error`, or
`Build completed with N failures`). A sustained Google/Central/portal
outage, missing version, broken proxy, or exhausted retry budget can still fail CI.
Plugin-resolution reruns append `--info` once and retain it on later attempts,
so Gradle prints the failing marker request's HTTP evidence. The first attempt
keeps normal verbosity. Diagnostics also accept reported mirror and plugin-portal
URLs, without inventing requests or following redirects.
Robolectric's runtime SDK downloads use their own resolver; the existing separate
Robolectric caches remain necessary.
