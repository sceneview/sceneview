package io.github.sceneview

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.View
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ViewNode
import io.github.sceneview.utils.SurfaceMirrorer
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.reflect.jvm.kotlinFunction

/**
 * Pins the `SceneView` JVM entry points through 4.88. Exactly one overload resolves from
 * source. Previous descriptors stay hidden (synthetic) and `Scene` keeps its original signature.
 */
class SceneComposableCompatibilityTest {

    private val facade = Class.forName("io.github.sceneview.SceneKt")

    @Test
    fun everyPublishedSceneViewDescriptorStillLinks() {
        val current = facade.getDeclaredMethod(
            "SceneView", *sceneViewDescriptor(true, true, withStage = true, withCameraState = true, withCameraPath = true, withTap = true)
        )
        assertFalse("the current overload must stay callable from source", current.isSynthetic)
        for ((label, types) in listOf(
            "pre-cameraPath" to sceneViewDescriptor(true, true, withStage = true, withCameraState = true),
            "pre-onAnimationFrame" to sceneViewDescriptor(false, false),
            "pre-disallowParentIntercept" to sceneViewDescriptor(true, false),
            "pre-stage" to sceneViewDescriptor(true, true),
            "pre-cameraState" to sceneViewDescriptor(true, true, withStage = true),
            "pre-onTap" to sceneViewDescriptor(true, true, withStage = true, withCameraState = true, withCameraPath = true),
        )) {
            val shim = try {
                facade.getDeclaredMethod("SceneView", *types)
            } catch (missing: NoSuchMethodException) {
                throw AssertionError("The $label SceneView descriptor was removed", missing)
            }
            assertTrue("The $label shim must be hidden from source", shim.isSynthetic)
            assertDescriptorIsCallable(shim)
        }
    }

    @Test
    fun deprecatedSceneAliasKeepsItsOriginalDescriptor() {
        val scenes = facade.declaredMethods.filter { it.name == "Scene" }
        assertEquals("Scene gains no overload for #3898", 1, scenes.size)
        assertTrue(scenes.single().kotlinFunction!!.parameters.none {
            it.name == "disallowParentIntercept"
        })
    }

    @Test
    fun theSingleVisibleOverloadDefaultsTheOptInToOff() {
        val visible = facade.declaredMethods
            .filter { it.name == "SceneView" && !it.isSynthetic }
        assertEquals("exactly one SceneView overload resolves from source", 1, visible.size)
        val option = visible.single().kotlinFunction!!.parameters
            .single { it.name == "disallowParentIntercept" }
        assertTrue("existing calls must compile without naming the option", option.isOptional)
        val names = visible.single().kotlinFunction!!.parameters.map { it.name }
        assertEquals(
            "the options sit after onAnimationFrame, before the trailing content lambda",
            listOf("onFrame", "onAnimationFrame", "disallowParentIntercept", "stage", "cameraState", "cameraPath", "onTap", "content"),
            names.takeLast(8),
        )
        val stage = visible.single().kotlinFunction!!.parameters.single { it.name == "stage" }
        assertTrue("existing calls must compile without naming the stage", stage.isOptional)
        val state = visible.single().kotlinFunction!!.parameters.single { it.name == "cameraState" }
        assertTrue("existing calls must compile without a camera state", state.isOptional)
        val path = visible.single().kotlinFunction!!.parameters.single { it.name == "cameraPath" }
        assertTrue("existing calls must compile without a camera path", path.isOptional)
        assertTrue(visible.single().kotlinFunction!!.parameters.single { it.name == "onTap" }.isOptional)
    }

    /**
     * Invokes [method] with null resources: it resolves, returns `void` like the composable,
     * and fails inside `SceneKt` on the null Composer. That proves the descriptor exists and is
     * callable, not that it delegates to the widest overload.
     */
    private fun assertDescriptorIsCallable(method: Method) {
        assertEquals(Void.TYPE, method.returnType)
        val args = method.parameterTypes.map<Class<*>, Any?> { type ->
            when (type) {
                java.lang.Boolean.TYPE -> false
                java.lang.Float.TYPE -> 0f
                java.lang.Integer.TYPE -> 0
                else -> null
            }
        }.toTypedArray()
        try {
            method.invoke(null, *args)
            fail("The fixture passes null resources and cannot render a scene")
        } catch (thrown: InvocationTargetException) {
            val cause = thrown.targetException
            assertTrue("expected an NPE, got $cause", cause is NullPointerException)
            assertTrue(cause.stackTrace.any {
                it.className == "io.github.sceneview.SceneKt" && it.methodName == "SceneView"
            })
        }
    }

