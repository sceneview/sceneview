# consumer-floor

A stand-alone Android app that depends on SceneView the way a user's project does: from Maven
(or from `mavenLocal` for a branch build), not from the sources of this repository.

Every toolchain number is a Gradle property, so `.github/workflows/consumer-floor.yml` builds it
once per row of the compatibility matrix in `README.md` and `llms.txt`:

```bash
gradle :app:assembleDebug -Psv=4.34.0 -Pagp=8.9.1 -Pkotlin=2.3.20 -Psdk=36 -Pjvm=17 \
  -Pbom=2026.06.01 -Pactivity=1.10.1
```

On AGP 9, add `-Pandroid.builtInKotlin=false -Pandroid.newDsl=false`. The defaults in
`gradle.properties` are the top row of the matrix.
