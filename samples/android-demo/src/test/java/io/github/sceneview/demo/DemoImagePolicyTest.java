package io.github.sceneview.demo;

import org.junit.Test;
import org.junit.runner.JUnitCore;
import org.junit.runner.Result;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.Assert.*;

/** Source-level JVM guard: no Android runtime or renderer is required. */
public class DemoImagePolicyTest {
    private static final Path MODULE = Files.isDirectory(Path.of("src/main"))
        ? Path.of("") : Path.of("samples/android-demo");
    private static final Path MAIN = MODULE.resolve("src/main");
    private static final Path PACKAGE = MAIN.resolve("java/io/github/sceneview/demo");
    private static final Pattern ENTRY = Pattern.compile(
        "\"([a-z0-9-]+)\"\\s+to\\s+Preview\\.(Image|Missing)\\(([^\\n]+)\\)");
    private static final Pattern DEMO_IMAGE = Pattern.compile(
        "(?:R\\.drawable\\.|@drawable/)(?:preview_|demo_image_|model_thumb_|news_place_)[a-z0-9_]+");

    @Test public void everyRegistryDemoHasAnExplicitImageOrMissingEntry() throws IOException {
        // GeneratedDemos.all (DemoRegistry's ALL_DEMOS) collates every *Fragment.kt.
        Set<String> registry = new HashSet<>();
        try (Stream<Path> files = Files.list(PACKAGE.resolve("fragments"))) {
            for (Path file : files.filter(p -> p.toString().endsWith("Fragment.kt")).toList()) {
                var id = Pattern.compile("\\bid\\s*=\\s*\"([^\"]+)\"").matcher(Files.readString(file));
                if (id.find()) assertTrue("Duplicate registry id: " + id.group(1), registry.add(id.group(1)));
            }
        }
        assertFalse("The registry scan must find actual demos", registry.isEmpty());
        Set<String> entries = new HashSet<>();
        var entry = ENTRY.matcher(Files.readString(PACKAGE.resolve("DemoPreviews.kt")));
        while (entry.find()) {
            assertTrue("Duplicate image entry: " + entry.group(1), entries.add(entry.group(1)));
            if (entry.group(2).equals("Missing")) {
                assertTrue("Missing image needs capture instructions: " + entry.group(1),
                    entry.group(3).matches("\"[^\"]{20,}\""));
            }
        }
        assertEquals("Every registered demo needs an image or explicit Missing entry", registry, entries);
    }

    // Generic app identity, the home-only live stage and related-app links are not demos.
    private static final Set<String> NON_DEMO_ART = Set.of("ic_sceneview_mark", "ic_notification",
        "ic_sceneview_hero", "home_scene_poster_light", "home_scene_poster_dark",
        "about_app_ar_model_viewer", "about_app_will_it_fit");

