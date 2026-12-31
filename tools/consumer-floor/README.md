# consumer-floor

A stand-alone Android app that depends on SceneView the way a user's project does: from Maven
(or from `mavenLocal` for a branch build), not from the sources of this repository.

Every toolchain number is a Gradle property, so one project covers every row of the
compatibility matrix in `README.md` and `llms.txt`. The `consumer` check of `ci.yml`, and every release,
build the top row. For another row:

```bash
gradle :app:assembleDebug -Psv=4.34.0 -Pagp=8.9.1 -Pkotlin=2.3.20 -Psdk=36 -Pjvm=21 \
  -Pbom=2026.06.01 -Pactivity=1.10.1
```

On AGP 9, add `-Pandroid.builtInKotlin=false -Pandroid.newDsl=false`. The defaults in
`gradle.properties` are the top row of the matrix.
