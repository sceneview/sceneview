package io.github.sceneview.demo

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.text.font.FontFamily
import io.github.sceneview.demo.theme.DesignTokens
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.SceneViewTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Screens select theme styles; only numeric readouts may opt into platform monospace. */
class TypographyCoherenceTest {
    private val sourceRoot = listOf(File("src/main"), File("samples/android-demo/src/main"))
        .first { it.isDirectory }

    private val packagePath = "java/io/github/sceneview/demo/"

    // Platform monospace keeps changing numbers aligned without introducing a downloaded face.
    private val monospaceReadouts = mapOf(
        "${packagePath}demos/AskInArDemo.kt" to "Remaining quota countdown.",
        "${packagePath}demos/ArDebugView.kt" to "Diagnostic log timestamps.",
        "${packagePath}demos/FeelDemo.kt" to "Pressure and displacement measurements.",
        "${packagePath}demos/DebugOverlayDemo.kt" to "FPS, frame time, node and triangle counts.",
        "${packagePath}demos/ARSceneSemanticsDemo.kt" to "Semantic coverage percentages.",
    )

    // TextNode paints text into scene textures in pixels, rather than Compose text in sp.
    // Exceptions name the exact assignment: adding a UI override in these files still fails.
    private val sceneTextureExceptions = mapOf(
        "${packagePath}demos/ARMeasureDemo.kt" to mapOf(
            "fontSize = LABEL_FONT_SIZE" to "Legacy world-space measurement label texture.",
        ),
        "${packagePath}demos/ARPlaneNodeDemo.kt" to mapOf(
            "fontSize = badgeFontSize" to "World-space surface badge texture sized in bitmap pixels.",
        ),
        "${packagePath}demos/SpatialAnswerDemo.kt" to mapOf(
            "fontSize = labelFontSize" to "World-space dimension label texture sized to fit longer readings.",
        ),
        "${packagePath}demos/LinesPathsDemo.kt" to mapOf(
            "fontSize = curveFontSize" to "Bitmap-fitted pixel size inside TextNode's 512x128 curve badge.",
            "fontSize = elevationFontSize" to "Bitmap-fitted pixel size inside TextNode's elevation pill.",
            "fontSize = groundFontSize" to "Bitmap-fitted pixel size inside TextNode's ground-track stencil.",
        ),
        "${packagePath}demos/TwoDInThreeDDemo.kt" to mapOf(
            "fontSize = MaterialTheme.typography.headlineLarge.fontSize.value" to
                "Theme-derived resolution for the TextNode caption texture.",
            "fontSize = fontSize" to "Pass that texture resolution to TextNode.",
        ),
    )

    // Orbital's reticle is drawn into a Canvas, independently of Compose Text layout.
    // SupportSheet's 10 sp is an auto-size floor for long local prices at large font scale,
    // never a style: the price starts at `figure` and only shrinks when it cannot fit.
    private val canvasUnitExceptions = mapOf(
        "${packagePath}demos/OrbitalARDemo.kt" to setOf("14.sp"),
        "${packagePath}support/SupportSheet.kt" to setOf("10.sp"),
    )

