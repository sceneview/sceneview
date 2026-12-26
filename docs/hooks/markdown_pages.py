"""Publish each docs page's Markdown source next to its HTML, for AI agents.

`/docs/nodes/` is also served as `/docs/nodes.md`, and every page's <head> points at it with
`<link rel="describedby" type="text/markdown">`. An agent can then fetch the one section it
needs instead of the whole `llms-full.txt`. The Markdown is the page's source as written (front
matter removed): the docs use no include syntax, so nothing is left unresolved.
"""

from pathlib import Path
import itertools
import re
import sys


def on_page_read_source(page, config, **kwargs):
    properties = (Path(__file__).resolve().parents[2] / "gradle.properties").read_text(encoding="utf-8")
    version = re.search(r"^VERSION_NAME\s*=\s*(\S+)", properties, re.MULTILINE)
    if not version:
        raise ValueError("VERSION_NAME missing from gradle.properties")
    content = page.file.content_string.replace("{{ sceneview_version }}", version.group(1))
    # The sceneview-web browser bundle needs the Filament.js runtime it was built against.
    toml = (Path(__file__).resolve().parents[2] / "gradle" / "libs.versions.toml").read_text(encoding="utf-8")
    filament_web = re.search(r'^filamentWeb\s*=\s*"([^"]+)"', toml, re.MULTILINE)
    if not filament_web:
        raise ValueError("filamentWeb missing from gradle/libs.versions.toml")
    content = content.replace("{{ filament_web_version }}", filament_web.group(1))
    if "{{ play_services_location_version }}" in content:
        location = re.search(r'^playServicesLocation\s*=\s*"([^"]+)"', toml, re.MULTILINE)
        if not location:
            raise ValueError("playServicesLocation missing from gradle/libs.versions.toml")
        content = content.replace("{{ play_services_location_version }}", location.group(1))
    if page.file.src_uri == "contributing.md":
        content = re.sub(r"\]\(([^ )]+)\)", lambda m: m[0] if re.match(r"(?:[a-z][\w+.-]*:|/|#)", m[1]) else f"](https://github.com/sceneview/sceneview/blob/main/{m[1]})", content)
    return content


def on_page_markdown(markdown, page, config, **kwargs):
    # A redirect stub (`redirect:` front matter) is noindex and only forwards the reader:
    # keep it out of the search index too, or a search lands on "This guide has moved".
    if page.meta.get("redirect"):
        page.meta["search"] = {"exclude": True}
    return markdown


def on_page_context(context, page, config, **kwargs):
    # contributing.md is copied from the root CONTRIBUTING.md at deploy time (docs.yml), so the
    # theme's "Edit this page" link would open docs/docs/contributing.md, which is not in the repo.
    if page.file.src_uri == "contributing.md":
        page.edit_url = "https://github.com/sceneview/sceneview/edit/main/CONTRIBUTING.md"
    # A page generated from samples/recipes/ (tools/recipe-pages.mjs) is edited there.
    if page.meta.get("recipe"):
        page.edit_url = f'https://github.com/sceneview/sceneview/edit/main/{page.meta["recipe"]}'
    return context


def _markdown_path(url: str) -> str:
    # "" -> "index.md", "nodes/" -> "nodes.md", "codelabs/codelab-ar-compose/" -> "codelabs/codelab-ar-compose.md"
    return (url.rstrip("/") or "index") + ".md"


def on_post_page(output, page, config, **kwargs):
    if page.markdown is None or page.file.src_uri.endswith(".txt"):
        return output
    relative = _markdown_path(page.url)
    target = Path(config["site_dir"]) / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    title = page.title or ""
    body = page.markdown
    if title and not body.lstrip().startswith("# "):
        body = f"# {title}\n\n{body}"
    target.write_text(body, encoding="utf-8")
    link = f'<link rel="describedby" type="text/markdown" href="{config["site_url"].rstrip("/")}/{relative}">'
    # tools/prepare-site.py resolves the star count into website-static/ before this build.
    home_file = Path(__file__).resolve().parents[2] / "website-static/index.html"
    home = home_file.read_text(encoding="utf-8") if home_file.exists() else ""
    stars = re.search(r'<span data-github-stars>([0-9.]+k?)</span>', home)
    if stars:
        output = output.replace('<span data-github-stars></span>', '<span data-github-stars>' + stars[1] + '</span>')
    return output.replace("</head>", f"  {link}\n</head>", 1)


GITHUB_RELEASES = "https://github.com/sceneview/sceneview/releases"
SOURCE_NOTES = "https://github.com/sceneview/sceneview/blob/main/CHANGELOG.md"
# release.yml publishes each version's CHANGELOG.md section as its GitHub release notes, so a version
# number links to its release. These releases have an empty body or only a compare link, and
# UNPUBLISHED versions have no release (CHANGELOG_CHECK_RELEASES=1 tools/test-docs-changelog.py
# checks the list against GitHub).
NO_RELEASE_NOTES = frozenset({"4.50.0", "4.46.0", "4.41.0", "4.33.0", "4.0.7", "4.0.6", "4.0.5", "4.0.3",
                              "4.0.1", "3.5.0"})
# Entries about the project's own machinery, not the SDK or its apps.
MAINTAINER_LABEL = re.compile(r"^(?:CI|Repository|Tooling|Test(?:s|ed)?|Build|Internal|Release(?: process| workflow)?|QA|Agents?|Docs tooling|Website tooling|Developer tooling|Maintainers?|Infrastructure|Follow-ups?|What's still in flight|Closed without code|Verified fixed|Sample-app review|(?:Render|Unit|Screenshot|Instrumented|Snapshot) tests?)\b", re.I)
# Words that make a published sentence maintainer detail. Applied to the label and the published
# sentence only: deeper in a note they say how a public change was made or checked (most library
# notes name a source path; judging whole notes would drop about a third of the highlights).
MAINTAINER_DETAIL = re.compile(r"\b[\w.-]+\.(?:sh|py|yml|yaml|mjs|cjs)\b|(?:\b(?:samples|mcp|tools|gpt|scripts)|(?<![\w.])\.(?:github|codex-plugin|claude))/|memory-backup-|\bgit (?:checkout|revert|reset)\b|\(\s*P[123]\s*\)|\bCI\b|\bworkflows?\b|GitHub-hosted runners?|\bRobolectric\b|Maven Central rate|\bfunding(?:\.json| manifest)\b|\bchangelog fragments?\b|\bfragment changelog\b|\btowncrier\b|\brelease tags?\b|\btagged as a patch\b|(?i:\bstore listings?\b)|(?<!Google )\bPlay listing\b|\b(?:two|both) listings\b|\b(?:App|Play) Store (?:listing|production|release|deploy|submission|review)|\b(?:App|Play) Store\b[^.]*\bscreenshots?\b|\b[Ss]tore[- ]screenshots?\b|\bdeploy(?:s|ed|ment)?\b|\bAAB\b|\bscreenshot diff\b|\.filamat\b|\bmatc\b|^Verified on\b|\baudit\b|(?i:\b\w+-QA\b(?!-))|\bQA (?:pass|runs?)\b|\bstale\b.{0,40}?\breferences\b"
                               r"|\bApp Review\b|(?i:\brelease pipeline\b|\bnpm token\b|\bdetekt\b|\brender (?:tests?|goldens?)\b|\bCloudflare workers?\b)|\b(?:[Rr]epo|freshness) guards?\b"
                               r"|\bchangelog lint\b|\bBiome\b|\bthis PR\b|\bpool AVD\b|\bemulator (?:leg|pool|script)\b|\bverified end-to-end\b"
                               r"|\bscreenshot regression\b|\bscreenshots (?:are|were) (?:re-)?captured\b|\bcopilot-instructions\b|\bDependabot\b"
                               r"|\bTODO\b|\bmarketing surfaces?\b")
# A code span naming a script or a path in the repository; spans pair from the left, so "`A` / `B`" is
# no path. A path is a folder ("`react-native/`"), a file ("`docs/docs/llms.txt`", "`~/.gradle`"), a glob,
# three segments or more, or a top-level folder of the repository ("`samples/android-demo`"). A fraction
# ("`1/125`"), a division ("`X.X / Y.Y MB`"), a closing tag ("`/>`"), a site route ("`/view`"), an npm
# package ("`@sceneview/sceneview-web`"), a URI ("`sceneview://api`") and a media type ("`text/markdown`")
# are not; nor is a member that starts like a script name ("`LightNode.shadowColor`").
SCRIPT = re.compile(r"[\w*>-]\.(?:sh|py|tsx?|yml|yaml|mjs|cjs|kts)\b")
REPOSITORY_FOLDER = re.compile(r"(?:\.?agents|arsceneview[\w-]*|assets|branding|buildSrc|changelog\.d|design|docs|flutter|gpt"
                               r"|gradle|mcp[\w*-]*|pro|react-native|samples|sceneview(?:-[\w-]+)?|SceneViewSwift|[\w-]+-worker"
                               r"|tools|website-static|origin|claude)")
