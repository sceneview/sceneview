<!-- category: Fixed -->
- **Website: shared links show the current social card.** A day after `og-image.png` was replaced, sceneview.dev still served the old card from its CDN. Each page's `og:image` and `twitter:image` now carries a hash of the image at deploy, so a new card is a new URL for the CDN and for LinkedIn, Slack and X; its alt text describes the Night Circuit render it shows.
