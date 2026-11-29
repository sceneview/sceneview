package io.github.sceneview.demo.whatsnew

import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.previewPainter
import io.github.sceneview.demo.rememberListedDemos
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.math.Rotation
import io.github.sceneview.demo.theme.LocalMotionEnabled
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun rememberNewsDemos(): List<Pair<DemoEntry, String>> =
    rememberListedDemos().map { it to stringResource(it.titleRes) }

/**
 * One item of What's new, shared by the release history and the "since you last tested" sheet.
 *
 * An item that names a sample is a card: its picture, a one-word tag, the sample's name, what
 * changed, and the whole card opens it. An item with no sample to open (a fix around the app) is
 * a plain line under the cards: a card that leads nowhere would promise a tap it cannot keep.
 */
@Composable
internal fun WhatsNewFeatureCard(
    headline: String,
    category: WhatsNewCategory,
    demoTitles: List<Pair<DemoEntry, String>>,
    onDemoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ids = remember(headline, demoTitles) { newsDemoIds(headline, demoTitles.map { it.first.id to it.second }) }
    val demos = ids.mapNotNull { id -> demoTitles.firstOrNull { it.first.id == id }?.first }
    val primary = demos.firstOrNull()
    val text = headline.replace("`", "").trim()
    if (primary == null) {
        WhatsNewLine(text = text, modifier = modifier)
        return
    }
    val title = stringResource(primary.titleRes)
    // "Camera paths: Play, pause…" under a card already titled Camera paths says it twice.
    val body = text.removePrefix(title).trimStart(':', ' ', '—', '-').replaceFirstChar { it.uppercaseChar() }
        .ifBlank { stringResource(primary.subtitleRes) }
    val shape = RoundedCornerShape(24.dp)
    // One full-bleed picture per change, its words laid on the picture as a store's editorial card
    // reads: the card is the button, so no second "Open" inside it.
    Surface(
        onClick = { onDemoClick(primary.id) },
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = Color(0xFF181614),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(260.dp).clip(shape)) {
                val staged = NEWS_IN_PLACE[primary.id]
                when {
                    primary.id == "ar-orbital" -> ButterflyThumbnail()
                    staged != null -> PlaceThumbnail(staged, title, measure = primary.id == "ask-ar")
                    else -> {
                        val preview = primary.previewPainter()
                        if (preview != null) Image(
                            painter = preview, contentDescription = title,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        ) else AppUpdateThumbnail()
                    }
                }
                // The words sit on a shade of the picture itself, never on a second colour.
                Box(
                    Modifier.fillMaxWidth().height(150.dp).align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))),
                )
                Column(
                    Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // "New" under a sheet called What's new says nothing; a fix or a speed-up does.
                    categoryTag(category)?.let {
                        Text(stringResource(it).uppercase(), color = Color(0xFFB4C8FF),
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        color = Color.White)
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = Color(0xD9FFFFFF), maxLines = 2)
                }
                // AndroidView can consume the thumbnail's tap before its parent Surface sees it.
                Box(Modifier.fillMaxSize().pointerInput(primary.id) { detectTapGestures { onDemoClick(primary.id) } })
            }
            demos.drop(1).forEach { demo ->
                Surface(onClick = { onDemoClick(demo.id) }, shape = RoundedCornerShape(12.dp),
                    color = Color(0x26FFFFFF), contentColor = Color.White,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
                    Text(stringResource(R.string.whats_new_since_open_demo, stringResource(demo.titleRes)),
                        Modifier.padding(12.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** A product from the HD pack standing in a real place. */
internal class InPlace(val place: Int, val product: Int)

/**
 * Samples whose catalogue preview is a test model or an empty stage get a product from the HD
 * pack in a real place instead: the card shows what the sample is for (a car on a street, a sofa
 * in a room, a toaster on a table, the gap a sofa would take), not the glTF sample it shipped
 * with. The street is a crop of the CC0 Poly Haven docklands panorama the website already ships;
 * the room and the table are crops of the app's own AR previews.
 */
internal val NEWS_IN_PLACE: Map<String, InPlace> = mapOf(
    "ar-placement" to InPlace(R.drawable.news_place_room, R.drawable.model_thumb_hd_rivet_sloane_sofa),
    "camera-path" to InPlace(R.drawable.news_place_street, R.drawable.model_thumb_hd_peugeot_2008),
    "contact-shadow-preview" to InPlace(R.drawable.news_place_table, R.drawable.model_thumb_hd_smeg_toaster),
    "ask-ar" to InPlace(R.drawable.news_place_room, R.drawable.model_thumb_hd_rivet_sloane_sofa),
)

@Composable
private fun PlaceThumbnail(art: InPlace, title: String, measure: Boolean) {
    Box(Modifier.fillMaxSize()) {
        Image(painterResource(art.place), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        // A soft contact shadow, so the product stands on the floor rather than floating on the photo.
        Canvas(Modifier.fillMaxSize()) {
            drawOval(
                Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(size.width / 2f, size.height * 0.80f), radius = size.width * 0.32f,
                ),
                topLeft = Offset(size.width * 0.18f, size.height * 0.72f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.16f),
            )
        }
        Image(
            painter = painterResource(art.product), contentDescription = title, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
                .padding(start = 36.dp, end = 36.dp, top = if (measure) 70.dp else 24.dp, bottom = 34.dp),
        )
        if (measure) MeasuredGap()
    }
}

/** Ask in AR's card: the question, then the answer measured across the room. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.MeasuredGap() {
    Text(
        stringResource(R.string.news_ask_question), color = Color.White, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.align(Alignment.TopEnd).padding(14.dp)
            .background(Color(0xFF2F5BEA), RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
    )
    Box(Modifier.fillMaxWidth().padding(top = 62.dp, start = 40.dp, end = 40.dp).height(28.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height / 2f
            val w = 2.dp.toPx()
            val tick = 8.dp.toPx()
            drawLine(Color.White, Offset(0f, y), Offset(size.width, y), w)
            drawLine(Color.White, Offset(0f, y - tick), Offset(0f, y + tick), w)
            drawLine(Color.White, Offset(size.width, y - tick), Offset(size.width, y + tick), w)
        }
        Text(
            stringResource(R.string.news_ask_answer), color = Color(0xFF15130F),
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center).background(Color.White, CircleShape)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

/** A change with no sample to open: one quiet line, never a card. */
@Composable
private fun WhatsNewLine(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.padding(top = 8.dp).size(6.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun categoryTag(category: WhatsNewCategory): Int? = when (category) {
    WhatsNewCategory.Added -> null
    WhatsNewCategory.Fixed -> R.string.news_fixed
    WhatsNewCategory.Performance -> R.string.news_faster
    WhatsNewCategory.Removed -> R.string.news_simpler
    WhatsNewCategory.Changed -> R.string.news_refined
}

/** The shipped model itself, animated with Filament; no illustration of a promised feature. */
@Composable
private fun ButterflyThumbnail() {
    if (LocalInspectionMode.current) { AppUpdateThumbnail(); return }
    Box(Modifier.fillMaxSize().background(Color(0xFF10192C))) {
        SceneView(
            modifier = Modifier.fillMaxSize(), surfaceType = SurfaceType.TextureSurface, isOpaque = false,
            frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = 24),
            cameraManipulator = null, autoFitContent = true,
        ) {
            rememberModelInstance(modelLoader, "procedural/cobalt-butterfly.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 0.75f, rotation = Rotation(z = -12f), autoAnimate = true)
            }
        }
    }
}

@Composable
private fun AppUpdateThumbnail() {
    val motion = LocalMotionEnabled.current
    val phase by rememberInfiniteTransition(label = "release-orbit").animateFloat(
        initialValue = 0f, targetValue = 6.283185f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "release-orbit-phase",
    )
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF172B5C), Color(0xFF10192C)))),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.height * 0.36f
            drawCircle(Color(0xFF36558E), radius, style = Stroke(1.dp.toPx()))
            repeat(8) { index ->
                val angle = index * 0.785398f + if (motion) phase else 0f
                drawCircle(Color(0xFF7A9BFF), if (index % 2 == 0) 3.dp.toPx() else 1.5.dp.toPx(),
                    center + Offset(cos(angle), sin(angle)) * radius)
            }
        }
        Image(painterResource(R.drawable.ic_sceneview_mark), contentDescription = stringResource(R.string.news_app_preview),
            colorFilter = ColorFilter.tint(Color(0xFF9BB7FF)),
            modifier = Modifier.size(78.dp))
    }
}

@Composable
internal fun WhatsNewEmptyState() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().height(154.dp).clip(RoundedCornerShape(24.dp))) { AppUpdateThumbnail() }
        Text(stringResource(R.string.news_empty_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.news_empty_body), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