URI = re.compile(r"[a-z][\w+.-]*://[^\s`\"')]*|\b(?:text|image|model|application|audio|video|font)/[\w.+-]+")
# The maintainers' agent set-up, automation, release secrets and repository chores. A note that names
# one anywhere is about the repository, even when its first sentence does not say so.
INTERNAL_DETAIL = re.compile(r"\b(?:CLAUDE|AGENTS)\.md\b|\bCodex (?:CLI|delegat\w*|prompt)|\bworktrees?\b|\bPostToolUse\b|\bpre-push\b|\bClaim Gate\b|\bmulti-agent\b|\bship-blocker\b|\brebase[- ]rescue\b|\bvisual revert\b|\brejected visuals\b|\bplaceholder items\b|\bMarketplace clone\b|\bGitHub secrets?\b|_API_KEY\b[^.\n]*\bsecret|\bDistribution certificate\b|\bprovisioning profile\b|\$\{\{|\bworking method\b|\bscan replay bench(?:mark)?\b|\bversion bumper\b|\bGA4\b|\bsubmission packet\b|\bmerge grader\b|\bagent jobs?\b|\bcontent gate\b|\bpr-review\b|\bself-hosted\b[^.\n]*\brunners?\b|/issue-batch\b|\bmutants?\b|\bfork (?:PRs?|pull requests?)\b|\.(?:cursor|windsurf)rules\b|\bautomation-map\b|\bagent harness\b"
                             r"|\bauto-fil(?:ed|ers?)\b|\bmissing[- ]verdict\b|\bREVIEW_INCOMPLETE\b|\bself-modification guard\b|\brelease bod(?:y|ies)\b"
                             r"|\bsimctl\b|\bandroid-tooling\b|\bandroid_cli_\w+|\bmutation-tested\b|\bissue-form\b|\bstale-bot\b"
                             # The in-app feedback backend, the demo's store version number, the QA build and the
                             # store screenshot build, merge automation and repository housekeeping.
                             r"|\bfeedback-worker\b|\bMARKETING_VERSION\b|\bauto-merg\w*|\brepo(?:sitory)? clean-?ups?\b"
                             r"|\btracked in git\b|\binternal (?:asset )?tooling\b|\bQA (?:build|flavou?r|APK)\b|\bcapture build\b"
                             # The QA state pin, the store screenshot compositor and tests that fail other pull requests.
                             r"|\bqa_state\b|\bcompose\.py\b|\bunrelated (?:PRs|pull requests)\b", re.I)
# The maintainers' test bench and review rounds (how a change was found or checked), their design
# notes, AI sessions and the author's other apps. Never in a published sentence: a parenthesis or a
# trailing clause that names one goes first (without_asides), so the change it qualifies still publishes.
# Tests are part of the bench: a test class or method ("`DemoFreshnessTest`", "`testSearchReturnsResults`")
# and a test count ("834 tests across all tools", "(590 tests)").
TEST_NAME = r"\b(?:[A-Z]\w*Tests?(?:\.kt|\.swift)?|test[A-Z]\w*)\b"
BENCH = re.compile(r"\bQA\b|\bqa_mode\b|\bqaMode\b|\bSprint-\d+\b|\bTier-\d\b|\bDESIGN\.md\b|\bARMV\b|\bWill It Fit\b|" + TEST_NAME +
                   r"|(?i:\breview follow-ups?\b|\b(?:\d+|two|three|four|five) follow-ups\b"
                   r"|\bfollow-ups? (?:to|from|of) (?:the )?(?:\S+ )?(?:review|audit|sweep|batch|PRs?)\b"
                   r"|\breview[- ]nits?\b|\b(?:hardening|security|device|post-merge) review\b|\bAI sessions?\b"
                   r"|\bafter (?:an? |the )?(?:on-device |device )?review\b"
                   r"|\b\d[\d,]*\+? (?:[A-Za-z]+ )?tests?\b|\bsign(?:ed)?[- ]off\b|\bin-repo\b|\b(?:is|are|was|were) the emulator\b)")
# A trailing clause that only adds bench detail: "…; aligned with `DESIGN.md`", "…, as in ARMV",
# "…, 2360 tests across 98 suites".
ASIDE_BOUNDARY = r";\s|\s[—–]\s|,\s(?=as in\b|\d[\d,]* (?:[A-Za-z]+ )?tests\b)"
# "… regressions surfaced by Tier-2 Wave 4 security review: …", "… raised after on-device QA measured …":
# the phrase goes up to the next punctuation. "after the QA-reported race" only loses "QA-reported".
FOUND_BY = re.compile(r"\s+(?:(?:surfaced|caught|found|flagged|spotted|reported) (?:by|in|during)"
                      r"|after (?:an? |the )?(?:on-device |device )?(?:QA|review)\b)(?:[^:;,.—–()]*[^\s:;,.—–()])?")
REPORTED_BY = re.compile(r"\b(?:on-device |device[- ])?(?:QA|review)-(?:reported|found|flagged|caught|spotted)\s+")
# A sentence that points at the note before it ("all shipped this broken pair") says nothing alone.
LEANS_ON_PREVIOUS = re.compile(r"\b(?:this|these|those) (?:broken|faulty|same) \w+|\breading this as\b"
                               r"|\bin the same (?:set|batch|pass)\b", re.I)
# A highlight of this many words or fewer, with no API name or version number in it, is a bare label
# ("Exposure neutralised.", "No-key build."). A label takes the first clause of its detail instead, or goes.
FRAGMENT_WORDS = 3
# A note without a bold label is judged as a whole: naming a script, a workflow or GitHub Actions
# anywhere makes it a note about the repository ("Claude now starts some work without being asked.").
TOOLING = re.compile(r"\b[\w-]+\.(?:sh|py|yml|mjs|cjs)\b|\.github/|\bactions/[\w-]+|\[skip ci\]|\bCI Gate\b|\bgh pr\b")
# Prices, plans and payments are not release highlights: the paid MCP gateway of 4.0 is gone,
# and support goes through Open Collective and GitHub Sponsors.
COMMERCIAL = re.compile(r"\bStripe\b|\bpaid support\b|\bcheckout\b|\bbilling\b|\bpricing\b|\bpaid[- ]tiers?\b|\bPro tier\b|\bFREE_TOOLS\b|\bmcp-gateway\b|\bMCP Gateway\b|\b(?:the|hosted) gateway\b|\bpurchases?\b|\bpayments?\b|\btips? fund\b|[$€£]\s?\d|\d\s?[€£]", re.I)
# The website (sceneview.dev: its home page, playground, docs site and marketing pages) is not the SDK, and a note
# about how it looks or reads is not a release highlight. The domain is the website only on its own: "mcp.sceneview.dev"
# is the MCP server, and a link target is not read (see website()).
WEBSITE = (r"(?:\b(?:web ?site|site's|site-wide|home ?page|landing[- ]page|playground|docs site|website-static|dragon canvas)\b"
           r"|(?<![\w.])`?(?:https?://)?sceneview\.(?:dev|github\.io)\b)")
# A note on what the website says about privacy (its policy, consent, cookies, telemetry) is for every
# visitor and every app that ships the SDK: it is never a note on the website's presentation (see privacy()).
PRIVACY = re.compile(r"\b(?:privacy|consent|telemetry|cookies?|personal data|GDPR)\b", re.I)
# A privacy page, banner or button is an element of the page ("the cookie consent banner has rounded corners"),
# unless the note says what happens to the data ("the consent dialog asks once and remembers a refusal"): a fact word
# that governs data, within three words ("lists every cookie", "says what the SDK collects"), data that is collected,
# stored or sent ("no event is sent until it is on"), or a page that tracks. "The cookie banner lists its buttons in
# one row" and "the privacy page stores its scroll position" are about the page.
PRIVACY_UI = re.compile(r"\b(?:privacy|consent|telemetry|cookies?)\s+(?:\w+\s+)?(?:banners?|pages?|links?|buttons?|dialogs?"
                        r"|prompts?|pop-?ups?|modals?|bars?|icons?|toggles?)\b", re.I)
PRIVACY_DATA = (r"(?:cookies?|data|analytics|events?|identifiers?|(?-i:IDs?|IP)|visits?|visitors?|consent|choices?|refusals?"
                r"|answers?|preferences?|telemetry|tracking|logs?|accounts?|third[- ]part(?:y|ies)|anything|nothing|what|which)\b")
PRIVACY_FACT = re.compile(r"\b(?:collect\w*|stor(?:e|es|ed|ing|age)|asks?|asked|sends?|sent|shar(?:e|es|ed|ing)|tracks?|tracked"
                          r"|remember\w*|refus\w*|accept\w*|declin\w*|delet\w*|retain\w*|anonymi\w*|records?|recorded|lists?"
                          r"|listed|names|says|explains?|describes?)(?:\s+(?!(?:and|or|but)\b)[\w'-]+){0,3}?\s+" + PRIVACY_DATA
                          + r"|\b" + PRIVACY_DATA + r"\s+(?:is|are|was|were|gets?|stays?)\s+(?:not\s+|never\s+|only\s+|no longer\s+)?"
                          r"(?:collected|stored|sent|shared|tracked|remembered|recorded|logged|kept|retained|deleted|anonymi\w+)"
                          r"|\bsets? (?:no )?cookies?\b|\btrack(?:s|ed)\b|\b(?:not|never|no longer)\s+tracks?\b|\bopt(?:s|ed)?[- ](?:in|out)\b|\bnothing is\b", re.I)
