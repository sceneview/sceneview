<!-- category: Fixed -->
- **Website: `sceneview-web`'s `DEFAULT_SKYBOX_URL` resolves.** The neutral skybox it points to (`/assets/environments/neutral_skybox.ktx`, beside the default IBL) was never on the site, so apps passing it got a 404 and no sky. It is now served, the same file the Android SDK ships; published versions need no update.
