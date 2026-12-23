package io.github.sceneview.demo.demos

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.sceneview.ar.depth.ml.DepthAnythingV2Estimator
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.DenseCloud
import io.github.sceneview.demo.demos.internal.LearnedFill
import io.github.sceneview.demo.demos.internal.LearnedPhotoDepth
import io.github.sceneview.demo.demos.internal.ReconstructionMethod
import io.github.sceneview.demo.demos.internal.RerunScanModel
import io.github.sceneview.demo.demos.internal.ScanScope
import io.github.sceneview.demo.demos.internal.ScreenedPoisson
import io.github.sceneview.demo.demos.internal.model.ModelPhotos
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.overMediaEdge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

/*
 * "Fill in the gaps" on a scan's result (#5059): what the depth sensor missed, estimated from the
 * scan's own photos ([LearnedFill]) and built into its model. Asked for, never done by itself: it
 * takes minutes, downloads a network the first time, and what it adds is an estimate.
 */

/** Where filling in a scan's gaps is. */
internal sealed interface ScanFillStep {
    data object Idle : ScanFillStep

    /** The network is being read, or downloaded: [percent] of it, `null` until it is known to be. */
    data class Preparing(val percent: Int? = null) : ScanFillStep
    data class Reading(val read: Int, val of: Int) : ScanFillStep
    data object Building : ScanFillStep

    /** Back to the measured model. */
    data object Removing : ScanFillStep
    data class Failed(val why: ScanFillFailure) : ScanFillStep

    val busy: Boolean get() = this is Preparing || this is Reading || this == Building || this == Removing
}

/** Why a scan's gaps are not filled in: its model stays as it was. */
internal enum class ScanFillFailure(@StringRes val text: Int) {
    Offline(R.string.scan_fill_failed_offline),
    NothingToAdd(R.string.scan_fill_failed_nothing),
    TooBig(R.string.scan_fill_failed_big),
    Unfinished(R.string.scan_fill_failed),

    /** The filled model stays: the measured one did not come back. */
    NotRemoved(R.string.scan_fill_failed_removing),
}

private class ScanFillException(val why: ScanFillFailure, cause: Throwable? = null) : Exception(why.name, cause)

/**
 * Whether [source]'s gaps can be filled in: a cupboard, a room or a home, with surfels to fit its
 * photos on. An object is what the phone went round, not what stands behind it; an outdoor area is
 * wider than the photos' depth is good for.
 */
internal fun canFillGaps(scope: ScanScope, source: RerunModelSource.Surfels?): Boolean =
    scope != ScanScope.Object && scope != ScanScope.Area &&
        source?.cloud?.normals != null && source.photos?.photos?.isNotEmpty() == true

/** Fills in a scan's gaps while its result is on screen, and keeps the model it made. */
internal class ScanFill(private val scope: CoroutineScope) {
    var step by mutableStateOf<ScanFillStep>(ScanFillStep.Idle)
        private set

    /** The model made here, in the place of the one the result opened with. */
    var model by mutableStateOf<RerunScanModel?>(null)
        private set
    private var job: Job? = null
    private val lock = Any()

    /** Runs [work] off the main thread, one at a time; [save] keeps what it made. */
    fun run(first: ScanFillStep, save: (RerunScanModel) -> Unit, work: (report: (ScanFillStep) -> Unit) -> RerunScanModel) {
        if (step.busy) return
        step = first
        val before = job
        job = scope.launch {
            // One stopped still ends the photo it was on: two networks at once are too much memory.
            before?.join()
            val made = withContext(Dispatchers.Default) {
                val job = coroutineContext.job
                attempt { work { report(job, it) } }
            }
            // Kept then shown, or neither: stopped in between, the screen and the scan would hold two models.
            withContext(NonCancellable) {
                val kept = made.mapCatching { model -> withContext(Dispatchers.IO) { keep(model, save) } }
                kept.onSuccess { model = it }
                kept.onFailure { Log.w(TAG, "$first", it) }
                step = kept.exceptionOrNull()?.let { ScanFillStep.Failed(why(first, it)) } ?: ScanFillStep.Idle
            }
        }
    }

