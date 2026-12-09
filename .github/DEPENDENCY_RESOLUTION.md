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

## CI network settings (Gradle 9.9.3)

The wrapper version is unchanged. The shared `setup-gradle` action appends JVM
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
[ErrorHandlingModuleComponentRepository](https://github.com/gradle/gradle/blob/v9.9.3/platforms/software/dependency-management/src/main/java/org/gradle/api/internal/artifacts/ivyservice/ivyresolve/ErrorHandlingModuleComponentRepository.java),
[JavaSystemPropertiesHttpTimeoutSettings](https://github.com/gradle/gradle/blob/v9.9.3/platforms/software/resources-http/src/main/java/org/gradle/internal/resource/transport/http/JavaSystemPropertiesHttpTimeoutSettings.java),
and [NetworkingIssueVerifier](https://github.com/gradle/gradle/blob/v9.9.3/platforms/software/dependency-management/src/main/java/org/gradle/api/internal/artifacts/repositories/transport/NetworkingIssueVerifier.java).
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
Robolectric's runtime SDK downloads use their own resolver; the existing separate
Robolectric caches remain necessary.

## Verification

Local verification deliberately runs **no Gradle build**. The offline policy test
checks namespace boundaries and executes the actual CI environment shell snippet
in a temporary directory. The existing offline retry tests and `actionlint` cover
workflow changes. Neither `cache-read-only`, `cache-provider`, nor Robolectric
`actions/cache/restore@v6` / save keys or conditions changes.

`settings.gradle` and the setup action are shared CI paths, so the PR runs:

- **Build libraries & samples:** `assembleDebug` (including the snippets compile
  guard), Android/TV demo assemblies and `:samples:android-demo:bundleRelease`.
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
