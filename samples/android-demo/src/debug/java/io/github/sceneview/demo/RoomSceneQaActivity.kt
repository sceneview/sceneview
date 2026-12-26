package io.github.sceneview.demo

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.ar.room.RoomSceneView
import io.github.sceneview.ar.room.rememberRoomSceneState
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberModelInstance
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Debug-only trial of the SDK's `RoomSceneView` (a model in the room without ARCore), on any
 * phone, ARCore or not: it never opens an ARCore session. The line at the bottom reads back what
 * the SDK reports, to compare with what the eye sees.
 *
 * ```
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.RoomSceneQaActivity
 * # another model, made 1.7 m long, with the phone taken to be 1.2 m above the floor
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.RoomSceneQaActivity \
 *     --es model models/vespa_et3.glb --ef size_m 1.7 --ef eye_height_m 1.2
 * # a one-meter rule on the floor instead of the model: lay a real one next to it
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.RoomSceneQaActivity \
 *     --ez rule true
 * # a thin post standing from 0.32 m to 2.32 m: against a door frame, or the emulator's wall poster
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.RoomSceneQaActivity \
 *     --ef post_from_m 0.32 --ef post_to_m 2.32 --ez bare true
 * ```
 *
 * Tap "Recenter" to put the model back in front of the phone. Every change of the bottom line
 * is also logged under the `RoomSceneQa` tag, for a script that drives the screen.
 */
@OptIn(ExperimentalSceneViewApi::class)
class RoomSceneQaActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val model = intent.getStringExtra("model") ?: "models/khronos_lantern.glb"
        val sizeMetres = intent.getFloatExtra("size_m", 0.6f)
        val eyeHeight = intent.getFloatExtra("eye_height_m", 1.4f)
        val rule = intent.getBooleanExtra("rule", false)
        val postFrom = intent.getFloatExtra("post_from_m", 0f)
        val postTo = intent.getFloatExtra("post_to_m", 0f)
        // No bottom line nor button over the view: a script taps the floor anywhere.
        val bare = intent.getBooleanExtra("bare", false)
        setContent {
            SceneViewDemoTheme {
                val room = rememberRoomSceneState(eyeHeight = eyeHeight)
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    RoomSceneView(modifier = Modifier.fillMaxSize(), state = room) {
                        if (postTo > postFrom) {
                            // Bright and thin: easy to find in a capture, hides little of the room.
                            val paint = remember(materialLoader) {
                                materialLoader.createColorInstance(Color(0xFF00FFFF), metallic = 0f, roughness = 1f)
                            }
                            CubeNode(
                                size = Size(0.06f, postTo - postFrom, 0.06f),
                                center = Position(0f, (postFrom + postTo) / 2f, 0f),
                                materialInstance = paint,
                            )
                        } else if (rule) {
                            // One meter long, on the floor, across the view.
                            val paint = remember(materialLoader) {
                                materialLoader.createColorInstance(Color(0xFFFFC400), metallic = 0f, roughness = 0.8f)
                            }
                            CubeNode(
                                size = Size(1f, 0.02f, 0.04f),
                                center = Position(0f, 0.01f, 0f),
                                materialInstance = paint,
                            )
                        } else {
                            rememberModelInstance(modelLoader, model)?.let { instance ->
                                ModelNode(
                                    modelInstance = instance,
                                    scaleToUnits = sizeMetres,
                                    centerOrigin = Position(0f, -1f, 0f),
                                )
                                ContactShadow(size = Size(x = sizeMetres, y = 0f, z = sizeMetres))
                            }
                        }
                    }
                    val distance = room.position?.let { hypot(it.x, it.z) }
                    val readout = String.format(
                        Locale.ROOT, "tracking %s · camera %s · %s · x%.2f · eye %.2f m",
                        room.tracking, room.camera,
                        distance?.let { String.format(Locale.ROOT, "%.2f m away", it) } ?: "not placed",
                        room.scale, room.eyeHeight,
                    )
                    LaunchedEffect(readout) { Log.i("RoomSceneQa", readout) }
                    if (bare) GyroscopeLog()
                    if (!bare) Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BasicText(
                            text = readout,
                            modifier = Modifier
                                .testTag("room-qa-readout")
                                .background(Color(0xCC101114), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            style = TextStyle(color = Color.White, fontSize = 12.sp),
                        )
                        BasicText(
                            text = "Recenter",
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .testTag("room-qa-recenter")
                                .background(Color.White, RoundedCornerShape(50))
                                .clickable { room.recenter() }
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            style = TextStyle(color = Color.Black, fontSize = 15.sp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Logs how far the raw gyroscope says the phone turned, once a second: tells a script whether
 * the way it moves an emulator reaches the gyroscope at all.
 */
@Composable
private fun GyroscopeLog() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val listener = object : SensorEventListener {
            var last = 0L
            var logged = 0L
            var turned = 0.0
            var total = 0.0
            var samples = 0
            val axes = DoubleArray(3)
            val game = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                val v = event.values
                if (event.sensor.type != Sensor.TYPE_GYROSCOPE) {
                    val matrix = FloatArray(9)
                    SensorManager.getRotationMatrixFromVector(matrix, v)
                    SensorManager.getOrientation(matrix, game)
                    return
                }
                if (last != 0L) {
                    val seconds = (event.timestamp - last) / 1e9
                    turned += Math.toDegrees(sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble()) * seconds
                    for (k in 0..2) axes[k] += Math.toDegrees(v[k].toDouble()) * seconds
                }
                last = event.timestamp
                samples++
                if (event.timestamp - logged > 1_000_000_000L) {
                    total += turned
                    Log.i(
                        "RoomSceneQa",
                        String.format(
                            Locale.ROOT,
                            "gyroscope %.1f° in the last second, %.1f° in all, %d samples | axes x %+.1f y %+.1f z %+.1f | " +
                                "game rotation azimuth %+.1f pitch %+.1f roll %+.1f",
                            turned, total, samples, axes[0], axes[1], axes[2],
                            Math.toDegrees(game[0].toDouble()), Math.toDegrees(game[1].toDouble()), Math.toDegrees(game[2].toDouble()),
                        ),
                    )
                    logged = event.timestamp
                    turned = 0.0
                    samples = 0
                }
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_FASTEST) }
            ?: Log.i("RoomSceneQa", "gyroscope: none")
        manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        onDispose { manager.unregisterListener(listener) }
    }
}
