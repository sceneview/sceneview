@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.BuildConfig
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoModalBottomSheet
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.SignatureDot
import io.github.sceneview.demo.theme.withAtelierMono
import io.github.sceneview.haptic.rememberHapticFeedback
import kotlinx.coroutines.delay

/**
 * In-app Jetpack Compose recipe sheet: shows the concise CI-compiled snippet, its Gradle
 * dependency, and the AI coding prompt so a developer can copy working SceneView 4.x code
 * in one tap right from a live demo.
 */
@Composable
internal fun DemoCodeSheet(
    demo: DemoEntry,
    onDismiss: () -> Unit,
) {
    val recipe = DemoRecipes.forDemo(demo) ?: return
    val recipeUrl = demo.recipeUrl ?: return
    val sourceUrl = demo.sourceUrl
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val dependency = remember(recipe) { recipe.dependencyBlock(BuildConfig.VERSION_NAME) }
    val lineCount = remember(recipe.kotlinCode) { recipe.kotlinCode.count { it == '\n' } + 1 }
    // The imports fold away so that the sheet opens on the scene. They are always copied.
    val importCount = remember(recipe.kotlinCode) { leadingImports(recipe.kotlinCode).count }
    var importsShown by rememberSaveable(recipe.slug) { mutableStateOf(false) }
    val highlighted = remember(recipe.kotlinCode, isDark, importsShown) {
        val code = recipe.kotlinCode
        highlightKotlin(if (importsShown) code else code.drop(leadingImports(code).length), isDark = isDark)
    }

    var copiedTarget by remember { mutableStateOf<CopiedTarget?>(null) }
    LaunchedEffect(copiedTarget) {
        if (copiedTarget != null) {
            delay(COPY_CONFIRM_MILLIS)
            copiedTarget = null
        }
    }
    val copy: (CopiedTarget, String) -> Unit = { target, value ->
        copyToClipboard(context, value)
        haptic.selection()
        copiedTarget = target
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    DemoModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        coversStatusBar = true,
        modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SceneViewTokens.Space.md)
                .padding(bottom = SceneViewTokens.Space.lg)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
        ) {
            // Header: badge, title, close button.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                    ) {
                        SignatureDot(size = 7)
                        Text(
                            text = stringResource(
                                if (recipe.artifact == "arsceneview") {
                                    R.string.demo_code_badge_ar
                                } else {
                                    R.string.demo_code_badge_3d
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(demo.titleRes),
                        style = SceneViewTokens.Type.title,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_CLOSE),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.demo_code_close_cd),
                    )
                }
            }

            // Gradle dependency row with one-tap copy.
            Surface(
                shape = RoundedCornerShape(SceneViewTokens.Radius.md),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SceneViewTokens.Space.md,
                            end = SceneViewTokens.Space.xs,
                            top = SceneViewTokens.Space.xs,
                            bottom = SceneViewTokens.Space.xs,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.demo_code_dependency_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            // Read whole, on two lines if it must. The breaks after a parenthesis or a
                            // colon are for the screen: what is copied has none.
                            text = dependency.replace("(", "(\u200B").replace(":", ":\u200B"),
                            style = MaterialTheme.typography.bodySmall.withAtelierMono(),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_DEPENDENCY),
                        )
                    }
                    IconButton(
                        onClick = { copy(CopiedTarget.Dependency, dependency) },
                        modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_COPY_DEPENDENCY),
                    ) {
                        Icon(
                            imageVector = if (copiedTarget == CopiedTarget.Dependency) {
                                Icons.Filled.Check
                            } else {
                                Icons.Outlined.ContentCopy
                            },
                            contentDescription = stringResource(R.string.demo_code_copy_dependency_cd),
                            tint = if (copiedTarget == CopiedTarget.Dependency) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Syntax-highlighted Kotlin snippet card.
            val codeBg = if (isDark) Color(0xFF0D1119) else Color(0xFFFBFCFD)
            Surface(
                shape = RoundedCornerShape(SceneViewTokens.Radius.lg),
                color = codeBg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(
                                start = SceneViewTokens.Space.md,
                                end = SceneViewTokens.Space.sm,
                                top = SceneViewTokens.Space.xs,
                                bottom = SceneViewTokens.Space.xs,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.demo_code_lines_count, lineCount),
                            style = MaterialTheme.typography.labelMedium.withAtelierMono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { copy(CopiedTarget.Code, recipe.kotlinCode) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_COPY),
                        ) {
                            Icon(
                                imageVector = if (copiedTarget == CopiedTarget.Code) {
                                    Icons.Filled.Check
                                } else {
                                    Icons.Outlined.ContentCopy
                                },
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (copiedTarget == CopiedTarget.Code) {
                                        R.string.demo_code_copied
                                    } else {
                                        R.string.demo_code_copy
                                    },
                                ),
                            )
                        }
                    }
                    if (importCount > 0) {
                        ImportsRow(importCount, importsShown, onToggle = { importsShown = !importsShown })
                    }
                    val codeScroll = rememberScrollState()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .scrollEdgeFade(codeScroll, codeBg)
                            .horizontalScroll(codeScroll)
                            .padding(SceneViewTokens.Space.md),
                    ) {
                        SelectionContainer {
                            Text(
                                text = highlighted,
                                style = MaterialTheme.typography.bodySmall.withAtelierMono(),
                                softWrap = false,
                                modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_SNIPPET),
                            )
                        }
                    }
                }
            }

            // AI prompt card so developers can paste the prompt straight into their coding agent.
            if (recipe.prompt.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(SceneViewTokens.Radius.md),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (isDark) 0.35f else 0.5f),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(SceneViewTokens.Space.md),
                        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.demo_code_prompt_label),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { copy(CopiedTarget.Prompt, recipe.prompt) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.testTag(DemoScaffoldTestTags.CODE_COPY_PROMPT),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (copiedTarget == CopiedTarget.Prompt) {
                                            R.string.demo_code_copied
                                        } else {
                                            R.string.demo_code_copy_prompt
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                        Text(
                            text = recipe.prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Documentation and full source links.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                OutlinedButton(
                    onClick = { context.openAboutLink(recipeUrl, demo.id) },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(DemoScaffoldTestTags.CODE_OPEN_DOCS),
                ) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.demo_code_open_docs),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (sourceUrl != null) {
                    OutlinedButton(
                        onClick = { context.openAboutLink(sourceUrl, demo.id) },
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(DemoScaffoldTestTags.CODE_OPEN_SOURCE),
                    ) {
                        Icon(Icons.Outlined.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.demo_code_open_source),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The import lines a snippet opens with: how many, and how many characters come before the code. */
internal class LeadingImports(val count: Int, val length: Int)

internal fun leadingImports(code: String): LeadingImports {
    var count = 0
    var length = 0
    var read = 0
    for (line in code.lineSequence()) {
        read += line.length + 1
        when {
            line.startsWith("import ") -> { count++; length = read }
            line.isBlank() -> if (count > 0) length = read
            else -> return LeadingImports(count, if (count > 0) length else 0)
        }
    }
    return LeadingImports(0, 0) // Nothing but imports: there is no code to fold them for.
}

@Composable
private fun ImportsRow(count: Int, shown: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = SceneViewTokens.Layout.touchTarget)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics {
                if (shown) collapse { onToggle(); true } else expand { onToggle(); true }
            }
            .testTag(DemoScaffoldTestTags.CODE_IMPORTS)
            .padding(horizontal = SceneViewTokens.Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
    ) {
        Icon(
            if (shown) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            pluralStringResource(R.plurals.demo_code_imports, count, count),
            style = MaterialTheme.typography.bodySmall.withAtelierMono(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Long lines fade into [ground] on the side that scrolls on: the code goes further, it is not cut. */
private fun Modifier.scrollEdgeFade(state: ScrollState, ground: Color): Modifier = drawWithContent {
    drawContent()
    val width = 48.dp.toPx().coerceAtMost(size.width / 4)
    val clear = ground.copy(alpha = 0f)
    if (state.canScrollForward) {
        val left = size.width - width
        drawRect(
            Brush.horizontalGradient(listOf(clear, ground), startX = left, endX = size.width),
            topLeft = Offset(left, 0f),
            size = Size(width, size.height),
        )
    }
    if (state.canScrollBackward) {
        drawRect(
            Brush.horizontalGradient(listOf(ground, clear), startX = 0f, endX = width),
            size = Size(width, size.height),
        )
    }
}

private enum class CopiedTarget { Code, Dependency, Prompt }

private const val COPY_CONFIRM_MILLIS = 1_800L

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText("SceneView", text))
}

private val KOTLIN_KEYWORDS = setOf(
    "import", "package", "fun", "val", "var", "if", "else", "when", "is", "in", "as",
    "return", "true", "false", "null", "for", "while", "object", "class", "by", "private",
    "internal", "override", "remember",
)

private val KOTLIN_TOKEN = Regex(
    """(//[^\n]*)|("(?:\\.|[^"\\])*")|(@[A-Za-z_][A-Za-z0-9_]*)|\b([A-Z][A-Za-z0-9_]*)\b|\b([a-z_][A-Za-z0-9_]*)\b""",
)

/** Lightweight, zero-allocation-loop syntax highlighter calibrated for SceneView's Atelier themes. */
internal fun highlightKotlin(code: String, isDark: Boolean): AnnotatedString {
    val baseColor = if (isDark) Atelier.InkText else Atelier.Ink
    val keywordColor = if (isDark) Color(0xFF8BA8FF) else Color(0xFF1346D1)
    val annotationColor = if (isDark) Color(0xFFE0B46B) else Color(0xFF8F5700)
    val typeColor = if (isDark) Color(0xFF6CD6B2) else Color(0xFF0A6B49)
    val stringColor = if (isDark) Color(0xFF9ED48B) else Color(0xFF2B6B22)
    val commentColor = if (isDark) Color(0xFF8A93A3) else Color(0xFF626B79)

    return buildAnnotatedString {
        append(code)
        addStyle(SpanStyle(color = baseColor), 0, code.length)
        for (match in KOTLIN_TOKEN.findAll(code)) {
            val style = when {
                match.groups[1] != null -> SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)
                match.groups[2] != null -> SpanStyle(color = stringColor)
                match.groups[3] != null -> SpanStyle(color = annotationColor, fontWeight = FontWeight.Medium)
                match.groups[4] != null -> SpanStyle(color = typeColor)
                match.groups[5] != null && match.value in KOTLIN_KEYWORDS ->
                    SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold)
                else -> null
            }
            if (style != null) {
                addStyle(style, match.range.first, match.range.last + 1)
            }
        }
    }
}
