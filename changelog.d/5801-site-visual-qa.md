<!-- category: Fixed -->
- SceneView Web draws sharp again on high-density screens: the pixel-ratio cap is 2 by default, as documented. It had dropped to 1.5 in `sceneview.js` in 4.80.0. Lower it with `setPixelRatio(1.5)` if a full-screen scene needs the frames.
- Website: the home page follows the light theme, the platforms page lists every maintained and retired target with its real package name, and the footer, the Shopify guides header and the mobile web demo are laid out cleanly.
