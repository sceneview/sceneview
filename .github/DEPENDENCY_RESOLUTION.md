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

Live HTTP checks on 2026-12-09 (POMs, not downloads of binaries):

| Coordinate | Google Maven | Maven Central |
|---|---:|---:|
| `androidx.compose:compose-bom:2026.09.00` | 200 | 404 |
| `com.google.ar:core:1.57.0` | 200 | 404 |
| `com.google.android.filament:filament-android:1.77.3` | 404 | 200 |
| `com.google.guava:guava:33.3.1-jre` | 404 | 200 |
| `com.google.code.gson:gson:2.13.1` | 404 | 200 |
| `org.robolectric:nativeruntime-dist-compat:1.0.18` | 404 | 200 |

Google's [repository index](https://dl.google.com/dl/android/maven2/master-index.xml)
also lists the Google-hosted groups. The failure diagnostic now re-probes only
URLs already reported by Gradle; it no longer constructs speculative requests
against both repositories for every missing coordinate.

## Incident evidence and limits

The errors below were supplied in the task brief. Public run metadata, the exact
settings at each run's head SHA, and check annotations were fetched independently.
GitHub's complete log-download endpoint returned HTTP 403 without authentication;
the historic HTTP status for the foojay failures cannot be established here.
Current successful probes do not prove a repository was healthy during a past run.
The [#5480 merge metadata](https://api.github.com/repos/sceneview/sceneview/pulls/5480)
dates its merge to **2026-12-07 23:47:47 UTC**, after the demo-subjects run started
at 23:22:40. Its merge SHA is `35a64025`, the first main run listed below.

| Run (UTC) | Evidence and cause | Mitigation |
|---|---|---|
| [47947791835](https://github.com/sceneview/sceneview/actions/runs/47947791835), Dec 7 23:47; [48089197756](https://github.com/sceneview/sceneview/actions/runs/48089197756), Dec 8 15:05 | Reported foojay marker lookup failures. Both [35a64025](https://github.com/sceneview/sceneview/blob/35a64025c2ddcc31ddc6ab84caf955a3718e9cdd/settings.gradle) and [89f0b1a2](https://github.com/sceneview/sceneview/blob/89f0b1a2b8746e329630b500bae7a4841def2e42/settings.gradle) have Central before the portal. A Central network error can interrupt this unnecessary lookup, but **429/5xx remains a hypothesis for these two runs**, not a proven status. A real portal failure is also possible. | Neither the marker nor its implementation is looked up on Central; CI retries transient failures at the owning repository. |
| [47943757235](https://github.com/sceneview/sceneview/actions/runs/47943757235), Dec 7 23:22 | The PR's [7b83d8cf settings](https://github.com/sceneview/sceneview/blob/7b83d8cfe3fd18992e45ac317a1ac6d4e15b6f5a/settings.gradle) still put Central before Google in dependency resolution: this head predates #5480. Its [lint annotations](https://api.github.com/repos/sceneview/sceneview/check-runs/147063990644/annotations) confirm exhausted HTTP 429 retries. The brief identifies Compose BOM and ARCore GET failures on Central. | Google-exclusive resolution removes those Central requests, including after a Google miss. |
| [47890868600](https://github.com/sceneview/sceneview/actions/runs/47890868600), Dec 7 18:27 | Reported Central GET failure for Robolectric's native runtime. Central is the correct host. The [Flutter job annotations](https://api.github.com/repos/sceneview/sceneview/check-runs/146880560967/annotations) confirm HTTP 429 after three command runs. This is rate limiting, not a Google routing error. | More patient Gradle repository retries/timeouts also reach this standalone Flutter build through the shared CI setup action. |
| [47843146983](https://github.com/sceneview/sceneview/actions/runs/47843146983), Dec 7 14:32 | Reported `androidx.test.ext:junit:1.3.0` resolution failure. The [0787fc4d settings](https://github.com/sceneview/sceneview/blob/0787fc4d9cbd3834983c802fea108288d4cac712/settings.gradle) have Central first and an unfiltered Google repository. The historical 429 diagnosis comes from the brief/#5328; public annotations alone do not show that status. | Google-exclusive resolution prevents the unnecessary Central lookup. |

The old plugin filters `androidx.*` and `com\\.google.*` do match
`androidx.compose`, `com.google.ar`, and even `com.google.ar.core`. ARCore's actual
Maven **group is `com.google.ar`**, artifact `core`. The problem was repository
order on the older PR head, plus non-exclusive includes in #5480: an include on
Google never excluded the same group from Central.

## CI network settings (Gradle 9.9.4)

### December 11 cache poisoning and plugin-marker failures

Measured on **2026-12-11**, the failed **Build & upload internal AAB** job in
[Deploy Demo to Play Internal (per-push), run 48849224308](https://github.com/sceneview/sceneview/actions/runs/48849224308)
saved `setup-java-Linux-x64-gradle-9b6788c8…`: **167 MB**, created at
**18:38:16Z**, two seconds before the job finished (18:38:18Z). It failed
during configuration with `org.jetbrains.kotlin.android` **2.4.21** not found,
before resolving the build graph. Later main and PR jobs restored this nearly
empty home for the same build-file hash, then downloaded dependencies again.
Healthy entries for other hashes measured **516–666 MB**. The repository held
**10.39 GB across 16 entries**, above its 10 GB cache quota, also causing eviction.

A healthy-sized cache does not remove Central rate limiting. The first attempt of
the #5720 Lint job ([run 48883129656, job 150330168400](https://github.com/sceneview/sceneview/actions/runs/48883129656/job/150330168400),
attempt 1) restored the **666 MB** entry `setup-java-Linux-x64-gradle-f0ec4eed…`
and still logged **18** `Received status code 429 from server: Too Many Requests`
for `kotlinx-coroutines-core-1.10.2.pom` on `repo.maven.apache.org` at 21:54:52Z.
`gh run view` shows the latest attempt by default; pass `--attempt 1` to read it.

The first mirror run of this PR ([run 48892157049](https://github.com/sceneview/sceneview/actions/runs/48892157049))
logged the mirror for the root build's plugins and dependencies, yet its
**Flutter plugin + demo APK** job still met a 429: `plugins.gradle.org/m2`
answered **303** for `kotlin-gradle-plugins-bom-1.9.20.pom` and the redirect to
`repo.maven.apache.org` returned **429**. The failing container was the
buildscript of Flutter's included `flutter_tools/gradle` build, which declares no
plugin repository and so uses the portal implicitly. The CI mirror therefore
also goes before the portal, and an empty plugin repository list is made
explicit (`gradlePluginPortal()`, Gradle's own default) so the mirror can sit in
front of it. `flutter build` hides Gradle's lifecycle output, so the mirror line
does not appear in that job's log.

All three runs of `retry-on-429.sh` failed over roughly three minutes. The logs
listed Maven Central and the Gradle Plugin Portal, but no HTTP status for the
marker request. The artifact returned HTTP 200 on Central, the portal and the
Google Central mirror when checked. That establishes availability at probe
time, not the historical failure status; **429 is still unproven for this
incident**. Earlier plugin failures are tracked in
[#5584](https://github.com/sceneview/sceneview/issues/5584).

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

## Verification

Local verification deliberately runs **no Gradle build**. The offline policy test
checks namespace boundaries and executes the actual CI environment shell snippet
in a temporary directory. The existing offline retry tests and `actionlint` cover
workflow changes. The basic cache provider and Robolectric
`actions/cache/restore@v6` / save keys and conditions remain unchanged; Gradle
cache write eligibility now follows the single-writer policy above.

The setup action and `ci.yml` are shared CI paths, so the PR runs:

- **Build libraries & samples:** `assembleDebug` (including the snippets compile
  guard), Android/TV demo assemblies, `:samples:android-demo:bundleRelease`, and
  the root/standalone warm-up configurations without writing the Gradle cache.
- **API compatibility:** `apiCheck` checks the committed public JVM signatures.
- **Lint / Unit tests:** existing lint, detekt and JVM/Robolectric tasks.
- **Build web targets / Compile KMP core / KMP native unit tests:** existing JS,
  desktop and native compilation/test tasks, exercising plugin transitives too.
- **Flutter plugin + demo APK:** the standalone build and Robolectric native
  runtime dependency implicated above.
- **CI retry scripts tests:** offline policy and existing retry regressions.

These are checks to await on the PR, not local results. No dependency catalog,
wrapper version, API dump, publication/signing configuration or SDK code changes;
CI builds and `apiCheck` validate resolution and compatibility, not bit-identical
published archives or cryptographic signatures.
