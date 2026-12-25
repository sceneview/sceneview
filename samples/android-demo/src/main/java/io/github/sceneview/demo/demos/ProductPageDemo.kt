package io.github.sceneview.demo.demos

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import io.github.sceneview.demo.demos.internal.formatMeasureLength
import androidx.compose.ui.platform.LocalLocale
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.filament.Scene
import com.google.ar.core.ArCoreApk
import io.github.sceneview.CinematicCameraProfile
import io.github.sceneview.CinematicHero
import io.github.sceneview.DimensionMarks
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.demo.DemoRecipeButton
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.demos.internal.productPageVariantColor
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.ui.ArCoreAvailabilityMemory
import io.github.sceneview.demo.common.placement.PlacementHandoff
import io.github.sceneview.demo.common.placement.extentScaledTo
import io.github.sceneview.demo.common.rememberModelDemoEnvironment
import io.github.sceneview.demo.demos.internal.DemoSubjects
import io.github.sceneview.demo.demos.internal.PRODUCT_PAGE_VISIBLE_FRACTION
import io.github.sceneview.demo.demos.internal.ProductPageDimensionsFraming
import io.github.sceneview.demo.demos.internal.productPageDimensionsFraming
import io.github.sceneview.demo.demos.internal.productPageHeroRadius
import io.github.sceneview.demo.demos.internal.productPageMarkColors
import io.github.sceneview.demo.demos.internal.productPageOpeningYaw
import io.github.sceneview.demo.demos.internal.productPagePlacement
import io.github.sceneview.demo.demos.internal.productPageVariantLabel
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.StageChrome
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.model.animationEnvelope
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.toAabb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val productSubject = DemoSubjects.productPage
// The fit already leaves room around the whole turn: no second margin, so the sneaker fills the hero.
internal val ProductPageProfile = CinematicCameraProfile.HeroProduct.copy(frameMargin = 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductPageDemo(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var variant by rememberSaveable { mutableStateOf<String?>(null) }
    var showDimensions by rememberSaveable { mutableStateOf(false) }
    var modelState by remember { mutableStateOf<ModelLoadState?>(null) }
    val instance = (modelState as? ModelLoadState.Ready)?.instance
    val size = remember(instance) { instance?.extentScaledTo(productSubject.realSizeMetres) }
    val bounds = remember(instance) { instance?.model?.restPoseBoundingBox?.toAabb() }
    val envelope = remember(instance) { instance?.model?.animationEnvelope() }
    val variants = remember(instance) { instance?.materialVariantNames.orEmpty().toList() }
    val selectedVariant = variant ?: variants.firstOrNull()
    val motion = LocalMotionEnabled.current
    // Infinity yields zero idle angular speed; scrolling still drives CinematicHero's camera.
    val profile = remember(motion) {
        if (motion) ProductPageProfile
        else ProductPageProfile.copy(secondsPerRevolution = Float.POSITIVE_INFINITY, elevationBobDegrees = 0f)
    }
    val context = LocalContext.current
    val arAvailability by produceState<ArCoreApk.Availability?>(
        initialValue = ArCoreAvailabilityMemory.lastVerdict,
        context,
    ) {
        runCatching {
            var verdict = ArCoreApk.getInstance().checkAvailability(context)
            var attempts = 0
            while (verdict == ArCoreApk.Availability.UNKNOWN_CHECKING && attempts < 15) {
                delay(200)
                verdict = ArCoreApk.getInstance().checkAvailability(context)
                attempts++
            }
            ArCoreAvailabilityMemory.keep(verdict)
            value = verdict
        }.onFailure { if (it is CancellationException) throw it }
    }
    val arUnsupported = arAvailability == ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE
    val locale = LocalLocale.current.platformLocale
    val productName = stringResource(R.string.product_page_name)
    val length: (Float) -> String = remember(locale) {
        { metres -> formatMeasureLength(metres, locale) }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.demo_product_page_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.product_page_back))
                }
            },
            actions = { DemoRecipeButton() },
        )
    }) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background)) {
            val heroHeight = minOf(420.dp, maxHeight * 0.6f)
            val aspect = (maxWidth / heroHeight).toDouble()
            val radius = remember(envelope, aspect) {
                envelope?.let { productPageHeroRadius(it, aspect, productSubject.realSizeMetres) }
                    ?: productSubject.realSizeMetres
            }
            val fontScale = LocalDensity.current.fontScale
            // Retain the original cool stage ground rather than Atelier's warm surfaceDim.
            val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            val ground = if (dark) StageChrome.Media.ground else StageChrome.Light.ground
            // A pool of light behind the product: its dark sole and laces stand off a dark ground.
            val backdrop = remember(dark, ground) {
                Brush.radialGradient(listOf(if (dark) Atelier.InkSurfaceHigh else Color.White, ground))
            }
            if (showDimensions) {
                val dimensions = remember(bounds, aspect, heroHeight, fontScale) {
                    val normalisedSize = bounds?.let(::productPagePlacement)?.size ?: Position(1f, 0.5f, 0.4f)
                    productPageDimensionsFraming(normalisedSize, aspect, productSubject.realSizeMetres,
                        heroHeight.value, fontScale)
                }
                // CinematicHero has no initial azimuth/target API. A demo-owned SceneView uses
                // its public camera API to park at three quarters and centre above the fade.
                ProductPageDimensionsHero(listState, heroHeight, backdrop, dimensions) {
                    ProductPageHero(variant, true, length, dimensions.labelScale) { modelState = it }
                }
            } else {
                CinematicHero(listState = listState, height = heroHeight, profile = profile, contentRadius = radius,
                    backdrop = backdrop) {
                    ProductPageHero(variant, false, length, 1.25f) { modelState = it }
                }
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                // Must stay transparent and first: all hero drags belong to the list.
                item {
                    Box(Modifier.fillMaxWidth().height(heroHeight), contentAlignment = Alignment.BottomEnd) {
                        if (instance != null && !showDimensions) ProductPageSpinHint()
                    }
                }
                item {
                    ProductPageDetails(
                        variants = variants, selectedVariant = selectedVariant,
                        onVariantChange = { variant = it },
                        showDimensions = showDimensions,
                        onDimensionsChange = { visible ->
                            showDimensions = visible
                            if (visible) scope.launch {
                                if (motion) listState.animateScrollToItem(0) else listState.scrollToItem(0)
                            }
                        },
                        measurements = size?.let {
                            stringResource(R.string.product_page_measurements,
                                length(it.x), length(it.y), length(it.z))
                        },
                        ready = instance != null,
                        loadFailed = modelState is ModelLoadState.Failed,
                        arSupported = !arUnsupported,
                        onViewInAr = { colourway ->
                            openProductPageInAr(productName, colourway)
                        },
                    )
                }
            }
        }
    }
}