    /** JVM parameter list of `SceneView`, after the Compose compiler transform. */
    private fun sceneViewDescriptor(
        withAnimationFrame: Boolean,
        withDisallowParentIntercept: Boolean,
        withStage: Boolean = false,
        withCameraState: Boolean = false,
        withCameraPath: Boolean = false,
        withTap: Boolean = false,
    ): Array<Class<*>> = buildList {
        add(Modifier::class.java)
        add(SurfaceType::class.java)
        add(Engine::class.java)
        add(ModelLoader::class.java)
        add(MaterialLoader::class.java)
        add(EnvironmentLoader::class.java)
        add(View::class.java)
        // isOpaque: `Boolean?` since the stage decides it when nothing is said.
        add(if (withStage) java.lang.Boolean::class.java else java.lang.Boolean.TYPE)
        add(FrameRatePolicy::class.java)
        add(RenderInvalidator::class.java)
        add(RenderQuality::class.java)
        add(java.lang.Boolean.TYPE) // autoCenterContent
        add(java.lang.Boolean.TYPE) // autoFitContent
        add(java.lang.Float.TYPE) // framingPadding
        add(FitMode::class.java)
        add(AnimationEnvelope::class.java)
        add(PaddingValues::class.java)
        add(java.lang.Boolean.TYPE) // clipToContentPadding
        add(Renderer::class.java)
        add(com.google.android.filament.Scene::class.java)
        add(Environment::class.java)
        add(LightNode::class.java)
        add(LightNode::class.java)
        add(CameraNode::class.java)
        add(CollisionSystem::class.java)
        add(CameraGestureDetector.CameraManipulator::class.java)
        add(ViewNode.WindowManager::class.java)
        add(SurfaceMirrorer::class.java)
        add(GestureDetector.OnGestureListener::class.java)
        add(Function2::class.java) // onTouchEvent
        add(ComponentActivity::class.java)
        add(Lifecycle::class.java)
        add(Function1::class.java) // onFrame
        if (withAnimationFrame) add(Function1::class.java)
        if (withDisallowParentIntercept) add(java.lang.Boolean.TYPE)
        if (withStage) add(SceneStage::class.java)
        if (withCameraState) add(SceneCameraState::class.java)
        if (withCameraPath) add(CameraPathPlayer::class.java)
        if (withTap) add(Function1::class.java)
        add(Function3::class.java) // content
        add(Composer::class.java)
        repeat(6) { add(java.lang.Integer.TYPE) } // 4 `$changed` + 2 `$default` masks
    }.toTypedArray()
}

/**
 * Compiled by the test task: named, positional and trailing-lambda calls written before #3898
 * keep compiling and resolve to the single visible overload, with or without the opt-in.
 */
@Suppress("DEPRECATION", "unused")
@Composable
private fun sceneOverloadSourceCompatibility() {
    SceneView()
    SceneView {}
    SceneView(content = {})
    SceneView(onTap = { hit -> println(hit.node?.name to hit.worldPosition) }) {}
    SceneView(Modifier)
    SceneView(Modifier, SurfaceType.TextureSurface) {}
    SceneView(modifier = Modifier, onFrame = {}, onAnimationFrame = null) {}
    SceneView(disallowParentIntercept = true) {}
    SceneView(Modifier, disallowParentIntercept = true, content = {})
    SceneView(disallowParentIntercept = false)
    SceneView(stage = SceneStage.None) {}
    val camera = rememberSceneCameraState()
    SceneView(
        stage = SceneStage.Studio,
        cameraState = camera,
        onGestureListener = rememberOnGestureListener(onDoubleTap = { _, _ -> camera.recenter() }),
    ) {}
    SceneView(
        cameraManipulator = rememberCameraManipulator(orbitRadius = 3f),
        cameraState = rememberSceneCameraState(),
    )
    SceneView(isOpaque = false, surfaceType = SurfaceType.TextureSurface) {}
    SceneView(Modifier, null, isOpaque = null, stage = SceneStage(groundShadow = false))
    SceneView(autoFitContent = true, frameRatePolicy = FrameRatePolicy.Continuous()) {}
    Scene()
    Scene {}
    Scene(content = {})
    Scene(Modifier, SurfaceType.TextureSurface) {}
    Scene(autoFitContent = true, frameRatePolicy = FrameRatePolicy.Continuous()) {}
}