    @Test
    fun `filled buttons use the theme label without local typography overrides`() {
        val violations = sourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                filledButtonViolations(file.readText()).map { violation ->
                    "${file.relativeTo(sourceRoot)}: $violation"
                }
            }.toList()
        assertEquals("Let Button supply labelLarge:\n${violations.joinToString("\n")}", emptyList<String>(), violations)
    }

    @Test
    fun `button audit handles nested callbacks and ignores quoted or commented code`() {
        val source = """
            // Button(onClick = {}) { Text("Example", style = Type.body) }
            Button(onClick = { if (ready) { send() } }) {
                Text("Send {example}", style = MaterialTheme.typography.titleMedium)
            }
            FilledTonalButton(onClick = {}) { Text("Open", fontWeight = FontWeight.Bold) }
            Button(onClick = {}) { Text("Default") }
            Button(onClick = {}) { Text("Label", style = SceneViewTokens.Type.label) }
            OutlinedButton(onClick = {}) { Text("Other action", style = Type.body) }
        """.trimIndent()
        assertEquals(2, filledButtonViolations(source).size)
    }

    // Balance delimiters instead of stopping at the first closing callback brace.
    // Comments and quoted strings are single tokens, so braces in copy cannot hide a label.
    private fun filledButtonViolations(source: String): List<String> {
        val tokens = kotlinTokens.findAll(source).toList()
        fun endOf(start: Int, open: String, close: String): Int {
            var depth = 1
            var index = start + 1
            while (index < tokens.size && depth > 0) {
                when (tokens[index].value) {
                    open -> depth++
                    close -> depth--
                }
                index++
            }
            return index
        }
        val violations = mutableListOf<String>()
        for (index in tokens.indices) {
            if (tokens[index].value !in setOf("Button", "FilledTonalButton")) continue
            if (tokens.getOrNull(index + 1)?.value != "(") continue
            val content = endOf(index + 1, "(", ")")
            if (tokens.getOrNull(content)?.value != "{") continue
            val end = endOf(content, "{", "}")
            for (text in content + 1 until end - 1) {
                if (tokens[text].value != "Text" || tokens.getOrNull(text + 1)?.value != "(") continue
                val textEnd = endOf(text + 1, "(", ")")
                val arguments = source.substring(tokens[text + 1].range.last + 1, tokens[textEnd - 1].range.first)
                for (assignment in labelOverrides.findAll(arguments)) {
                    val property = assignment.groupValues[1]
                    val value = assignment.groupValues[2].trim()
                    if (property == "style" && value in setOf(
                            "MaterialTheme.typography.labelLarge", "SceneViewTokens.Type.label", "Type.label",
                        )) continue
                    val line = source.take(tokens[text].range.first).count { it == '\n' } + 1
                    violations += "line $line: $property = $value"
                }
            }
        }
        return violations
    }

    @Test
    fun `screens cannot introduce their own face size or tracking`() {
        val seen = mutableSetOf<Pair<String, String>>()
        val seenMonospace = mutableSetOf<String>()
        val seenCanvasUnits = mutableSetOf<Pair<String, String>>()
        val violations = mutableListOf<String>()
        val sources = sourceRoot.walkTopDown()
            .onEnter { it != File(sourceRoot, "${packagePath}theme") }
            .filter { it.isFile && it.extension in setOf("kt", "kts", "java", "xml") }
            .toList()
        assertTrue("The typography audit must scan the app sources", sources.isNotEmpty())
        for (file in sources) {
            val path = file.relativeTo(sourceRoot).invariantSeparatorsPath
            val source = file.readText()
            for (match in assignments.findAll(source)) {
                val property = match.groupValues[1]
                val value = match.groupValues[2].trimEnd(',', ')', ';')
                if (property == "fontFamily" && value == "FontFamily.Monospace" && path in monospaceReadouts) {
                    seenMonospace += path
                    continue
                }
                val assignment = "$property = $value"
                if (sceneTextureExceptions[path]?.containsKey(assignment) == true) {
                    seen += path to assignment
                } else {
                    val line = source.take(match.range.first).count { it == '\n' } + 1
                    violations += "$path:$line: $assignment"
                }
            }
            for (match in googleFont.findAll(source)) {
                val line = source.take(match.range.first).count { it == '\n' } + 1
                violations += "$path:$line: downloadable font"
            }
            // Also cover minFontSize/maxFontSize and lineHeight literals that the four
            // forbidden properties alone would miss.
            for (match in textUnits.findAll(source)) {
                if (match.value in canvasUnitExceptions[path].orEmpty()) {
                    seenCanvasUnits += path to match.value
                } else {
                    val line = source.take(match.range.first).count { it == '\n' } + 1
                    violations += "$path:$line: local text unit ${match.value}"
                }
            }
        }
        assertEquals("Use a theme style instead:\n${violations.joinToString("\n")}", emptyList<String>(), violations)
        val expected = sceneTextureExceptions.flatMap { (path, entries) -> entries.keys.map { path to it } }.toSet()
        assertEquals("Remove stale texture exceptions when their call sites disappear", expected, seen)
        assertEquals("Remove stale numeric readout exceptions", monospaceReadouts.keys, seenMonospace)
        val expectedUnits = canvasUnitExceptions.flatMap { (path, units) -> units.map { path to it } }.toSet()
        assertEquals("Remove stale Canvas unit exceptions", expectedUnits, seenCanvasUnits)
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun `every Material slot and legacy token uses the generated scale`() {
        val type = SceneViewTokens.Type
        assertEquals(DesignTokens.Type.display, type.display)
        assertEquals(DesignTokens.Type.title, type.title)
        assertEquals(DesignTokens.Type.headline, type.card)
        assertEquals(DesignTokens.Type.body, type.body)
        assertEquals(DesignTokens.Type.label, type.label)
        assertEquals(DesignTokens.Type.caption, type.caption)
        assertEquals(DesignTokens.Type.micro, type.micro)
        assertEquals(DesignTokens.Type.figure, type.figure)

        val typography = SceneViewTypography
        val slots = listOf(
            typography.displayLarge to type.display,
            typography.displayMedium to type.display,
            typography.displaySmall to type.display,
            typography.headlineLarge to type.title,
            typography.headlineMedium to type.title,
            typography.headlineSmall to type.title,
            typography.titleLarge to type.title,
            typography.titleMedium to type.card,
            typography.titleSmall to type.card,
            typography.bodyLarge to type.body,
            typography.bodyMedium to type.body,
            typography.bodySmall to type.caption,
            typography.labelLarge to type.label,
            typography.labelMedium to type.caption,
            typography.labelSmall to type.micro,
            typography.displayLargeEmphasized to type.display,
            typography.displayMediumEmphasized to type.display,
            typography.displaySmallEmphasized to type.display,
            typography.headlineLargeEmphasized to type.title,
            typography.headlineMediumEmphasized to type.title,
            typography.headlineSmallEmphasized to type.title,
            typography.titleLargeEmphasized to type.title,
            typography.titleMediumEmphasized to type.card,
            typography.titleSmallEmphasized to type.card,
            typography.bodyLargeEmphasized to type.body,
            typography.bodyMediumEmphasized to type.body,
            typography.bodySmallEmphasized to type.caption,
            typography.labelLargeEmphasized to type.label,
            typography.labelMediumEmphasized to type.caption,
            typography.labelSmallEmphasized to type.micro,
        )
        for ((actual, token) in slots) {
            assertEquals(token.copy(fontFamily = FontFamily.Default), actual)
        }
    }

    private companion object {
        val kotlinTokens = Regex("""//[^\n]*|/\*[\s\S]*?\*/|"{3}[\s\S]*?"{3}|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[A-Za-z_][A-Za-z_0-9]*|[(){}]""")
        val labelOverrides = Regex("""\b(style|fontWeight|fontSize|fontFamily|letterSpacing)\s*=\s*([^,\n]+)""")
        val assignments = Regex("""\b(fontSize|fontFamily|letterSpacing)\s*=\s*(\S+)""")
        val googleFont = Regex("""\bGoogleFont\s*\(""")
        val textUnits = Regex("""\b\d+(?:\.\d+)?\.(?:sp|em)\b""")
    }
}
