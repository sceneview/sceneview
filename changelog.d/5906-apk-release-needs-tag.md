<!-- category: Fixed -->
- **Release APKs no longer recreate a deleted tag**: `build-apks.yml` attaches the demo APKs only if the release tag still exists. A cancelled release (4.81.1) had its tag and a GitHub Release recreated on `main` by this job.