# An API name in a code span makes a note one about the SDK, whatever address it names: "`DEFAULT_IBL_URL` now points
# at sceneview.dev". A type with a case change in its name ("`ARSceneView`", "`HDRLoader`", "`SceneView { }`"), a
# member of a type ("`Node.worldScale`"), a nested type ("`View.BloomOptions`", "`Texture.Builder()`"), a constant, a
# camelCase member ("`loadModel()`"), a call ("`engine.destroy()`"), a qualified name ("`io.github.sceneview.Scene`")
# or one capitalized word with a call, a block or type arguments ("`Scene { }`", "`Box(1f)`", "`Node<T>`"). A UI
# label ("`Get started`", "`Playground`", "`Open {model}`", "`Home<br>`") or a file ("`Three.js`", "`Three.JS`") is
# not one.
FILE_TYPES = r"(?:js|mjs|cjs|ts|kt|kts|swift|glb|gltf|usdz|ktx|hdr|png|jpe?g|webp|svg|html?|css|json|md|txt|py|sh|ya?ml|xml)"
API_NAME = re.compile(r"`(?:[A-Z][A-Za-z0-9]*?(?:[a-z0-9][A-Z]|[A-Z][a-z])\w*|[A-Z][A-Z0-9]*_[A-Z0-9_]+|[a-z][a-z0-9]*[A-Z]\w*"
                      r"|[A-Z]\w*\.(?!" + FILE_TYPES + r"\b)[a-z]\w*|[A-Z]\w*\.(?!(?i:" + FILE_TYPES + r")\b)[A-Z]\w*"
                      r"|[A-Z][a-z0-9]*(?=\s?\{(?:\s[^`]*)?\}|\([^`)]*\)|<(?:(?:in|out)\s)?[A-Z])"
                      r"|[a-z]\w*(?:\.\w+)+\(\)|[a-z]\w*(?:\.[a-z]\w*)*\.[A-Z]\w*)"
                      r"(?:\(\))?(?:\s?\{[^`]*|\([^`]*|<[^`]*|\.(?!" + FILE_TYPES + r"\b)[A-Za-z_][^`]*)?`")
# The start of a note whose subject is the website: "Website: …", "The website's home hero film …", "Old website
# addresses …", "A website page …", "Rebuild the static website …", "Bring back the website's … pages",
# "Refreshed sceneview.dev with …".
WEBSITE_SUBJECT = re.compile(r"(?:[a-z]+(?: back)? )?(?:(?:the|a|an|old) )?(?:(?:static|main) )?" + WEBSITE, re.I)
# What a developer uses on the web is not the website's presentation: the web SDK and its viewer (not Google's
# model-viewer), the routes that open, embed or replay a model (/view, /open, /embed, /preview, /rerun and its AR
# session page), the docs and API reference routes, the MCP server, llms.txt, code snippets, examples and code tabs,
# and SceneView in Claude Artifacts. A note that names one stays, wherever it is (see website()).
TOOL = re.compile(r"\bsceneview\.js\b|\bsceneview-web\b|\bSceneView Web\b|<?\bscene-view\b|(?<!model-)\bviewers?\b|\bembeds?\b"
                  r"|\bAR session (?:page|viewer)\b|\bAPI reference\b"
                  r"|(?:sceneview\.(?:dev|github\.io)|(?<![\w.]))/(?:view|open|embed|preview|rerun|docs|api)\b"
                  r"|\bMCP\b|\bllms\.txt\b|\bsnippets?\b|\bcode tabs?\b|\bexamples?\b|\bClaude Artifacts?\b", re.I)
# A note that names the website and one of these is also about the SDK, its apps or its docs ("Fixed CDN versions in
# README and website", "on the website and in the Android demo") and stays; so does a website note whose scope or
# subject names one ("Website and README: …", "Website and docs code examples …"). "Demo pages" and "demo
# galleries" are the website's.
PRODUCT = re.compile(r"\b(?:README|demo(?:s|'s)?(?!\s+(?:pages?|galler(?:y|ies))\b)|apps?|samples?|Android|iOS|macOS|visionOS"
                     r"|Flutter|React Native|SDK|API|librar(?:y|ies)|modules?|agents?|Maven|npm|Kotlin|Swift\w*|Compose|ARCore"
                     r"|ARKit)\b", re.I)
DOCS = re.compile(r"\b(?:docs?|documentation|guides?|cookbook|recipes?|codelabs?|KDoc)\b(?! site)", re.I)
# Design detail says nothing to a developer: typefaces, the palette's own names ("ink" on "paper"), design tokens,
# color roles, state layers and lengths in CSS pixels. Read only in the prose of a demo app or website note
# (showcase()), never in a code span: "`TextNode` accepts custom typefaces" and "strokes use `androidx.ink`" are API.
DESIGN = re.compile(r"\b(?:Newsreader|Inter|Roboto(?: Flex| Serif)?|Google Sans(?: Flex)?|SF Pro|Space Grotesk|Instrument Serif"
                    r"|Fraunces|Geist)\b(?!-)|\b(?:typefaces?|display titles|downloadable fonts?|font fallbacks?)\b|\bink\b|\bon paper\b"
                    r"|\bdesign tokens?\b|\bcolou?r roles\b|\bstate layers\b|\d\s?px\b")
# A design token is a kebab-case name ("new `motion-handover` token"), not an API value ("an `Authorization` token").
TOKEN = re.compile(r"`[a-z]+(?:-[a-z]+)+` tokens?\b")
# A named look ('a new "Atelier" look', 'the "Night" theme') loses its name: "a new look", "the theme".
NAMED_LOOK = re.compile(r"(?:\bnew )?\"[A-Z]\w*\" (look|theme)\b")
# Words only a design note uses: a named look and the palette's own names ("ink primary actions on paper"). A note
# without a scope that uses them is the demo's or the website's (see showcase()), not the library's.
# Read only in a note without a code span or a type name: "`StrokeNode` keeps its ink on a tracking loss" is API.
DESIGN_VOICE = re.compile(r"\"[A-Z]\w*\" (?:look|theme)\b|\bink (?:primary|on)\b|\bon paper\b|\bdesign tokens?\b|\bcolou?r roles\b"
                          r"|\bstate layers\b")
# A length or a time in a parenthesis ("(it started at 570 px, now 360 px)", "(up to 2 ms)"), how long a glitch
# lasted ("for ~85 ms") and the viewport widths a layout fix was checked at ("between 601 and 720 px") are the
# maintainers' measurements. A before/after figure ("in 150 ms instead of 350 ms") is the change itself, and a default
# or a bound ("(default 250 ms)", "(minimum 12 dp)") is what a developer sets: both stay.
MEASURE = re.compile(r"\d\s?(?:px|ms|dp)\b")
BOUND = re.compile(r"\b(?:default|minimum|maximum|min|max)\b", re.I)
DURATION = re.compile(r"\s+(?:for (?:~\s?|about |up to )?|between \d+(?:\s?(?:px|dp))? and )\d[\d.]*\s?(?:ms|px|dp)\b")
# A scope that names a demo app or the website: its notes may carry design detail (see showcase()).
SHOWCASE = re.compile(r"\b(?:demo(?:s|'s)?|android-demo|ios-demo|samples?|3D Scan)\b|" + WEBSITE, re.I)
# A note about the library names it: a code span, a platform, a CamelCase type (see showcase() for platforms).
PLATFORM = re.compile(r"\b(?:Android|iOS|macOS|visionOS)\b")
LIBRARY = re.compile(r"`|\b(?:SDK|API|librar(?:y|ies)|modules?|Android|iOS|macOS|visionOS|Kotlin|Swift\w*|Compose|ARCore|ARKit"
                     r"|Filament)\b|\b[A-Z][a-z]+[A-Z]\w*\b")