    @Test public void demoImagesAreReferencedOnlyInTheCanonicalTable() throws IOException {
        List<String> bypasses = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(Files::isRegularFile).filter(p ->
                p.toString().endsWith(".kt") || p.toString().endsWith(".java") ||
                    p.toString().endsWith(".xml")).toList()) {
                // The model picker has its own model-id -> poster dictionary. It depicts
                // individual models, not demos; discovery surfaces must use DemoPreviews.
                if (file.equals(PACKAGE.resolve("DemoPreviews.kt")) ||
                    file.equals(PACKAGE.resolve("ui/viewer/ModelThumbnails.kt"))) continue;
                String source = Files.readString(file);
                boolean discovery = file.startsWith(PACKAGE.resolve("ui/home")) ||
                    file.startsWith(PACKAGE.resolve("whatsnew")) ||
                    source.contains("DemoEntry") || source.contains("ALL_DEMOS") ||
                    file.equals(PACKAGE.resolve("telemetry/DemoPushNotifier.kt"));
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    var match = DEMO_IMAGE.matcher(lines.get(i));
                    if (match.find()) bypasses.add(file + ":" + (i + 1) + ": " + match.group());
                    if (discovery) {
                        var art = Pattern.compile("(?:R\\.drawable\\.|@drawable/)([a-z0-9_]+)").matcher(lines.get(i));
                        while (art.find()) if (!NON_DEMO_ART.contains(art.group(1))) {
                            bypasses.add(file + ":" + (i + 1) + ": direct discovery artwork " + art.group(1));
                        }
                    }
                }
            }
        }
        assertTrue("Read demo images through DemoPreviews: " + bypasses, bypasses.isEmpty());
    }

    @Test public void canonicalImagesExistAndThemeVariantsKeepTheSameSubject() throws IOException {
        String table = Files.readString(PACKAGE.resolve("DemoPreviews.kt"));
        assertTrue("Theme selection belongs in the shared lookup",
            table.contains("fun resourceFor(id: String, dark: Boolean = false): Int?"));
        var entry = ENTRY.matcher(table);
        while (entry.find()) {
            if (!entry.group(2).equals("Image")) continue;
            var variants = Pattern.compile("R\\.drawable\\.([a-z0-9_]+)").matcher(entry.group(3));
            String first = null;
            while (variants.find()) {
                String subject = variants.group(1).replaceFirst("_(light|dark)$", "");
                if (first == null) first = subject;
                else assertEquals("Theme variants must show one subject: " + entry.group(1), first, subject);
            }
        }
        var resource = Pattern.compile("R\\.drawable\\.([a-z0-9_]+)").matcher(table);
        while (resource.find()) {
            String name = resource.group(1);
            try (Stream<Path> files = Files.walk(MAIN.resolve("res"))) {
                assertTrue("Missing canonical drawable: " + name, files.anyMatch(p ->
                    p.getFileName().toString().matches(Pattern.quote(name) + "\\.(webp|png|jpg|xml)")));
            }
        }
    }

    @Test public void setACardsUseCapturedPairsAndKeepBlockedSessionsMissing() throws IOException {
        String table = Files.readString(PACKAGE.resolve("DemoPreviews.kt"));
        for (String id : List.of("model-viewer", "lighting", "camera-gestures", "camera-path",
            "model-thumbnails", "animation-physics", "contact-shadow-preview",
            "ar-placement", "ar-surfaces")) {
            String resource = "preview_" + id.replace('-', '_');
            assertTrue("Use both supplied scene captures for " + id, table.contains(
                "\"" + id + "\" to Preview.Image(R.drawable." + resource + "_light, R.drawable." + resource + "_dark)"));
        }
        // These sessions cannot be replayed on the bench: their cards are generated
        // pictures (2026-12-12), and DEMO_IMAGES.md must say so rather than pass them off as captures.
        String inventory = Files.readString(MODULE.resolve("DEMO_IMAGES.md"));
        for (String id : List.of("ar-cloud-anchor", "ar-geospatial-anchors", "ar-image-stabilization")) {
            assertTrue("A blocked session's card must be declared as generated: " + id,
                inventory.contains("| `" + id + "` | generated "));
        }
    }

    @Test public void captureInventoryMatchesTheCanonicalTable() throws IOException {
        String inventory = Files.readString(MODULE.resolve("DEMO_IMAGES.md"));
        Set<String> missing = new HashSet<>();
        int images = 0;
        var entry = ENTRY.matcher(Files.readString(PACKAGE.resolve("DemoPreviews.kt")));
        while (entry.find()) {
            if (entry.group(2).equals("Missing")) missing.add(entry.group(1));
            else images++;
        }
        String missingLabel = missing.size() == 1 ? "entry" : "entries";
        assertTrue("The current inventory count must match the catalogue", inventory.contains(
            (images + missing.size()) + " demos: " + images + " images and " + missing.size() +
                " explicit missing " + missingLabel));
        String handoff = inventory.substring(inventory.indexOf("## Missing images — real-phone capture handoff"));
        handoff = handoff.substring(0, handoff.indexOf("\n## "));
        Set<String> outstanding = new HashSet<>();
        var row = Pattern.compile("(?m)^\\| `([a-z0-9-]+)` \\|").matcher(handoff);
        while (row.find()) assertTrue("Duplicate outstanding capture", outstanding.add(row.group(1)));
        assertEquals("Only missing cards belong in the capture handoff", missing, outstanding);
    }

    @Test public void discoverySurfacesHaveNoBespokeArtworkOrDemoIconFallback() throws IOException {
        for (String file : List.of("ui/home/HomeListRow.kt", "ui/home/DemoMediaCard.kt",
            "whatsnew/WhatsNewFeatureCard.kt")) {
            String source = Files.readString(PACKAGE.resolve(file));
            assertFalse(file + " must not replace missing captures with demo icons", source.contains("demo.icon"));
            assertFalse(file + " must not override the shared poster", source.contains("heroArt"));
            assertFalse(file + " must not stage unrelated products", source.contains("NEWS_IN_PLACE"));
        }
    }

    @Test public void missingEntriesHaveNoReservedMediaOnDiscoverySurfaces() throws IOException {
        String rows = Files.readString(PACKAGE.resolve("ui/home/HomeListRow.kt"));
        assertTrue("Missing rows and banners must have nullable media",
            rows.contains("media: (@Composable (Modifier) -> Unit)?"));
        assertTrue("Missing rows cannot keep a leading spacer",
            rows.contains("if (media != null) Spacer"));
        assertTrue("Missing banners cannot keep their aspect-ratio box",
            rows.contains("if (media != null) media("));
        assertFalse("A neutral box is still an empty media slot", rows.contains("media = { Box"));
        String grid = Files.readString(PACKAGE.resolve("ui/home/DemoMediaCard.kt"));
        assertTrue("Grid cards need a text-only branch before media layout",
            grid.contains("if (preview == null) {") && grid.contains("} else Box("));
        String news = Files.readString(PACKAGE.resolve("whatsnew/WhatsNewFeatureCard.kt"));
        assertTrue("News must omit the entire media node for Missing", news.contains("if (preview != null) {"));
        String home = Files.readString(PACKAGE.resolve("ui/home/HomeScreen.kt"));
        assertFalse("Samples must not mount the removed carousel", home.contains("HomeFeaturedPager("));
        assertFalse("Samples must not create another live scene", home.contains("HomeHeroStage("));
    }

    @Test public void homeMountsTheViewerUnderSamplesAndPersistentTabs() throws IOException {
        String root = Files.readString(PACKAGE.resolve("ui/RootScreen.kt"));
        String home = Files.readString(PACKAGE.resolve("ui/home/HomeScene.kt"));
        assertTrue(root.contains("HomeScene("));
        assertTrue(home.contains("ModelViewerDemo(onBack = {}, homeState = state, onSamples = onSamples, homeLifecycle = lifecycle)"));
        assertTrue(root.contains("onSamples = openSamples"));
        assertTrue(root.indexOf("NavigationBar(") < root.indexOf("rootTransition.AnimatedContent"));
        assertFalse(Files.readString(PACKAGE.resolve("MainActivity.kt")).contains("ProvideHomeHeroEngine"));
    }

    @Test public void fullFramePosterWaitsForTheTexturedModelWithoutATimeout() throws IOException {
        String viewer = Files.readString(PACKAGE.resolve("demos/ModelViewerDemo.kt"));
        String home = Files.readString(PACKAGE.resolve("ui/home/HomeScene.kt"));
        String poster = home.substring(home.indexOf("internal fun HomeScenePoster"));
        assertTrue(viewer.contains("rememberFirstFrameState(engine)"));
        assertTrue(viewer.contains("if (firstModelFrame.value && stagePresented) homeStagePresented.value = true"));
        assertTrue(viewer.contains("presented = homeStagePresented.value"));
        assertTrue(viewer.contains("firstFrameRendered = firstModelFrame.takeIf { homeState == null }"));
        assertTrue(poster.contains("ContentScale.Crop"));
        assertTrue(poster.contains("Alignment.Center"));
        assertTrue(poster.contains("home_scene_poster_dark else R.drawable.home_scene_poster_light"));
        assertFalse(poster.contains("timedOut"));
        assertFalse(poster.contains("delay("));
    }

    @Test public void homeArActionHasALabelAndCatalogueKeepsItsCompactButton() throws IOException {
        String viewer = Files.readString(PACKAGE.resolve("demos/ModelViewerDemo.kt"));
        String home = Files.readString(PACKAGE.resolve("ui/home/HomeScene.kt"));
        String scaffold = Files.readString(PACKAGE.resolve("DemoScaffold.kt"));
        assertTrue(viewer.contains("inlineLabel = homeState != null"));
        assertTrue(home.contains("inlineLabel = true"));
        assertTrue(viewer.contains("stringResource(R.string.scan_result_view_ar)"));
        assertTrue(home.contains("stringResource(R.string.scan_result_view_ar)"));
        assertTrue(scaffold.contains("val inlineLabel: Boolean = false"));
        String labelled = scaffold.substring(scaffold.indexOf("if (accent.inlineLabel)"));
        labelled = labelled.substring(0, labelled.indexOf("} else {"));
        assertTrue(labelled.contains("Text(accent.label"));
        assertTrue(labelled.contains("contentDescription = accent.label"));
        assertTrue(labelled.contains(".heightIn(min = SceneViewTokens.Layout.touchTarget)"));
        assertTrue(labelled.contains(".widthIn(min = SceneViewTokens.Layout.touchTarget)"));
    }

    @Test public void surpriseIsOnlyInTheCatalogueViewerAndHomeHintIsPlainText() throws IOException {
        String viewer = Files.readString(PACKAGE.resolve("demos/ModelViewerDemo.kt"));
        String home = Files.readString(PACKAGE.resolve("ui/home/HomeScene.kt"));
        String surprise = viewer.substring(viewer.indexOf("if (homeState == null) {\n                GlassActionPill("));
        surprise = surprise.substring(0, surprise.indexOf("AnimatedVisibility("));
        assertTrue(surprise.contains("R.string.demo_model_viewer_surprise"));
        assertTrue(surprise.contains("rollSurprise()"));
        assertFalse(home.contains("demo_model_viewer_surprise"));
        String hint = viewer.substring(viewer.indexOf("AnimatedVisibility(visible = !gestureSeen"));
        hint = hint.substring(0, hint.indexOf("// #3585"));
        assertTrue(hint.contains("home_scene_gesture_hint"));
        assertFalse(hint.contains("GlassPill"));
        assertFalse(home.contains("GlassPill"));
    }

    @Test public void posterAndNativeViewShareMeasuredBoundsBelowTheTabs() throws IOException {
        String viewer = Files.readString(PACKAGE.resolve("demos/ModelViewerDemo.kt"));
        String viewport = viewer.substring(viewer.indexOf("// Both layers use this exact viewport"));
        viewport = viewport.substring(0, viewport.indexOf("// After the scene:"));
        assertTrue(viewport.contains("propagateMinConstraints = true"));
        assertTrue(viewport.contains("SceneView(\n                    modifier = Modifier.matchParentSize()"));
        String poster = viewport.substring(viewport.indexOf("HomeScenePoster("));
        assertTrue(poster.contains("modifier = Modifier.matchParentSize()"));
        assertTrue(viewport.contains("HomeSceneViewport"));
        assertTrue(viewport.contains("coordinates.size.width"));
        assertTrue(viewport.contains("coordinates.size.height"));
        String root = Files.readString(PACKAGE.resolve("ui/RootScreen.kt"));
        assertTrue("The shared viewport must read the tabs and rail height during measure",
            root.contains(".padding(padding - PaddingValues(top = statusBand))"));
    }

    /** Optional source-file launch for this guard alone when Gradle cannot run. */
    public static void main(String[] args) {
        Result result = JUnitCore.runClasses(DemoImagePolicyTest.class);
        result.getFailures().forEach(System.err::println);
        System.out.println("DemoImagePolicyTest: " + result.getRunCount() + " tests, " +
            result.getFailureCount() + " failures");
        if (!result.wasSuccessful()) System.exit(1);
    }
}