    private fun keep(made: RerunScanModel, save: (RerunScanModel) -> Unit): RerunScanModel = try {
        save(made)
        made
    } catch (e: IOException) {
        throw ScanFillException(ScanFillFailure.Unfinished, e)
    }

    private fun why(first: ScanFillStep, error: Throwable): ScanFillFailure = when {
        first == ScanFillStep.Removing -> ScanFillFailure.NotRemoved
        error is ScanFillException -> error.why
        error is IOException -> ScanFillFailure.Offline
        else -> ScanFillFailure.Unfinished
    }

    /** [at] said by [job], unless it was stopped: [cancel] has the last word. */
    private fun report(job: Job, at: ScanFillStep) = synchronized(lock) {
        job.ensureActive()
        step = at
    }

    fun cancel() = synchronized(lock) {
        job?.cancel()
        step = ScanFillStep.Idle
    }

    /** The failure has been read. */
    fun dismiss() {
        if (step is ScanFillStep.Failed) step = ScanFillStep.Idle
    }

    /** Everything but a cancellation, a heap with no room left included: the scan keeps its model. */
    private fun attempt(work: () -> RerunScanModel): Result<RerunScanModel> =
        runCatching(work).onFailure { if (it is CancellationException) throw it }

    private companion object {
        const val TAG = "ScanFill"
    }
}

/** [ScanFill] for the result keyed by [key]; leaving the screen stops it. The screen stays on while it works. */
@Composable
internal fun rememberScanFill(vararg key: Any?): ScanFill {
    val scope = rememberCoroutineScope()
    val fill = remember(*key) { ScanFill(scope) }
    DisposableEffect(fill) { onDispose { fill.cancel() } }
    val view = LocalView.current
    val busy = fill.step.busy
    DisposableEffect(view, busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }
    return fill
}

/**
 * [source]'s model completed from its photos. Blocking, on one thread throughout: the network is
 * read, run and let go on it, before the surface is solved. [report] hears each step, and throws to stop.
 */
internal fun filledModel(context: Context, source: RerunModelSource.Surfels, report: (ScanFillStep) -> Unit): RerunScanModel {
    val photos = source.photos ?: throw ScanFillException(ScanFillFailure.NothingToAdd)
    // On a coarser grid the measured parts would lose more than the filled ones bring: said before
    // the download, as filling in only makes a scan bigger.
    if (!fitsFill(source.cloud)) throw ScanFillException(ScanFillFailure.TooBig)
    val completed = completedCloud(context, source.cloud, photos, report) ?: throw ScanFillException(ScanFillFailure.NothingToAdd)
    if (!fitsFill(completed)) throw ScanFillException(ScanFillFailure.TooBig)
    return finishedModel(RerunModelSource.Surfels(completed, photos), ReconstructionMethod.Poisson) { report(ScanFillStep.Building) }
        .withGapsFilled()
}

/** Apart, so nothing here still holds the photos' depths while the surface is solved. */
private fun completedCloud(
    context: Context,
    cloud: DenseCloud,
    photos: ModelPhotos,
    report: (ScanFillStep) -> Unit,
): DenseCloud? {
    val learned = DepthAnythingV2Estimator(
        context = context,
        onDownloadProgress = { report(ScanFillStep.Preparing((it * PERCENT).roundToInt())) },
    ).use { network ->
        network.warmUp()
        val started = System.nanoTime()
        LearnedFill.fused(
            cloud = cloud,
            photos = photos,
            depth = LearnedPhotoDepth(network),
            goOn = { System.nanoTime() - started < MAX_READING_NANOS },
            progress = { read, of -> report(ScanFillStep.Reading(read, of)) },
        )
    }
    report(ScanFillStep.Building)
    return learned?.let { LearnedFill.added(cloud, it) { report(ScanFillStep.Building) } }
}

private fun fitsFill(cloud: DenseCloud): Boolean = ScreenedPoisson.spacing(cloud, FILL_VOXEL_M) == FILL_VOXEL_M