# A first word that stays in lower case: a package, a tool or a module ("npm", "sceneview-web", "llms.txt").
LOWERCASE_NAME = re.compile(r"(?:npm|adb|arcore|react-native|model-viewer|gradle\w*|sceneview\S*|arsceneview\S*|mcp\S*|[\w-]+-demo)\b")
# Companies are named only with public evidence that their app ships SceneView (a checked store
# build, a public build file or a Maven Central POM). Lenskart ships Sceneform Maintained, Safie's
# evidence is a public talk, and Arte, Lascade (SmartRuler) and Forty rest on their teams' word:
# bullets naming them stay in CHANGELOG.md.
UNPROVEN_BRANDS = re.compile(r"\b(?:Arte|Lascade|SmartRuler|Forty|Lenskart|Safie)\b")
# Wording fixed for the public page; CHANGELOG.md keeps the history as written.
PUBLIC_WORDING = (
    (re.compile(r"\brefonte from\b"), "redesigned from"),
    (re.compile(r"\brefonte\b"), "redesign"),
    # Spatial answer is a demo app screen (samples/android-demo), not a library API.
    (re.compile(r"^Android: add Spatial answer, an offline dimension parser and strict versioned payload shown as\b"),
     "Demo app (Android): Spatial answer, an offline dimension parser and strict versioned payload, is shown as"),
    (re.compile(r"\bsceneview\.github\.io/(view|open)\b"), r"sceneview.dev/\1"),
    # The demo app rework is the highlight, not the maintainers' QA pass that prompted it.
    (re.compile(r" after a full QA pass:"), ":"),
    # Other viewers did open .3mf (three.js has a 3MF loader), so the claim stays out of the highlights.
    (re.compile(r", that nothing on Android or the web could view"), ""),
    # Notes written for the maintainers judged the old state ("honest", "lying", "truthful") or named an internal
    # pass or tier; the page says what changed.
    (re.compile(r"\s+honestly\b"), ""),
    (re.compile(r"\bdocumented truthfully\b"), "documented correctly"),
    (re.compile(r"\bthe truthful version\b"), "the real version"),
    (re.compile(r"\bthe honest-subset notes\b"), "the notes on what each port supports"),
    (re.compile(r"\bthe honest (platform matrix)\b"), r"the \1"),
    (re.compile(r"\ban honest, user-facing line\b"), "a clear, user-facing line"),
    (re.compile(r"\b([Hh])onest ((?:capability|demo-status) badges)\b"), lambda m: ("A" if m[1] == "H" else "a") + "ccurate " + m[2]),
    (re.compile(r"\bdocumentation is now honest\b"), "documentation is now accurate"),
    (re.compile(r"\band Save to Photos is honest\b"), "and after Save to Photos the controls no longer offer the moved file"),
    (re.compile(r"^Honest unavailable state, no fake success\."), "A clear unavailable state instead of a fake success."),
    (re.compile(r"^Honest gap, stated\b"), "Known gap, stated"),
    (re.compile(r"\bStrip lying\b"), "Remove inaccurate"),
    (re.compile(r" — film-mode pass:"), ":"),
    (re.compile(r" \(`?Tier-S`? events\)"), ""),
    (re.compile(r"\bDecompose `Node` god class\b"), "Split the `Node` class"),
)
# Highlights written for the public page, keyed by release and bold label, where the note's own words
# would not do. Another release with the same label publishes its own words.
HIGHLIGHTS = {
    # The label alone said nothing; its detail opened on the review round that produced it.
    ("4.12.0", "API consistency polish"):
        "API consistency polish: `onSessionFailed` is soft-deprecated in favor of the typed `onSessionFailure`, "
        "`DepthHitResultNode` takes a custom `hitTest` lambda, and `cameraConfigFilter` takes sets for `depthSensor` "
        "and `stereoCamera`.",
    # The public API this release added, not the maintainers' replay QA that uses it (ARReplayProbe.kt).
    ("4.66.0", "AR replay QA grades every demo on real checks"):
        "`LocalARSessionProbe` lets one probe hand a recorded ARCore session to every `ARSceneView` below it and "
        "watch its frames; `ARReplayProbe` counts the frames replayed and the anchors tracking, records the frame "
        "at which the first plane tracked, and measures how much of the screen the visible models cover.",
    # The label alone named a date without giving it.
    ("4.72.0", "Migration guide: the right 16 KB page-size date"):
        "Migration guide: Google Play requires 16 KB page-size support for updates of apps targeting API 35+ "
        "from February 1, 2027.",
    ("4.78.0", "Demo app: two tabs that say what they hold, 3D and AR"):
        "Demo app: 3D and AR demos now have separate tabs.",
}
# The site is in American English. Words of the published text change; code spans, link targets,
# URLs, file names, quoted UI strings ("Replay + analyse") and identifiers (a capital after the first
# letter: "greyScale", "UI") do not.
US_SPELLING = (
    (re.compile(r"^(colo|behavio|favo|hono|flavo|neighbo|harbo|labo|rumo|vapo|armo|humo|odo|savo|endeavo)ur"
                r"(s|ed|ing|ful|less|ite|ites|al|ally|able|ably)?$"), r"\1r\2"),
    (re.compile(r"^((?:centi|milli|kilo|micro|nano)?met|cent|lit|fib|calib|theat|spect|lust|sab|meag)re(s?)$"), r"\1er\2"),
    (re.compile(r"^((?:centi|milli|kilo|micro|nano)?met|cent|lit|fib|calib|theat|spect|lust|sab|meag)red$"), r"\1ered"),
    (re.compile(r"^centring$"), "centering"),
    (re.compile(r"^grey(s|ed|ing|ish|scale|ness)?$"), r"gray\1"),
    (re.compile(r"^(catalog|analog)ue(s?)$"), r"\1\2"),
    (re.compile(r"^(catalog|analog)ued$"), r"\1ed"),
    (re.compile(r"^(\w*?(?:normal|neutral|organ|recogn|stabil|standard|summar|synchron|linear|parameter|parametr|optim"
                r"|initial|serial|visual|minim|maxim|priorit|custom|final|util|categor|emphas|author|local|special"
                r"|sanit|character|memor|random|token|general|harmon|central|capital|digit|apolog|critic|real|modern"
                r"|penal|polar|rational|symbol|theor|virtual|quant|raster|vector|materi|amort|monet|equal|formal"
                r"|anonym|ellips|personal|styl|industrial|commercial|internal|external|tessell?at|deserial))"
                r"is(e|es|ed|ing|ation|ations|er|ers|able)$"), r"\1iz\2"),
    # "analyses" stays: it is the plural of "analysis" more often than a verb.
    (re.compile(r"^(anal|paral|catal)ys(e|ed|ing|er|ers)$"), r"\1yz\2"),
    (re.compile(r"^(\w*?(?:label|cancel|model|travel|level|signal|tunnel|channel|fuel|funnel|dial|pedal))l(ed|ing|er|ers)$"), r"\1\2"),
    (re.compile(r"^artefact(s?)$"), r"artifact\1"),
)
# Release dates from GitHub Releases where old headings omit or misstate them.
RELEASE_DATES = {
    "4.0.1": "2026-04-13", "4.0.0": "2026-04-12", "4.0.0-rc.1": "2026-04-11",
    "3.6.0": "2026-03-30",
    "3.3.0": "2026-03-24", "3.1.2": "2026-03-20", "3.1.1": "2026-03-19", "3.0.0": "2026-03-15",
    "2.3.0": "2025-04-19",
}
# Versions with notes in CHANGELOG.md that were never tagged or published.
UNPUBLISHED = {"4.36.0": "4.37.0", "3.1.0": "3.1.1"}
# Published releases whose notes are on GitHub Releases only.
EXTERNAL_RELEASES = {
    "3.2": ("2026-03-20", "https://github.com/sceneview/sceneview/releases/tag/v3.2.0",
            "New node types: PhysicsNode, DynamicSkyNode, FogNode, ReflectionProbeNode, LineNode, PathNode, "
            "BillboardNode and TextNode."),
}
# CHANGELOG.md headings that name another release than the notes under them, as GitHub Releases has it: the
# notes headed "v3.6.2" are those of 3.6.1 (2026-04-03); 3.6.2 itself is in EXTERNAL_PATCHES.
RELABELED = {"## v3.6.2 — Cross-Platform Parity + Render Testing\n": "## v3.6.1 — 2026-04-03\n"}
# Patch releases on GitHub Releases whose notes are not in CHANGELOG.md: the latest one's date, and a note.
EXTERNAL_PATCHES = {
    "3.6": ("2026-04-07", "3.6.2 fixes a crash in `AugmentedFaceNode` on zero-size mesh buffers and stale face "
            "updates, and updates dependencies; its notes are on "
            "[GitHub Releases](https://github.com/sceneview/sceneview/releases/tag/v3.6.2)."),
    "2.3": ("2026-12-22", "2.3.1 to 2.3.5 are maintenance releases of the View-based 2.x line; their notes are on "
            "[GitHub Releases](https://github.com/sceneview/sceneview/releases/tag/v2.3.5)."),
}
# Summaries on the index prefer a library change over demo app, website, docs or MCP news.
NOT_LIBRARY = re.compile(r"\b(?:demos?|demo's|android-demo|ios-demo|samples?|sample apps?|3D Scan|scan's|website|sceneview\.dev|playground|README|docs?|documentation|branding|Play listing|MCP|sceneview-mcp|GPT|Thanks|Bug report|launcher|Sketchfab|Rolling Balls)\b", re.I)
# Index summary of a release whose highlights are all demo app, sample or website changes; one of them
# may follow (see changelog_pages).
DEMO_ONLY = "Demo app and sample updates; no library change among the highlights."
DEMO_SCOPE = re.compile(r"^(?i:demo(?: app)?s?|sample apps?|website|playground|(?:android|ios|macos|web) demo(?: app)?)"
                        r"(?: \([^)]*\))?: (\w)")
# A minor version whose latest patch does not say what the minor was about.
MINOR_SUMMARIES = {
    "3.0": "Compose-native rewrite: the entire public API is redesigned around Jetpack Compose.",
}
# When the latest patch has no public highlights, describe the changes in the minor line.
FALLBACK_MINOR_SUMMARIES = {
    "4.15": "SceneMeshNode adds classified ARCore Streetscape Geometry meshes, alongside iOS camera modes and demo updates.",
    "4.6": "Unified demo titles and subtitles across Android and iOS, plus fixes for material and environment loader leaks.",
}
# Read in CHANGELOG.md, on the category headings and the notes a page publishes.
BREAKING = re.compile(r"(?im)^### [^\n]*(?<!non-)\bbreaking\b(?! fix)|^- (?:\*\*)?(?:Breaking\b|[^\n]*\(breaking\b)|\bno deprecated overload\b")
REF = "\x00"
# Punctuation inside a code span is code: reference clean-up leaves "() ->" and "= ..." alone.
PROTECTED = str.maketrans("().,;:", "\ue000\ue001\ue002\ue003\ue004\ue005")
RESTORED = {target: source for source, target in PROTECTED.items()}
# A reference that a sentence leans on ("#2855 moved …", "a post-#2897 build", "pointed at [#3072]",
# "Known consequence — #2897 becomes live")
# leaves no sentence behind once it is removed.
LEANS_ON_REFERENCE = re.compile("^" + REF + r"\s+[a-z]|\b(?:pre|post)-" + REF + r"|\bat " + REF + r"|[—–:]\s*" + REF + r"\s+[a-z]")
CLAUSE_END = r"(?<!e\.g)[:;]\s|\s[—–]\s"
# A note that opens on the one before it ("Its …", "The same gate …", "What the check does not cover:")
# says nothing on its own.
FOLLOWS_PREVIOUS = re.compile(r"^(?:Its|Relatedly|The same|The helper|The suite|Hardened the same|What the \w+ does not)\b")


def balanced(text):
    """Code spans, double quotes, parentheses and brackets all close."""
    if text.count("`") % 2:
        return False
    prose = re.sub(r"`[^`]*`", "", text)
    return (prose.count('"') % 2 == 0 and prose.count("“") == prose.count("”")
            and prose.count("(") == prose.count(")") and prose.count("[") == prose.count("]"))


def cut(text, boundary):
    """The text before the first boundary that leaves no code span, quote or parenthesis open."""
    for match in re.finditer(boundary, text):
        if balanced(text[:match.start()]):
            return text[:match.start()]
    return text


