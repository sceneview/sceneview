<!-- category: Tests -->
- **A release keeps only `latest` and the last three minor versions of the API reference on sceneview.dev.** Each release used to add a 58 MB Dokka snapshot and never remove one. 66 of them made the site 4.46 GB, against the 1 GB GitHub Pages limit, and Pages builds started failing at random. Links to a removed version are redirected by the site's 404 page (#5586).