/** The sneaker's contact shadow, as multiples of its own length and width: the edge fades past the sole. */
private const val PRODUCT_SHADOW_LENGTH = 1.3f
private const val PRODUCT_SHADOW_WIDTH = 1.7f

/** Parked dimensions share the hero's spacer, fade and scroll parallax, with no idle camera loop. */
@Composable
private fun ProductPageDimensionsHero(
    listState: LazyListState, height: Dp, backdrop: Brush, framing: ProductPageDimensionsFraming,
    content: @Composable SceneScope.() -> Unit,
) {
    val engine = rememberEngine()
    val camera = rememberCameraNode(engine)
    SideEffect {
        // Keep the lens used by the point fit on the actual contentPadding viewport.
        camera.focalLength = framing.focalLengthMm
        camera.position = framing.fit.eye
        camera.lookAt(framing.fit.target, smooth = false)
    }
    Box(Modifier.fillMaxSize().clipToBounds().clearAndSetSemantics { }) {
        Box(Modifier.fillMaxWidth().height(height).graphicsLayer {
            val info = listState.layoutInfo
            val spacer = info.visibleItemsInfo.firstOrNull { it.index == 0 }
            alpha = if (spacer == null) 0f else 1f
            val top = spacer?.let { (it.offset - info.viewportStartOffset).toFloat() } ?: 0f
            translationY = top + listState.firstVisibleItemScrollOffset * 0.4f
            clip = true
            compositingStrategy = CompositingStrategy.Offscreen
        }.background(backdrop).drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(PRODUCT_PAGE_VISIBLE_FRACTION to Color.Black,
                1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }) {
            SceneView(modifier = Modifier.fillMaxSize(), engine = engine, cameraNode = camera,
                surfaceType = SurfaceType.TextureSurface, isOpaque = false,
                cameraManipulator = null, onGestureListener = null, autoCenterContent = false,
                contentPadding = PaddingValues(bottom = height * (1f - PRODUCT_PAGE_VISIBLE_FRACTION)),
                content = content)
        }
    }
}

internal fun openProductPageInAr(displayName: String, variant: String?) {
    DemoSettings.requestPlacement(PlacementHandoff(productSubject.assetPath, displayName, variant))
}

