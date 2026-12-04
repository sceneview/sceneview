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
        "ic_sceneview_hero", "home_hero_still", "about_app_ar_model_viewer", "about_app_will_it_fit");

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

    @Test public void canonicalImagesExistAndDoNotVaryByTheme() throws IOException {
        String table = Files.readString(PACKAGE.resolve("DemoPreviews.kt"));
        assertFalse("One image per demo, including across themes", table.contains("PreviewPair"));
        assertTrue("Image lookup must have no theme or surface override",
            table.contains("fun resourceFor(id: String): Int?"));
        var resource = Pattern.compile("R\\.drawable\\.([a-z0-9_]+)").matcher(table);
        while (resource.find()) {
            String name = resource.group(1);
            try (Stream<Path> files = Files.walk(MAIN.resolve("res"))) {
                assertTrue("Missing canonical drawable: " + name, files.anyMatch(p ->
                    p.getFileName().toString().matches(Pattern.quote(name) + "\\.(webp|png|jpg|xml)")));
            }
        }
    }

    @Test public void discoverySurfacesHaveNoBespokeArtworkOrDemoIconFallback() throws IOException {
        for (String file : List.of("ui/home/HomeListRow.kt", "ui/home/DemoMediaCard.kt",
            "ui/home/HomeFeatured.kt", "whatsnew/WhatsNewFeatureCard.kt")) {
            String source = Files.readString(PACKAGE.resolve(file));
            assertFalse(file + " must not replace missing captures with demo icons", source.contains("demo.icon"));
            assertFalse(file + " must not override the shared poster", source.contains("heroArt"));
            assertFalse(file + " must not stage unrelated products", source.contains("NEWS_IN_PLACE"));
        }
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
