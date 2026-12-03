package io.github.sceneview.demo.whatsnew

/**
 * What the app says about a changelog entry, when the changelog's own headline is written
 * for developers rather than for the people using the app.
 *
 * `CHANGELOG.md` stays the source of What's new: an entry with no line here shows its own
 * headline, so a release still updates the screen by itself. This table only rewords the
 * headlines that read as engineering notes ("no longer read a closed AR session",
 * "analytics no longer record purchases") and hides the entries a user has no use for
 * (`null`): an asset nobody saw was deleted, the Play release notes pipeline changed.
 *
 * Keys are the headline as the app would show it otherwise: after [demoAppHeadline]
 * strips the scope label and [withoutIssueReferences] the issue numbers. A key that no
 * longer matches is harmless; `WhatsNewUserCopyTest` checks each one against the bundled
 * changelog so a typo cannot hide behind that.
 *
 * Writing a new fragment for the demo app: lead with a sentence a user would understand
 * ("Measure's plan shows the doors and windows you marked") and nothing needs to go here.
 */
internal val WHATS_NEW_USER_COPY: Map<String, String?> = mapOf(
    // v4.76.0
    "Demo apps (Android, iOS): analytics no longer record purchases" to
        "Your purchases are no longer recorded in the app's usage statistics",
    // v4.75.0
    "Ask in AR (beta)" to
        "Ask in AR (beta): ask a question out loud and the answer writes itself in your room",
    // v4.74.0
    "The unused Damaged Helmet preview images are gone" to null,
    // v4.73.0
    "No preview card shows the Damaged Helmet any more" to
        "New preview pictures for Model Viewer, Lighting, Camera controls and Performance test",
    "No third-party trademark on the demo's own scenes and cards" to
        "The motorcycle helmet in the scenes and cards no longer carries a brand badge",
    // v4.72.0
    "Finger Drawing and Streetscape no longer read a closed AR session" to
        "Finger Drawing and Streetscape start again cleanly after the camera stops",
    // v4.71.0
    "AR Measure and 3D Scan no longer read a closed AR session" to
        "AR Measure and 3D Scan start again cleanly after the camera stops",
    // v4.70.0
    "Spatial answer links" to "Share a spatial answer with a single link",
    "Give Matter a midnight-blue studio backdrop, lower side lighting, closer framing and a " +
        "warmer ivory memory foam finish with deeper wells" to
        "Matter has a new midnight-blue studio look and a warmer memory foam",
    "Smooth foam presses and recovery trails before the rim, brighten clear gel with internal " +
        "highlights and stronger ripple contrast, and sweep a brushed steel reflection across " +
        "the top during the idle orbit with a softer front bevel" to
        "Smoother foam presses, brighter gel and a brushed steel reflection in Matter",
    "Raw depth dots are drawn in one batch per colour band" to "The raw depth view runs more smoothly",
    "Keep SceneView shipping" to "Support SceneView with a tip from Home, the menu or About",
    "Google Play release notes are written for users" to null,
    "Useful feedback reports" to "Bug reports and feature requests are clearer to write",
    "AR demos no longer touch a closed camera session after a failure, preventing crashes" to
        "AR demos no longer crash when the camera fails",
    "Discard snackbars blocked by AR cards for ten seconds" to
        "Old messages no longer pop up late over AR cards",
    "Matter hint and per-frame scans" to "Matter's first hint fits large text sizes",
)

/** The headline the app shows for [headline], or `null` to leave the entry out. */
internal fun userFacingCopy(headline: String): String? =
    if (headline in WHATS_NEW_USER_COPY) WHATS_NEW_USER_COPY[headline] else headline