/** Content uses the active hero's engine and loaders; only one scene is composed at a time. */
@Composable
private fun SceneScope.ProductPageHero(
    variant: String?, showDimensions: Boolean, format: (Float) -> String, labelScale: Float,
    onLoadState: (ModelLoadState) -> Unit,
) {
    val state = rememberModelLoadState(modelLoader, productSubject.assetPath)
    SideEffect { onLoadState(state) }
    val instance = (state as? ModelLoadState.Ready)?.instance
    val placement = remember(instance) { instance?.model?.restPoseBoundingBox?.toAabb()?.let(::productPagePlacement) }
    val colors = productPageMarkColors(MaterialTheme.colorScheme)
    var filamentScene by remember { mutableStateOf<Scene?>(null) }
    var root by remember { mutableStateOf<Node?>(null) }
    val cameraScratch = remember { DoubleArray(3) }
    val cameraPosition = remember { Position() }
    val facing: () -> Position = remember {
        {
            // Same attached-view camera lookup as SplatNode, in world space.
            root?.collisionSystem?.view?.camera?.getPosition(cameraScratch)?.let { eye ->
                cameraPosition.x = eye[0].toFloat()
                cameraPosition.y = eye[1].toFloat()
                cameraPosition.z = eye[2].toFloat()
            }
            cameraPosition
        }
    }
    // The hero's camera turns while the model loads. Turning the product by as much opens the page
    // on its front three quarters every time, whatever the load took.
    val openingYaw = remember(instance, showDimensions) {
        if (instance == null || showDimensions) 0f else productPageOpeningYaw(facing())
    }
    // CinematicHero does not expose an environment parameter. Its node attachment callback
    // supplies the scene to a global IBL probe, without replacing the hero or changing the SDK.
    Node(rotation = Rotation(y = openingYaw), scale = Scale(productSubject.realSizeMetres), apply = {
        root = this
        onAddedToScene = { filamentScene = it }
        onRemovedFromScene = { filamentScene = null }
    }) {
        if (instance != null && placement != null) {
            ModelNode(modelInstance = instance, scale = placement.modelScale,
                position = placement.modelPosition, autoAnimate = false)
            ContactShadow(
                size = Size(placement.size.x * PRODUCT_SHADOW_LENGTH, 0f, placement.size.z * PRODUCT_SHADOW_WIDTH),
                context = ContactShadowContext.TableTop,
            )
        }
    }
    if (showDimensions && placement != null) key(labelScale) {
        // Recreate SDK tags when their geometry scale changes; the parked camera already fits
        // their union, so this scene keeps the bottom-centred product frame (no auto-centring).
        Node(scale = Scale(productSubject.realSizeMetres)) {
            DimensionMarks(size = placement.size, labels = placement.size * productSubject.realSizeMetres,
                format = format, labelScale = labelScale, facing = facing,
                lineColor = colors.line, labelText = colors.text, labelBackground = colors.background)
        }
    }
    val environment = rememberModelDemoEnvironment(environmentLoader)
    filamentScene?.let { ReflectionProbeNode(filamentScene = it, environment = environment) }
    LaunchedEffect(instance, variant, environment) {
        instance?.let { model ->
            val names = model.materialVariantNames
            val index = variant?.let(names::indexOf)?.takeIf { it >= 0 } ?: 0
            if (names.isNotEmpty()) model.applyMaterialVariant(index)
        }
        root?.requestRender()
    }
}

/** Says what a scroll does to the sneaker. It scrolls away with the page, and never takes a touch. */
@Composable
internal fun ProductPageSpinHint() {
    // In a short hero the list moves this label across the shoe. The description keeps the cue.
    if (isDemoCompactHeight()) return
    ProductPagePill(stringResource(R.string.product_page_spin_hint), Modifier.padding(SceneViewTokens.Space.md))
}

@Composable
private fun ProductPagePill(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = SceneViewTokens.Space.sm, vertical = SceneViewTokens.Space.xs),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The colour of the upper. Its ring keeps the near-black one visible on the dark theme. */
@Composable
private fun ProductPageSwatch(color: Color) {
    Box(Modifier.size(SceneViewTokens.Space.md).clip(CircleShape).background(color)
        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
}

/** Hoisted controls can be exercised on the JVM without creating a Filament engine. */
@Composable
internal fun ProductPageDetails(
    variants: List<String>, selectedVariant: String?, onVariantChange: (String) -> Unit,
    showDimensions: Boolean, onDimensionsChange: (Boolean) -> Unit,
    measurements: String?, ready: Boolean, loadFailed: Boolean, onViewInAr: (String?) -> Unit,
    arSupported: Boolean = true,
) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .padding(SceneViewTokens.Space.lg),
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.lg),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.product_page_name), style = MaterialTheme.typography.headlineMedium)
                ProductPagePill(stringResource(R.string.product_page_variants_badge))
            }
            Text(stringResource(R.string.product_page_description), style = MaterialTheme.typography.bodyLarge)
        }
        if (!ready) Text(stringResource(if (loadFailed) R.string.product_page_load_failed else R.string.product_page_loading))
        Column {
            Text(stringResource(R.string.product_page_colour), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
                variants.forEach { name ->
                    FilterChip(selected = name == selectedVariant, onClick = { onVariantChange(name) },
                        label = { Text(productPageVariantLabel(name)) },
                        leadingIcon = productPageVariantColor(name)?.let { color -> { ProductPageSwatch(color) } })
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(SceneViewTokens.Space.md), verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
                Text(stringResource(R.string.product_page_size), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.product_page_size_note,
                    formatMeasureLength(productSubject.realSizeMetres, LocalLocale.current.platformLocale)), style = MaterialTheme.typography.bodyMedium)
                measurements?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    val label = stringResource(R.string.product_page_dimensions)
                    Text(label, modifier = Modifier.weight(1f))
                    Switch(checked = showDimensions, onCheckedChange = onDimensionsChange, enabled = ready,
                        modifier = Modifier.semantics { contentDescription = label })
                }
            }
        }
        Text(
            stringResource(
                if (arSupported) R.string.product_page_ar_description else R.string.product_page_ar_unsupported,
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = if (arSupported) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { onViewInAr(selectedVariant) },
            enabled = ready && arSupported,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.product_page_ar))
        }
    }
}