def first_sentence(text):
    """The first whole sentence. Abbreviations such as "e.g." do not end it, nor does a full stop
    inside a code span, a quote or a parenthesis."""
    guarded = re.sub(r"\b(e\.g|i\.e|vs|etc|approx|Inc|cf)\.", lambda m: m[0].replace(".", "\u2024"), text.strip())
    sentence = cut(guarded, r'(?<=[.!?])\s+(?=[A-Z("`#\[])').replace("\u2024", ".").strip()
    return sentence if sentence.endswith((".", "!", "?")) else sentence.rstrip(" ,:;") + "."


def mark_references(text):
    """Issue, pull request and commit references become one marker each."""
    commit = r"`?\b(?=[0-9a-f]*[a-f])(?=[0-9a-f]*\d)[0-9a-f]{7,40}\b`?"
    # A link whose text is a reference ("[#12](…)", "[PR #12](…)", "[`abc1234`](…)") becomes a marker.
    text = re.sub(r"\[[^\]]*?(?:#\d+|" + commit + r")[^\]]*\]\([^)]*\)", REF, text)
    # A bare "#1" or "#11" is a rank or an item ("the #1 open-source SDK", "card #11"), not an issue.
    text = re.sub(r"(?:\b(?:issue|PR|pull request|audit|umbrella)\s+#\d+|(?<![\w&])#\d{3,})(?:\s+[A-Z]+-\d+(?:\.\.\.\d+)?)?", REF, text)
    text = re.sub(r"\(\s*(?:commit\s+)?" + commit + r"\s*\)", "(" + REF + ")", text)
    # "since `2556c467`": a commit in a code span is a reference too, and so is a bare "[#3072]".
    text = re.sub(r"`(?=[0-9a-f]*[a-f])(?=[0-9a-f]*\d)[0-9a-f]{7,40}`|\[" + REF + r"\]", REF, text)
    text = re.sub(r"\bP[123]\s*[—–:-]\s*", "", text)
    # "#1, #2, and #3" is one marker.
    return re.sub(REF + r"(?:\s*(?:,\s*(?:and\s+)?|and\s+|[&+/–-]\s*)" + REF + ")+", REF, text)


def without_references(text):
    """Issue, pull request and commit references go; the words that only pointed at them go too."""
    text = mark_references(text)

    def parenthesis(match):
        # Keep the parts of "(…)" that say something once the reference and its connector are gone.
        parts = [part.strip() for part in re.split(r"[,;]", match[1])]
        kept = [part for part in parts if part and REF not in part
                and not re.fullmatch(r"(?:part of|follow-up|via|umbrella|closes|reopens|PR \d+/\d+|Sprint-\d+|workstream \d+|P\d\w?|[A-Z]{2,}-[A-Z0-9]+)", part)]
        return " (" + ", ".join(kept) + ")" if kept else ""

    # "ported from @radcli14's #1)" credits the work; "`ModelViewerDemo`'s #2114 IBL fix" only loses the number.
    text = re.sub(r"'s " + REF + r"(?=\s*(?:[.,;:!?)\]]|$))", "'s work", text)
    text = re.sub(r"`[^`]*`", lambda span: span[0].translate(PROTECTED), text)
    nested = r"(?:[^()]|\([^()]*\))*"  # a link target inside the parenthesis
    text = re.sub(r"\s*\((" + nested + REF + nested + r")\)", parenthesis, text)
    text = re.sub(r"^(Thanks to .+?) for " + REF + r"\.?$", r"\1 for their contributions.", text)
    # "added in #5159 now applies" / "the wording from #4521" / "Fixed #1: text"; a reference that names
    # the thing after it keeps its preposition: "companion to #1151 fillLightNode port".
    prepositions = r"(\s+(?:in|of|from|via|see|by|per|to|for|with|after|since)\s+)"
    text = re.sub(prepositions + REF + r"\s+(?=[a-z]+[A-Z]\w*\b|`)", r"\1the ", text)
    text = re.sub(prepositions + REF, "", text)
    text = re.sub(r"^\s*" + REF + r"\s*:?\s*", "", text)
    text = text.replace(REF, "")
    text = re.sub(r"\s*\(\s*(?:[–,;&]|and|\s)*\)", "", text)
    text = re.sub(r",(?:\s*,)+", ",", text)
    text = re.sub(r"\s{2,}", " ", text)
    # Space before a closing mark goes; a leading dot (".glb", ".firstPerson") or an ellipsis keeps its space.
    text = re.sub(r"\s+([.,;:])(?![\w.])", r"\1", text)
    return re.sub(r"\(\s+", "(", text).replace(" )", ")").strip().translate(RESTORED)


def repository_path(token):
    """"samples/android-demo", "docs/docs/llms.txt", "react-native/", "~/.gradle", "**/*.md"."""
    segments = token.split("/")
    first, last = segments[0], segments[-1]
    if (len(segments) < 2 or not first or "" in segments[1:-1] or first.startswith("@")
            or not re.search(r"[^\W\d]|[~.*<{…]", first)):
        return False
    return bool(last == "" or re.search(r"\.[A-Za-z]\w*$", last) or len(segments) > 2 or first[0] in "~.*"
                or "*" in token or REPOSITORY_FOLDER.fullmatch(first))


def code_path(text):
    spans = (URI.sub("", span) for span in re.findall(r"`[^`]*`", text))
    return any(SCRIPT.search(span) or any(map(repository_path, re.split(r"[\s\"'()\[\]=,;`]+", span))) for span in spans)


def maintainer_detail(text):
    return bool(MAINTAINER_DETAIL.search(text) or code_path(text))


def us_spelling(text):
    """British spellings of the published words become American ones ("colour" → "color")."""
    def word(match):
        original = match[0]
        if any(c.isupper() for c in original[1:]):
            return original  # an identifier or an acronym
        lower = original.lower()
        for pattern, replacement in US_SPELLING:
            if pattern.match(lower):
                lower = pattern.sub(replacement, lower)
                return lower[:1].upper() + lower[1:] if original[:1].isupper() else lower
        return original

    # Code spans, quoted strings, link targets and URLs are left as written.
    parts = re.split(r"(`[^`]*`|\"[^\"\n]*\"|“[^”]*”|\]\([^)]*\)|[a-z][\w+.-]*://[^\s`\"')]*)", text)
    return "".join(part if index % 2 else re.sub(r"(?<![\w./@#\\])[A-Za-z]+(?![\w(/@\\]|\.\w)", word, part)
                   for index, part in enumerate(parts))


def public_wording(sentence):
    for pattern, replacement in PUBLIC_WORDING:
        sentence = pattern.sub(replacement, sentence)
    return us_spelling(sentence)


def fragment(sentence):
    """A bare label: a few words, no API name and no version number ("Exposure neutralised.", "React
    Native."). "Filament 1.82.0." says what changed."""
    return ("`" not in sentence and not re.search(r"\b\d+\.\d+\b", sentence)
            and len(sentence.split()) <= FRAGMENT_WORDS)


def without_asides(sentence):
    """Drop what only names the test bench, a review round or another app: a parenthesis
    ("(Pixel 9 device review)"), a "found by" phrase ("surfaced by Tier-2 … review") or a trailing
    clause ("; aligned … with `DESIGN.md`", ", as in ARMV"). The change it qualifies stays."""
    text = re.sub(r"`[^`]*`", lambda span: span[0].translate(PROTECTED), sentence)  # code keeps its parentheses
    bench = lambda part: BENCH.search(part.translate(RESTORED))
    aside = lambda match: "" if bench(match[0]) else match[0]
    # A parenthesis before a colon is part of the scope ("Feedback (FeedbackContextTest): …"), not an aside.
    text = re.sub(r"\s*\((?:[^()]|\([^()]*\))*\)(?!:)", aside, text)
    text = REPORTED_BY.sub("", text)  # "after the QA-reported race" keeps "after the race"
    text = FOUND_BY.sub(aside, text)
    text = re.sub(r"\bSprint-\d+\s+", "", text)  # "the Sprint-1 placement UX kit"
    # "A; B; C, as in ARMV." keeps "A; B; C": the cut is at the last boundary before the bench term.
    term = bench(text)
    heads = [text[:boundary.start()] for boundary in re.finditer(ASIDE_BOUNDARY, text) if boundary.start() < term.start()] if term else []
    head = next((head for head in reversed(heads) if balanced(head) and not fragment(head)), None)
    if head is not None:
        text = head.rstrip(" .,:;") + "."
    return text.translate(RESTORED)


def website(sentence):
    """A note about the website's presentation: its subject is the website ("sceneview.dev playground: …", "The
    website's home hero film …", "Rebuild the static website …"), unless its scope or subject also names the SDK, its
    apps or its docs ("Website and README: …", "Website and docs code examples …", "iOS website links …"); or it
    names the website and none of them ("Use the blue prism brand mark across the main website"). A note that names a
    tool a developer uses on the web (TOOL) or says what the site does with privacy (PRIVACY) is never one: "Website:
    every model on `/view` …", "Website: the privacy policy says what the SDK collects". An address in a code span is
    not the website, and an API name makes the note one about the SDK."""
    text = re.sub(r"\]\([^)]*\)", "]", sentence)  # a link target says where, not what changed
    if TOOL.search(text) or (privacy(text) and not design(text)):
        return False
    subject = WEBSITE_SUBJECT.match(text)
    if subject:
        scope = re.match(r"([^:]{1,40}):(?:\s|$)", text)
        joined = re.match(r"(?:'s)?\s*(?:and|&|\+)\s+(?:the\s+)?(\S+(?:\s+\S+)?)", text[subject.end():])  # "and React Native …"
        named = " ".join([subject[0]] + [part[1] for part in (scope, joined) if part])
        return not (PRODUCT.search(named) or DOCS.search(named))
    return (bool(re.search(WEBSITE, masked(text, paths_only=True), re.I)) and not API_NAME.search(text)
            and not PRODUCT.search(text) and not DOCS.search(text))


