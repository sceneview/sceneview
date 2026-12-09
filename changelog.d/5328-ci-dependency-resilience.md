<!-- category: Fixed -->
- **Build: route dependencies to their hosting repositories.** Google Maven dependencies no longer fall through to Maven Central, and the foojay plugin marker and implementation go directly to the Gradle Plugin Portal. CI uses longer network retries and timeouts without changing local build defaults, dependency versions or published APIs.
