# Sponsor logos: where they appear and who puts them there

`sponsors.json`, next to this file, is served at <https://sceneview.dev/assets/data/sponsors.json>.
It lists the sponsors whose tier puts a logo on SceneView's own pages and apps: Silver and Gold.
On 2026-12-09 the list is empty: nobody sponsors at either tier, on Open Collective or on GitHub
Sponsors.

The tiers and what they include are written on [Open Collective](https://opencollective.com/sceneview)
and [GitHub Sponsors](https://github.com/sponsors/sceneview). Both say the same thing. This file
does not change them; it says how each promise is kept.

## What each tier shows, and how

| Tier | Where the name or logo appears | Automatic or by hand |
|---|---|---|
| Backer ($5 a month) | Backer list on Open Collective; sponsor badge on GitHub | Automatic |
| Supporter ($25) | Name and link on [sponsors.html](https://sceneview.dev/sponsors.html#sponsors) | Open Collective: automatic (`assets/sponsors.js` reads its members). GitHub Sponsors: by hand, because the page reads only Open Collective |
| Bronze ($100) | Supporter, plus logo and link on the sponsors page and in the README | Open Collective: automatic (sponsors page, and the README's `organizations.svg` image). GitHub Sponsors: by hand in both places |
| Silver ($250) | Bronze, plus logo on the website home page and on the Sponsors screen of the demo apps | Entry in `sponsors.json` (`"tier": "silver"`). The Android demo's Sponsors screen reads that file once a demo release with it ships. **The home page has no sponsor slot yet**: build one that reads `sponsors.json` before the first Silver logo is due |
| Gold ($500, three places across both platforms) | Silver, plus logo in the documentation sidebar and at the top of the README, and a thank-you line in the notes of each major release | Entry in `sponsors.json` (`"tier": "gold"`): the docs sidebar picks it up (`docs/overrides/partials/sponsors.html`). README top and release notes: by hand |

## When a Silver or Gold sponsorship starts

1. Check on Open Collective or GitHub Sponsors that the contribution cleared and which tier it is
   on. Gold has three places in total, across both platforms.
2. Ask for the logo and the link to use. Commit the logo under `website-static/assets/sponsors/`
   as PNG or WebP (JPEG works too), about twice its display size: the Android demo cannot decode
   SVG, and the docs sidebar shows only logos served by sceneview.dev.
3. Add the sponsor to `sponsors.json` and set `updated` to the day's date:

   ```json
   {"name": "Example Inc.", "tier": "gold", "url": "https://example.com", "logo": "https://sceneview.dev/assets/sponsors/example.png"}
   ```

   `tools/test-site-consistency.cjs` and `tools/test-sponsors-slot.cjs` check the format.
4. Silver and Gold: put the logo on the home page (see the table: the slot is still to build).
5. Gold: add the logo at the top of `README.md`, and a thank-you line to the notes of the next
   major release.
6. If the sponsorship comes through GitHub Sponsors, also add the name or logo by hand to the
   sponsors page and the README, as Open Collective sponsors get automatically.

## When a sponsorship ends

Remove the entry from `sponsors.json`, the logo from the README and the home page, and the logo
file once no page uses it.