def privacy(text):
    """What the note says about privacy: a privacy term, not as a page element unless the note says what happens to
    the data."""
    return bool(PRIVACY.search(text)) and (not PRIVACY_UI.search(text) or bool(PRIVACY_FACT.search(text)))


def masked(text, paths_only=False):
    """The prose of a sentence: each code span keeps its place and length, without its content. With `paths_only`,
    only a span that holds the address of a file or an asset folder goes, wherever it sits in the span
    ("`https://sceneview.dev/models/robot.glb`", "`curl -I https://sceneview.dev/models/robot.glb`",
    "`https://sceneview.dev/environments/`"): a page
    ("`https://sceneview.dev/shopify/`", "`sceneview.dev/teams`", "`/playground.html`"), "`sceneview.dev`" and
    "`playground`" still name the website."""
    span = (r"`[^`]*?(?:https?://)?[\w-]+(?:\.[\w-]+)+/(?:[^`\s\"')]*\.(?!html?(?!\w))\w{1,8}(?![\w./-])"
            r"|(?:[^`\s\"')]*/)?(?:models|environments|assets|textures)/)[^`]*`" if paths_only else r"`[^`]*`")
    return re.sub(span, lambda span: "`" + "_" * (len(span[0]) - 2) + "`", text)


def clause_start(before):
    """Whether a word that follows `before` opens a sentence or a clause ("Demo: ", "… — ")."""
    return not before.strip() or bool(re.search(r"(?:[:.;!?]|\s[—–])\s*$", before))


def sentence_start(before):
    """Whether a word that follows `before` opens a sentence."""
    return not before.strip() or bool(re.search(r"[.!?]\s+$", before))


def sub_prose(pattern, replace, text):
    """`pattern` replaced in the prose of `text` only; `replace(match, before)` sees all that precedes the match."""
    mask, out, last = masked(text), [], 0
    for match in pattern.finditer(mask):
        out += [text[last:match.start()], replace(match, mask[:match.start()])]
        last = match.end()
    return "".join(out + [text[last:]])


def outside_code(text, change):
    """`change` applied to the prose only, never inside a code span."""
    return "".join(part if index % 2 else change(part) for index, part in enumerate(re.split(r"(`[^`]*`)", text)))


def showcase(sentence):
    """A note about a demo app or the website, where design detail is noise: its scope names one ("Demo app: …",
    "Demo app. Titles use …", "3D Scan (demo): …"), or it speaks the design's own words ('New "Atelier" look — ink
    primary actions on paper'). Any other note is the library's: "Camera gestures treat a move under 8 px as a tap"
    and "Text nodes accept custom typefaces" say what a developer gets. So is a note that names the library, a code
    span, a type name or a platform ("Android: AR drawing keeps its ink on a tracking loss"): its words are not the
    design's. A label is read on its own: one that names the library is its title ("Filament MSAA samples.", "No demo
    code in the library."), a platform beside a demo is the demo's ("iOS demo.", "Demo (Android)."), and a platform
    in the text after it, or beside a named look ('New "Atelier" look on Android and iOS'), does not make it the
    library's."""
    code = re.search(r"`|\b[A-Z][a-z0-9]+[A-Z]\w*", sentence)  # a code span or a type name: the note is the library's
    scope = re.match(r"(.{1,40}?)(?::\s|\s[—–]\s)", sentence)
    if scope and SHOWCASE.search(scope[1]):
        return True  # "`model-viewer` demo: …", "iOS demo (SketchfabService): …"
    title = None if scope or code else re.match(
        r"(.{1,40}?)(?<!\bvs)(?<!\be\.g)(?<!\bi\.e)(?<!\bincl)(?<!\betc)\.\s", sentence)
    label = (scope or title)[1] if scope or title else sentence
    named = LIBRARY.search(PLATFORM.sub("", label))
    if title and SHOWCASE.search(label) and not named:
        return True
    platform = PLATFORM.search(label) and not SHOWCASE.search(label) and not NAMED_LOOK.search(sentence)
    return not (code or named or platform) and bool(DESIGN_VOICE.search(sentence))


def design(part):
    """Design detail in the prose of `part`: a design term, or a design token's name."""
    return bool(DESIGN.search(masked(part)) or TOKEN.search(part))


def without_design(sentence):
    """In a demo app or website note, drop design detail: a parenthesis that names it or holds a measurement
    ("(downloadable fonts with system fallbacks)", "(it started at 570 px, now 360 px)"), how long a glitch lasted
    ("for ~85 ms") and a trailing clause that names it ("— ink primary actions on paper, …"). A named look is "a new
    look"; cobalt is blue. The change it qualifies stays, and so do code spans, defaults and bounds."""
    if not showcase(sentence):
        return sentence
    text = sub_prose(COBALT, lambda cobalt, before: "Blue" if sentence_start(before) else "blue",
                     sub_prose(NAMED_LOOK, named_look, sentence))
    text = outside_code(text, lambda prose: DURATION.sub("", prose))
    mask = masked(text)
    for match in reversed(list(re.finditer(r"\s*\((?:[^()]|\([^()]*\))*\)(?!:)", mask))):
        if design(text[match.start():match.end()]) or (MEASURE.search(match[0]) and not BOUND.search(match[0])):
            text, mask = text[:match.start()] + text[match.end():], mask[:match.start()] + mask[match.end():]
    term = DESIGN.search(mask)
    heads = [text[:end.start()] for end in re.finditer(r";\s|\s[—–]\s", mask) if term and end.start() < term.start()]
    head = next((head for head in reversed(heads) if balanced(head) and not fragment(head)), None)
    return head.rstrip(" .,:;") + "." if head is not None else text


COBALT = re.compile(r"\b(?:SceneView )?[Cc]obalt(?:[ -]blue)?\b")


def named_look(look, before):
    """'a new "Atelier" look' is "a new look", 'the "Dark" theme' is "the theme", 'Demo: new "Atelier" look' is
    "Demo: a new look": the name goes, the sentence keeps its own words, and only a clause that opens on the look
    takes "a"."""
    new = "new " if look[0].startswith("new ") else ""
    return ("a " if clause_start(before) else "") + new + look[1]


def without_category(sentence, category):
    """"Fixed: restarts no longer leak …" under "### Fixed" says "Fixed" twice: the prefix goes. The next word takes a
    capital only when it is a plain lower-case word ("collaborative-session"), not a name ("iOS", "llms.txt", "npm")."""
    prefix = re.match(r"(\w+):\s+(?=\S)", sentence)
    stem = lambda word: re.sub(r"(?:es|ed|e|s|d)$", "", word.lower())
    if not (prefix and category and stem(prefix[1]) == stem(category[4:].strip())):
        return sentence
    rest = sentence[prefix.end():]
    if re.match(r"[a-z]+(?:-[a-z]+)*(?=[\s,;:]|$)", rest) and not LOWERCASE_NAME.match(rest):
        return rest[:1].upper() + rest[1:]
    return rest


