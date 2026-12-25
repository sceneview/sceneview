package io.github.sceneview.ar;

import com.google.android.filament.IndirectLight;
import com.google.android.filament.Scene;
import io.github.sceneview.SceneLightingKt;
import io.github.sceneview.SceneNodeManager;
import io.github.sceneview.environment.Environment;
import io.github.sceneview.node.LightNode;
import java.util.concurrent.atomic.AtomicReference;

/** Package-private so the AR artifact can use the same bindings without adding SDK API. */
final class SceneLighting {
    static Runnable bindLight(SceneNodeManager manager, LightNode light) {
        return SceneLightingKt.bindSceneLight(manager, light);
    }

    static Runnable bindEnvironment(Scene scene, Environment environment,
                                    AtomicReference<IndirectLight> estimate) {
        return SceneLightingKt.bindSceneEnvironment(scene, environment, estimate);
    }
}
