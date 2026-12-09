<!-- category: Fixed -->
- **Website: a returning visitor no longer gets the previous deploy's stylesheets or scripts.** Every local CSS and JS URL on sceneview.dev, in its pages, its stylesheet `@import`s, the scripts that load other scripts, the docs and the web demo, now ends in `?v=` and the deployed commit, set at deploy time, so a new page never runs with a cached copy of the old CSS or JS.