def highlight(bullet, version=None, warn=None):
    """One complete sentence for a top-level release-note bullet, or None for maintainer detail. `warn`
    hears of a bare label that publishes nothing though nothing marks it as maintainer detail."""
    text = " ".join(re.split(r"\n[ \t]+[-*] ", bullet)[0].split())[2:]
    titled = re.match(r"\*\*(.+?)\*\*\s*(.*)", text)
    label = titled[1].replace("*", "").strip() if titled else ""
    if code_path(label):
        # A label keeps its code spans ("`ViewNode<Content>`"), except a path, which reads as plain words.
        label = label.replace("`", "")
    alone = []  # the label alone, when the detail joined to it is maintainer detail
    if titled and titled[2].lstrip().startswith(":") and ":" not in label:
        # "**Demo app**: detail" reads as the scope prefix "Demo app:".
        label, titled = label.rstrip(". ") + ":", re.match(r"(.*?)\s*:\s*(.*)", label + ": " + titled[2].lstrip()[1:].strip())
    elif titled and re.fullmatch(r"\[[^\]]+\]", label):
        label = label[1:-1] + ":"  # "**[Android AR]** Fix …" is a scope too
    written = HIGHLIGHTS.get((version, without_references(label).rstrip(" .:")))
    if written:
        return written
    if MAINTAINER_LABEL.match(label or text) or maintainer_detail(label or ""):
        return None
    # The whole note, not only the sentence kept from it, says whether it is about the repository.
    if INTERNAL_DETAIL.search(text) or (not titled and TOOLING.search(text)) or FOLLOWS_PREVIOUS.match(text.lstrip("*")):
        return None
    rest = titled[2].strip() if titled else ""
    rest = rest[1:].strip() if rest.startswith(".") else rest  # "**Label**. Detail"
    source = re.match(r"\((?:[^()]|\([^()]*\))*\)\s*", rest)
    if source and code_path(source[0]):
        rest = rest[source.end():]  # "**Flutter** ([`flutter/sceneview_flutter`](…)) — detail" names where, not what
    if titled and label.endswith(":") and rest:
        sentence = label + " " + first_sentence(rest)
    elif titled and len(label.replace("`", "")) < 45 and rest:
        # "**Label** — detail" and "**Label**, and detail" continue the label; a capital starts a sentence.
        joiner = "" if rest[:1] in ",;:" else " " if rest[:1].islower() or rest[:1] in "—–+&(/" else ". "
        sentence = label.rstrip(". ") + joiner + first_sentence(rest)
        alone = [label.rstrip(" .,:;") + "."]
    elif titled:
        sentence = label.rstrip(" .,:;") + "."
    else:
        sentence = first_sentence(text)
    if titled and len(sentence) > 240:
        if label.endswith(":") and rest:
            # A scope prefix keeps its first clause, not the bare scope.
            sentence = label + " " + cut(first_sentence(rest), CLAUSE_END).rstrip(" .,:;") + "."
        else:
            # A short label keeps the clause that continues it: "**People Occlusion** — X occludes …".
            lead = re.sub(r"^(?:\((?:[^()]|\([^()]*\))*\)\s*)+", "", rest)
            joiner = " — " if lead[:1] in "—–" else " " if lead[:1].islower() else ""
            clause = cut(re.sub(r"\s+\((?:[^()]|\([^()]*\))*\)", "", first_sentence(lead.lstrip("—– "))),
                         CLAUSE_END).rstrip(" .,:;") if joiner else ""
            if len(label + joiner + clause) >= 240:
                clause = cut(clause, r", ")
            alone = [label.rstrip(" .,:;") + "."]
            sentence = label.rstrip(" .,:;") + (joiner + clause if len(clause.split()) > 3 and len(label + joiner + clause) < 240 else "") + "."
    if LEANS_ON_REFERENCE.search(mark_references(sentence)):
        return None
    detail = []  # a bare label takes the first clause of its detail
    bare = without_references(label).rstrip(" .,:;")
    if titled and rest and fragment(bare + ".") and len(bare) >= 12 and not BENCH.search(bare):
        lead = re.sub(r"^(?:\((?:[^()]|\([^()]*\))*\)\s*)+", "", rest)
        joiner = " — " if lead[:1] in "—–" else ": " if lead[:1] == ":" else " " if lead[:1].islower() else ". "
        clause = cut(first_sentence(lead.lstrip("—–:;, ")), CLAUSE_END).rstrip(" .,:;")
        # A parenthesis is dropped from the clause, but what it says is judged first.
        if not maintainer_detail(clause) and not BENCH.search(clause):
            clause = re.sub(r"\s+\((?:[^()]|\([^()]*\))*\)", "", clause)
            if len(bare + joiner + clause) >= 240:
                clause = cut(clause, r",\s")
            if len(clause.split()) > 3 and len(bare + joiner + clause) < 240:
                detail = [bare + joiner + clause + "."]
    marked, bare_label = False, None
    for candidate in [sentence] + alone + detail:
        candidate = public_wording(without_references(candidate).replace("**", ""))
        if maintainer_detail(candidate) or not balanced(candidate):
            marked = marked or maintainer_detail(candidate)
            continue
        # A bench aside goes after the sentence is judged, so cutting it never clears maintainer detail.
        candidate = without_asides(candidate)
        if BENCH.search(candidate) or LEANS_ON_PREVIOUS.search(candidate) or website(candidate):
            marked = True
            continue
        # Whether the note is a demo's or the website's is read before its design detail goes: a named look is a
        # design word, and once it is "a new look" a platform beside it would make the note look like the library's.
        shown = showcase(candidate)
        candidate = without_design(candidate)
        if shown and design(candidate):
            marked = True
            continue
        if fragment(candidate):
            bare_label = bare_label or candidate
            continue
        if INTERNAL_DETAIL.search(candidate) or COMMERCIAL.search(candidate) or UNPROVEN_BRANDS.search(candidate) or len(candidate) < 12:
            return None
        return candidate
    if bare_label and not marked and warn:
        warn(f'{version or "unreleased"}: "{bare_label}" publishes nothing; give the note a sentence that says what changed.')
    return None


def release_heading(heading):
    """Publish the version and release date from a changelog heading."""
    version = re.match(r"## (v?\d+\.\d+\.\d+(?:-[\w.]+)?)", heading)
    if not version:
        return without_references(heading)
    written_date = re.search(r"\d{4}-\d{2}-\d{2}", heading)
    date = RELEASE_DATES.get(version[1].lstrip("v"), written_date[0] if written_date else None)
    return f"## {version[1]}" + (f" — {date}" if date else "")


def published(section, warn=None):
    """Each note a release section publishes: its category, the category heading as written, the note
    as written and its highlight sentence."""
    category, heading, skipping, site = None, None, False, False
    version = re.match(r"## \[?v?(\d+\.\d+\.\d+(?:-[\w.]+)?)", section)
    version = version and version[1]
    for block in re.finditer(r"(?m)^(### [^\n]+)$|^(Investigation\b[^\n]*:)$|^- [^\n]*(?:\n(?:[ \t]+[^\n]*|(?=\n)))*", section):
        if block[2]:
            skipping = True  # "Investigation confirmed every code-side surface is healthy:" lists findings, not changes
            continue
        if block[1]:
            # "### Added — detail of one batch" keeps only its category.
            title = without_references(block[1])[4:].strip()
            name, detail = (re.split(r"\s+[—–]\s+", title, maxsplit=1) + [""])[:2]
            category, heading = "### " + name, block[1]
            # Tests, CI, tooling or sales sections are maintainer notes, not release highlights, and so is
            # a Dependabot alert's write-up ("Severity: moderate (CVSS 6.1).").
            skipping = bool(MAINTAINER_LABEL.match(name) or MAINTAINER_LABEL.match(detail) or COMMERCIAL.search(title)
                            or re.search(r"\bDependabot\b", block[1]))
            # A "### Website" section is about the website: only its notes on a tool a developer uses, the docs or
            # privacy publish.
            site = website(name + ":")
            continue
        # Under "### Website", what publishes is the highlight: it must itself name the tool, the docs or privacy.
        about = lambda text: TOOL.search(text) or DOCS.search(text) or privacy(text)
        sentence = None if skipping or (site and not about(block[0])) else highlight(block[0], version, warn)
        sentence = None if site and sentence and not about(sentence) else sentence
        if sentence:
            yield category, heading, block[0], without_category(sentence, category)


def breaking(section):
    """A release breaks something when a category it publishes, or a note it publishes, says so."""
    return any(BREAKING.search(heading or "") or BREAKING.search(note) for _, heading, note, _ in published(section))


def public_section(section, seen=None, warn=None):
    """Release headings keep version and date; each top-level bullet becomes one highlight sentence,
    and a category named twice in one release (### Fixed … ### Fixed — iOS) is listed once. A highlight
    already in `seen` (published by the same page) is not repeated."""
    seen = set() if seen is None else seen
    heading = release_heading(section.splitlines()[0])
    version = re.match(r"## (v?(\d+\.\d+\.\d+(?:-[\w.]+)?))\b", heading)
    if version and version[2] not in UNPUBLISHED and version[2] not in NO_RELEASE_NOTES:
        # The version number links to its GitHub release, which has notes for it.
        heading = f"## [{version[1]}]({GITHUB_RELEASES}/tag/v{version[2]})" + heading[len(version[0]):]
    lines, categories = [heading], {}
    if version and version[2] in UNPUBLISHED:
        lines.append(f"\n!!! note\n    {version[2]} was never published; its changes first shipped in {UNPUBLISHED[version[2]]}.")
    for category, _, _, sentence in published(section, warn):
        if sentence not in seen:
            seen.add(sentence)
            categories.setdefault(category and us_spelling(category), []).append("- " + sentence)
    for name, bullets in categories.items():
        if name:
            lines.append("\n" + name + "\n")
        lines.extend(bullets)
    if not categories:
        prose = [p for p in re.split(r"\n\s*\n", "\n".join(section.splitlines()[1:]).strip())
                 if p.strip() and not p.lstrip().startswith(("#", "-", "|", "```", "!!!"))]
        # "**Status:** stable. Activates …" is about the release, not a change: the sentence after it is.
        prose = [re.sub(r"^\*\*Status:?\*\*:?\s*[^.]*\.\s*", "", " ".join(p.split())).replace("**", "") for p in prose[:1]]
        sentence = first_sentence(prose[0]) if prose and prose[0] else ""
        if sentence and len(sentence.split()) <= 4 and len(prose[0]) > len(sentence):
            # "Critical bug fix release." says more with the sentence after it.
            sentence += " " + first_sentence(prose[0][len(sentence):])
        sentence = public_wording(without_references(sentence)) if sentence else ""
        public = (sentence and not maintainer_detail(sentence) and not COMMERCIAL.search(sentence)
                  and not INTERNAL_DETAIL.search(sentence))
        sentence = without_asides(sentence) if public else ""
        lines.append("\n" + (sentence if sentence and not BENCH.search(sentence) and not fragment(sentence)
                              else "Maintenance and stability updates."))
    return repository_links("\n".join(lines) + "\n")


def repository_links(text):
    """Relative links in CHANGELOG.md point into the repository on GitHub."""
    import posixpath

    def link(match):
        target = match[1]
        if target.startswith("#"):
            return f"]({SOURCE_NOTES}{target})"
        if re.match(r"(?:[a-z][\w+.-]*:|/)", target):
            return match[0]
        return f"](https://github.com/sceneview/sceneview/blob/main/{posixpath.normpath(target)})"

    return re.sub(r"\]\(([^ )]+)\)", link, text)


# A minor version whose release closed a platform says so first, with a link.
MINOR_NOTICES = {
    "4.68": "Last release for SwiftUI (iOS, macOS, visionOS), Flutter and React Native: "
            "they are [end of life](../end-of-life.md) at 4.68.0.",
}
# SceneViewDemo is the app name and occurs in the release history as a bundle or product name.
DEMO_CLASS = re.compile(r"\b(?!SceneViewDemo\b)[A-Z][A-Za-z0-9]+Demo\b")
HISTORICAL_DEMO_NAMES = "Demo class and file names refer to the sample code at the time of each release."


def front_matter(title, description):
    # The theme writes the description into content="…" unescaped, and into JSON-LD.
    if re.search(r'["<>&]', description):
        raise ValueError(f"description needs HTML escaping: {description}")
    quoted = lambda value: '"' + value.replace("\\", "\\\\").replace('"', '\\"') + '"'
    return f"---\ntitle: {quoted(title)}\ndescription: {quoted(description)}\n---\n\n"


