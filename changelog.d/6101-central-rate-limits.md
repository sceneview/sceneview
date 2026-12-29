<!-- category: Fixed -->
- **Releases can finish when Maven Central rate-limits a runner.** The release checks another endpoint for each affected file and can use Central's publishing confirmation for that exact module and version. A missing file still blocks the release.
