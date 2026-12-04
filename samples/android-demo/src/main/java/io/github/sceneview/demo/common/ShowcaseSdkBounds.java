package io.github.sceneview.demo.common;

import com.google.android.filament.gltfio.FilamentAsset;
import io.github.sceneview.model.RestPoseBounds;

/**
 * Temporary app-side bridge to the frozen SDK's bounds cache.
 * Keep this isolated: RestPoseBounds is an internal JVM API, pinned to this SDK revision.
 * Remove it when normalized POSITION bounds are handled by the public loader.
 */
final class ShowcaseSdkBounds {
    private ShowcaseSdkBounds() {}

    static void record(FilamentAsset model, float[] bounds) {
        RestPoseBounds.INSTANCE.record(model, bounds);
    }
}