/** [source]'s model with nothing filled in, finished by [method]: for a scan that did not keep it. */
internal fun measuredModel(
    source: RerunModelSource.Surfels,
    method: ReconstructionMethod,
    report: (ScanFillStep) -> Unit,
): RerunScanModel = finishedModel(source, method) { report(ScanFillStep.Removing) }

private fun finishedModel(source: RerunModelSource.Surfels, method: ReconstructionMethod, report: () -> Unit): RerunScanModel =
    buildScanModel(
        source = source,
        // Not shown, but with it a big scan's finish works in the raw surface instead of copying it.
        onRaw = {},
        reconstruction = method,
        reconstructionVoxelM = FILL_VOXEL_M,
        progress = { report() },
    )?.takeIf { it.finished } ?: throw ScanFillException(ScanFillFailure.Unfinished)

/** The one line of [ScanFillStep], `null` while there is nothing to say. */
@Composable
internal fun ScanFillStep.line(): String? = when (this) {
    ScanFillStep.Idle -> null
    is ScanFillStep.Preparing -> percent?.let { stringResource(R.string.scan_fill_downloading, it) }
        ?: stringResource(R.string.scan_fill_preparing)
    is ScanFillStep.Reading -> stringResource(R.string.scan_fill_reading, (read + 1).coerceAtMost(of), of)
    ScanFillStep.Building -> stringResource(R.string.scan_fill_building)
    ScanFillStep.Removing -> stringResource(R.string.scan_fill_removing)
    is ScanFillStep.Failed -> stringResource(why.text)
}

/** What filling is doing, and the way to stop it; or why it did not, and the way to put that away. */
@Composable
internal fun ScanFillCard(step: ScanFillStep, onCancel: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val line = step.line() ?: return
    val chrome = LocalStageChrome.current
    OverlayCard(testTag = SCAN_FILL_CARD_TAG, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm)) {
            Text(
                line,
                style = SceneViewTokens.Type.card,
                color = chrome.onCard,
                // Heard when the step changes, not at each percent or photo.
                modifier = Modifier.weight(1f).then(
                    if (step is ScanFillStep.Reading && step.read > 0 || step is ScanFillStep.Preparing && step.percent != null) {
                        Modifier
                    } else {
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    },
                ),
            )
            TextButton(onClick = if (step.busy) onCancel else onDismiss) {
                Text(stringResource(if (step.busy) R.string.scan_result_cancel else R.string.scan_fill_ok))
            }
        }
    }
}

/** The offer, under a finished model: a pill, where the gesture hint was. */
@Composable
internal fun ScanFillOffer(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    val chrome = LocalStageChrome.current
    val shape = RoundedCornerShape(SceneViewTokens.Radius.full)
    Row(
        modifier = modifier
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            .overMediaEdge(shape, chrome.edgeRing, chrome.edgeHalo)
            .clip(shape)
            .background(chrome.card, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SceneViewTokens.Space.md)
            .testTag(SCAN_FILL_OFFER_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        Icon(
            Icons.Rounded.AutoFixHigh,
            contentDescription = null,
            tint = chrome.onCard,
            modifier = Modifier.size(SceneViewTokens.Space.lg),
        )
        Text(stringResource(R.string.scan_fill_offer), style = SceneViewTokens.Type.card, color = chrome.onCard)
    }
}

/** What filling does, costs and is worth, before it starts. */
@Composable
internal fun ScanFillDialog(onDismiss: () -> Unit, onFill: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null) },
        title = { Text(stringResource(R.string.scan_fill_title)) },
        text = { Text(stringResource(R.string.scan_fill_body)) },
        confirmButton = { TextButton(onClick = onFill) { Text(stringResource(R.string.scan_fill_start)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.scan_result_cancel)) } },
    )
}

internal const val SCAN_FILL_CARD_TAG = "scan_fill_card"
internal const val SCAN_FILL_OFFER_TAG = "scan_fill_offer"
private const val PERCENT = 100

/** The photos are read for this long at most: a slow phone fills in from fewer, spread over the scan. */
private const val MAX_READING_NANOS = 4L * 60 * 1_000_000_000