def plain(markdown):
    return re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", markdown).replace("**", "").replace("`", "")


def brief(summary, limit=200):
    """A long index summary keeps its scope and first clause; it is never cut mid-sentence."""
    if len(summary) <= limit:
        return summary
    scope = re.match(r"(?:[^:]{1,40}: )?", summary)[0]
    clause = cut(summary[len(scope):], CLAUSE_END).rstrip(" .,")
    shorter = scope + clause + "."
    return shorter if len(shorter) < len(summary) and len(clause.split()) >= 3 else summary


# An old page is read on its own, by search engines and by AI assistants: it names the current version.
OLD_VERSION = ("**SceneView {minor} is an old version.** The current version is {{{{ sceneview_version }}}}: "
               "`io.github.sceneview:sceneview:{{{{ sceneview_version }}}}`, or `io.github.sceneview:arsceneview:{{{{ sceneview_version }}}}` for AR.\n\n")


def changelog_pages(source, warn=None):
    """Group the release history by minor version as public highlights; the full notes stay in CHANGELOG.md."""
    for heading, release in RELABELED.items():
        source = source.replace(heading, release)
    written = {}
    for match in re.finditer(r"^## (?:v)?(\d+)\.(\d+)(?:\.\d+)?[^\n]*\n([\s\S]*?)(?=^## |\Z)", source, re.M):
        written.setdefault(f"{match[1]}.{match[2]}", []).append(match[0])
    groups, options = {}, {}
    for minor, sections in written.items():
        # A page lists a highlight once: a note that a later patch repeats stays with the release that shipped it first.
        seen = set()
        groups[minor] = [public_section(section, seen, warn) for section in reversed(sections)][::-1]
        bullets = re.findall(r"^(?:### (.+)|- (.+))$", groups[minor][0], re.M)
        # The scope of a bullet is its category and what comes before its first colon, dash or parenthesis.
        scoped = list(zip(itertools.accumulate((c for c, _ in bullets), lambda prev, c: c or prev), (b for _, b in bullets)))
        library = [b for c, b in scoped
                   if b and not NOT_LIBRARY.search(c) and not NOT_LIBRARY.search(re.split(r":\s|\s[—–]\s|\s\(", b, maxsplit=1)[0][:80])]
        version = re.match(r"## \[?v?([\d.]+[^\]\s]*)", groups[minor][0])
        if minor in MINOR_NOTICES:
            options[minor] = [MINOR_NOTICES[minor].replace("](../", "](")]
        elif version and version[1] in UNPUBLISHED:
            options[minor] = [f"Never published; its changes first shipped in {UNPUBLISHED[version[1]]}."]
        elif minor in MINOR_SUMMARIES:
            options[minor] = [MINOR_SUMMARIES[minor]]
        elif library:
            options[minor] = [brief(plain(b)) for b in library]
        elif any(b for _, b in bullets):
            # Only demo, sample or website highlights: say so, then name one whose scope only says "demo app" or
            # "website" (dropped) or that has none. A narrower scope ("autopilot-demo: remove …") would read as a
            # library change; without an example, the line says so alone.
            examples = [DEMO_SCOPE.sub(lambda m: m[1].upper(), plain(b)) for _, b in scoped
                        if b and (DEMO_SCOPE.match(plain(b)) or not re.match(r"[^:]{1,40}:\s", plain(b)))]
            options[minor] = [DEMO_ONLY + " " + brief(example, 140) for example in examples if not example[:1].islower()] + [DEMO_ONLY]
        else:
            options[minor] = [FALLBACK_MINOR_SUMMARIES.get(minor, "Maintenance and stability updates.")]
    # Each index line says something of its own: a summary that an older line already gives goes to the
    # older release, which shipped it first, and the newer line takes its next highlight.
    used, chosen = set(), {}
    for minor in sorted(groups, key=lambda minor: tuple(int(n) for n in minor.split("."))):
        chosen[minor] = next((option for option in options[minor] if option not in used), options[minor][0])
        used.add(chosen[minor])
    intro = (f"[All versions](../changelog.md) · [GitHub Releases]({GITHUB_RELEASES})\n\n"
             "Highlights of each release. Where a release has notes on GitHub, its version number links to them.\n\n")
    current = max(groups, key=lambda minor: tuple(int(n) for n in minor.split(".")), default=None)
    entries, pages = [], {}
    for minor, sections in groups.items():
        latest = sections[0]
        date = re.search(r"\d{4}-\d{2}-\d{2}", latest.splitlines()[0])
        date = EXTERNAL_PATCHES[minor][0] if minor in EXTERNAL_PATCHES else date[0] if date else None
        summary = chosen[minor]
        version = re.match(r"## \[?v?([\d.]+[^\]\s]*)", latest)
        if any(breaking(section) for section in written[minor]):
            summary += " Includes breaking changes."
        if minor in EXTERNAL_PATCHES:
            # The group is dated by a later patch whose notes are elsewhere: the summary names its own release.
            summary = (f"{version[1]}: " if version else "") + f"{summary} {EXTERNAL_PATCHES[minor][1]}"
        described = f"SceneView {minor}.x release highlights" + (f" ({date})" if date else "") + ": " + plain(summary)
        if len(described) > 160 or re.search(r'["<>&]', described):
            described = f"SceneView {minor}.x release highlights" + (f" ({date})" if date else "") + "."
        pages[f"changelog/{minor}.md"] = (front_matter(f"SceneView {minor}.x release notes", described)
                                          + f"# SceneView {minor}.x\n\n" + ("" if minor == current else OLD_VERSION.format(minor=minor)) + intro
                                          + (f"!!! note\n    {MINOR_NOTICES[minor]}\n\n" if minor in MINOR_NOTICES else "")
                                          + (f"!!! note\n    {EXTERNAL_PATCHES[minor][1]}\n\n" if minor in EXTERNAL_PATCHES else "")
                                          + (f"{HISTORICAL_DEMO_NAMES}\n\n"
                                             if any(DEMO_CLASS.search(section) for section in sections) else "")
                                          + "\n".join(sections))
        entries.append((minor, f"- [SceneView {minor}.x](changelog/{minor}.md)" + (f" — {date}" if date else "") + f"\n\n    {summary}"))
    known = sorted(tuple(int(n) for n in minor.split(".")) for minor in groups)
    for minor, (date, url, summary) in EXTERNAL_RELEASES.items():
        if minor not in groups and known and known[0] < tuple(int(n) for n in minor.split(".")) < known[-1]:
            entries.append((minor, f"- [SceneView {minor}.x]({url}) — {date}\n\n    {summary} Release notes on GitHub."))
    entries.sort(key=lambda entry: tuple(int(n) for n in entry[0].split(".")), reverse=True)
    newest, oldest = entries[0][0], entries[-1][0]
    pages["changelog.md"] = (front_matter("Changelog", f"SceneView release highlights by minor version, from {oldest} to {newest}.")
                             + "# Changelog\n\nRelease highlights, grouped by minor version. Dates and summaries describe the latest "
                             "patch in each group. On each page, a version number links to its notes on "
                             f"[GitHub Releases]({GITHUB_RELEASES}) where the release has them.\n\n"
                             + "\n\n".join(text for _, text in entries) + "\n")
    return pages


def report(message):
    """A bare label is reported on stderr, not fatal: the build goes on and the note stays off the page."""
    print(f"changelog pages: {message}", file=sys.stderr)


def on_files(files, config, **kwargs):
    from mkdocs.structure.files import File
    root = Path(__file__).resolve().parents[2]
    source = (root / "CHANGELOG.md").read_text(encoding="utf-8")
    for name, content in changelog_pages(source, report).items():
        existing = files.get_file_from_path(name)
        if existing:
            files.remove(existing)
        files.append(File.generated(config, name, content=content))
    return files


def on_nav(nav, config, files, **kwargs):
    changelog = files.get_file_from_path("changelog.md").page
    for file in files.documentation_pages():
        if re.fullmatch(r"changelog/\d+\.\d+\.md", file.src_uri):
            # MkDocs propagates the current page's active state up its parent chain.
            file.page.parent = changelog
    return nav


def label_table(content):
    """Attach each column heading; every table of two or more columns stacks on narrow screens."""
    from html import escape, unescape
    heads = re.findall(r"<th\b[^>]*>(.*?)</th>", content, re.S)
    # Long identifiers may break after API punctuation, never inside a word, and never after the
    # leading dot of a file extension (.reality, .usd).
    content = re.sub(r"(<code>)(.*?)(</code>)",
                     lambda code: code[1] + "".join(
                         part if part.startswith("<") else re.sub(r"(?<=[\w)\]\"'])([.(:=,/])", r"\1<wbr>", part)
                         for part in re.split(r"(<[^>]+>)", code[2])) + code[3],
                     content, flags=re.S)
    if len(heads) < 2:
        return content
    labels = [escape(unescape(re.sub(r"<[^>]+>", "", h)).strip(), quote=True) for h in heads]
    if re.search(r'<table[^>]* class="', content):
        content = re.sub(r'(<table[^>]* class=")', r'\1stacked-table ', content, count=1)
    else:
        content = content.replace("<table", '<table class="stacked-table"', 1)
    def row(match):
        column = iter(labels)
        return re.sub(r"<(td|th)(\s[^>]*)?>", lambda cell: '<' + cell[1] + (cell[2] or '') + ' data-label="' + next(column, '') + '">', match[0])
    return re.sub(r"<tr\b[^>]*>.*?</tr>", row, content, flags=re.S)


def on_page_content(html, page, config, **kwargs):
    return re.sub(r"<table\b[^>]*>.*?</table>", lambda m: label_table(m[0]), html, flags=re.S)
