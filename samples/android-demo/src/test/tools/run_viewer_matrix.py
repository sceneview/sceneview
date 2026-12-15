#!/usr/bin/env python3
"""Compile the real demo camera declarations against cached JVM dependencies, without Gradle.

Run from any directory. GRADLE_USER_HOME and ANDROID_HOME override the local defaults.
UI/Compose factories are excluded mechanically; camera bodies are unchanged. Only the theme
namespace is reduced to its real easing and duration declarations. Native input is injected
by tests. Generated sources/classes live in a unique temporary directory for inspection.
"""
from pathlib import Path
import subprocess, zipfile, sys
import os, tempfile, argparse
ROOT = Path(__file__).resolve().parents[5]
os.chdir(ROOT)
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--production-revision', help='Compile production code from this git revision against the current tests')
parser.add_argument('--rev12-only', action='store_true', help='Run only the section 12a regression cases')
parser.add_argument('--rev13-only', action='store_true', help='Run only section 13a regression cases')
parser.add_argument('--rev14-only', action='store_true', help='Run only section 14a regression cases')
args = parser.parse_args()
revision = args.production_revision
def read_production(path):
 if revision:
  return subprocess.check_output(['git', 'show', revision + ':' + str(path)], text=True)
 return path.read_text()
cache = Path(os.environ.get('GRADLE_USER_HOME', str(Path.home() / '.gradle-codex'))) / 'caches/modules-2/files-2.1'
work = Path(tempfile.mkdtemp(prefix='viewer-matrix-'))
def jar(group,name,version=None):
 return next((cache/group/name/(version or '')).glob('**/*.jar'))
def aar(group,name,version):
 p=next((cache/group/name/version).glob('**/*.aar'));out=work/(name+'.jar')
 with zipfile.ZipFile(p) as z:out.write_bytes(z.read('classes.jar'))
 return out
compiler=[jar('org.jetbrains.kotlin',x,'2.4.21') for x in ['kotlin-compiler-embeddable','kotlin-stdlib','kotlin-script-runtime','kotlin-reflect']]+[jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm'),jar('org.jetbrains','annotations')]
# The demo's Compose BOM 2026.09.00 pins these artifacts to 1.12.1.
compose = '1.12.1'
cp=[compiler[1],jar('dev.romainguy','kotlin-math-jvm','1.8.0'),jar('io.github.sceneview','sceneview-core-android','4.79.0'),aar('io.github.sceneview','sceneview','4.79.0'),aar('androidx.compose.animation','animation-core-android',compose),aar('androidx.compose.runtime','runtime-android',compose),aar('androidx.compose.ui','ui-graphics-android',compose),aar('androidx.compose.ui','ui-util-android',compose),aar('androidx.compose.ui','ui-unit-android',compose),jar('androidx.collection','collection-jvm'),jar('junit','junit','4.13.2'),jar('org.hamcrest','hamcrest-core'),Path(os.environ.get('ANDROID_HOME', str(Path.home() / 'Library/Android/sdk'))) / 'platforms/android-36/android.jar']
cp += [aar('com.google.android.filament','filament-utils-android', '1.77.3')]
cp += [jar('org.jetbrains.kotlinx','kotlinx-serialization-json-jvm'), jar('org.jetbrains.kotlinx','kotlinx-serialization-core-jvm'), jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm')]
b=Path('samples/android-demo/src/main/java/io/github/sceneview/demo')
# Compile the production controller without its composable factory; the test injects a fake native camera.
s=read_production(b/'ui/viewer/ViewerDoubleTap.kt').split('\n@Composable')[0]
s='\n'.join(l for l in s.splitlines() if not l.startswith('import androidx.compose.'))
(work/'ViewerDoubleTap.kt').write_text(s)
s=read_production(b/'ui/viewer/ViewerOpeningMove.kt');start=s.index('object ViewerOpeningMove');end=s.index('\n@Composable',start)
imports='\n'.join(l for l in s[:start].splitlines() if l.startswith('import ') and 'DemoSettings' not in l and 'awaitSteadyFrames' not in l)
(work/'ViewerOpeningMove.kt').write_text('package io.github.sceneview.demo.ui.viewer\n'+imports+'\n'+s[start:end])
# The production easing token, with the rest of the UI theme omitted.
import re
theme = read_production(b / 'theme/SceneViewTokens.kt')
easing = re.search(r'val expressive\s*=\s*(CubicBezierEasing\([^\n]+\))', theme).group(1)
duration = re.search(r'const val longMillis\s*=\s*(\d+)', theme).group(1)
(work/'Theme.kt').write_text('package io.github.sceneview.demo.theme\nimport androidx.compose.animation.core.CubicBezierEasing\nobject SceneViewTokens { object Ease { val expressive = '+easing+' }; object Duration { const val longMillis = '+duration+' } }\n')

s=read_production(b/'DemoHelpers.kt');start=s.index('internal fun clampOrbitEyePitch(');end=s.index('\n}\n',start)+3
(work/'Clamp.kt').write_text('''package io.github.sceneview.demo
import io.github.sceneview.math.Position
import kotlin.math.*
'''+ '\n'.join(l for l in s.splitlines() if l.startswith('internal const val DEFAULT_') and 'ORBIT_POLAR_DEGREES' in l)+'\n'+s[start:end])
s=read_production(b/'DemoHelpers.kt');start=s.index('class HeroOrbitCameraManipulator(');end=s.index('\n}\n',start)+3
(work/'Hero.kt').write_text('package io.github.sceneview.demo\nimport io.github.sceneview.math.Position\nimport kotlin.math.*\n'+s[start:end])
s=read_production(b/'ContinuousCameraManipulator.kt').split('/**\n * Suspends until')[0]
s='\n'.join(l for l in s.splitlines() if not l.startswith('import androidx.compose.') and not l.startswith('import kotlinx.coroutines.'))
(work/'Continuous.kt').write_text(s)
s=read_production(b/'DemoHelpers.kt');start=s.index('class EntranceCameraManipulator(');end=s.index('\n}\n',start)+3
(work/'Entrance.kt').write_text('package io.github.sceneview.demo\nimport io.github.sceneview.math.Position\nimport io.github.sceneview.demo.ui.viewer.ViewerOpeningMove\nimport kotlin.math.*\n'+s[start:end])
start=s.index('internal fun clampOrbitEyeHeight(');end=s.index('\n}\n',start)+3
with (work/'Clamp.kt').open('a') as f:f.write(s[start:end]+'\n'+'\n'.join(l for l in s.splitlines() if l.startswith('private const val ORBIT_HEIGHT_POLE_FRACTION') or l.startswith('const val VIEWER_') and 'ZOOM_FACTOR' in l))
s = read_production(b/'demos/ModelViewerDemo.kt')
# The extracted predicate is behavior-preserving; baseline revisions use the inline condition.
restore = re.search(r'internal fun shouldRestoreViewerOrbit[^\n]+\n    [^\n]+', s)
if restore:
 restore = restore.group(0)
else:
 condition = re.search(r'if \((activeModelInstance != null && !restoredOrbit\[0\])\)', s).group(1).replace('restoredOrbit[0]', 'restored')
 restore = 'internal fun shouldRestoreViewerOrbit(activeModelInstance: Any?, restored: Boolean): Boolean = ' + condition
# Keep the old predicate's behavior when replaying a revision predating snapshot ownership.
if 'snapshotModelKey:' not in restore:
 restore = restore.replace('restored: Boolean)', 'restored: Boolean, snapshotModelKey: Any?)')
(work/'TabRestore.kt').write_text('package io.github.sceneview.demo.demos\n' + restore + '\n')
# Older revisions kept the framing helper private. Replay either visibility verbatim.
start = re.search(r'^(?:private|internal) class EasedFraming \{', s, re.MULTILINE).start()
end = s.index('\n}\n', start) + 3
(work/'EasedFraming.kt').write_text('package io.github.sceneview.demo.demos\nimport io.github.sceneview.demo.demos.internal.DemoMath\n' + s[start:end])
# Before #5808 FramingBridge calls the three-argument retarget, which ignores
# the snap input. For the intermediate revision replay the window predicate
# and its inset-only grace period against the same sequence of frame events.
policy = b/'demos/FramingState.kt'
resize = re.search(r'^internal fun surfaceResized[^\n]+', s, re.MULTILINE)
if resize:
 adapter = policy.read_text().split('internal fun framingMode(')[0] + resize.group(0) + """
internal fun framingMode(previous: FramingState, window: IntSize, viewport: IntSize, topInset: Dp, navigationBottom: Dp): FramingState {
    val resized = surfaceResized(previous.window, window)
    val insetsChanged = previous.topInset != topInset || previous.navigationBottom != navigationBottom
    val snap = resized || (previous.framesLeft > 0 && insetsChanged)
    return FramingState(window, viewport, topInset, navigationBottom,
        if (resized) 3 else previous.framesLeft, if (snap) FramingMode.Snap else FramingMode.Ease)
}
"""
 (work/policy.name).write_text(adapter)
else:
 (work/policy.name).write_text(read_production(policy) if 'framingMode(' in s else policy.read_text())
s = read_production(b/'demos/AnimationPhysicsDemo.kt')
key_expression = re.search(r'key = ([^\n]+),\n        (?:easeContentChanges = true|modelPolicy = [^\n]+)', s).group(1)
# Compile the production key helper verbatim. Older revisions used the key inline;
# compile that exact expression as the same adapter so the current replay can test it.
key_helper = re.search(r'^internal fun animationContentKey[^\n]+', s, re.MULTILINE)
key_declaration = key_helper.group(0) if key_helper else 'internal fun animationContentKey(activeModel: Any, modelInstance: Any?): Any? = ' + key_expression
(work/'AnimationContentKey.kt').write_text('package io.github.sceneview.demo.demos\n' + key_declaration + '\n')
start = s.index('private class ScriptedCameraManipulator('); end = s.index('\n}\n', start) + 3
(work/'ScriptedCameraManipulator.kt').write_text('package io.github.sceneview.demo.demos\nimport io.github.sceneview.math.Position\nimport io.github.sceneview.math.Transform\nimport io.github.sceneview.gesture.CameraGestureDetector\nimport kotlin.math.*\n' + s[start:end])
# Replay the real home entrance progress lambda and bounds/recenter effect. Only
# Compose scheduling/Animatable are replaced with recording doubles; body is verbatim.
s = read_production(b/'demos/ModelViewerDemo.kt')
start = s.index('    LaunchedEffect(bounds, recenterGeneration, modelPresented, DemoSettings.qaMode) {')
end = s.index('\n    // Back closes', start)
effect = s[start:end]
start = s.index('                    progress = {', s.index('val cameraManipulator = remember {'))
end = s.index('\n                    fitDistance', start)
progress = s[start:end].removeprefix('                    progress = ').rstrip().removesuffix(',')
(work/'HomeEntranceFixture.kt').write_text('''package io.github.sceneview.demo.ui.viewer
object DemoSettings { var qaMode = false }
object SceneViewTokens { object Motion { fun spring() = Unit } }
const val CAMERA_ENTRANCE_MILLIS = 450
class RecordingProgress(var value: Float = 1f) {
    val writes = mutableListOf<Float>()
    fun snapTo(v: Float) { writes += v; value = v }
    fun animateTo(v: Float, spec: Unit) { writes += v; value = v }
    fun flyToOne(millis: Int, easing: Any) { writes += 1f; value = 1f }
}
class HomeEntranceFixture {
    class Home { var cameraSnapshot: Any? = null }
    val homeState: Home? = Home()
    val bounds: Any? = Any()
    var recenterGeneration = 0
    var modelPresented = false
    val fitProgress = RecordingProgress()
    val entranceProgress = RecordingProgress()
    val entranceOwner = java.util.concurrent.atomic.AtomicReference<Any?>(null)
    val manipulatorContent = java.util.concurrent.atomic.AtomicReference<Any?>(bounds)
    class Render { fun requestRender() = Unit }
    val renderInvalidator = Render()
    fun launch(block: () -> Unit) = block()
    fun LaunchedEffect(vararg keys: Any?, block: () -> Unit) = block()
    fun sourceProgress(): Float = (''' + progress + ''')()
    fun runEffect() {
''' + effect + '''
    }
}
''')
s = read_production(b/'CameraRecenter.kt')
start = s.index('class CameraRecenter {'); end = s.index('\n}\n', start) + 3
(work/'CameraRecenter.kt').write_text('package io.github.sceneview.demo\nimport androidx.compose.runtime.*\n' + s[start:end])
(work/'SteadyFrames.kt').write_text('package io.github.sceneview.demo\nfun awaitSteadyFrames() = Unit\n')
sources=[work/f for f in ['TabRestore.kt','CameraRecenter.kt','HomeEntranceFixture.kt','SteadyFrames.kt','ViewerDoubleTap.kt','ViewerOpeningMove.kt','Theme.kt','Clamp.kt','Hero.kt','Continuous.kt','Entrance.kt','EasedFraming.kt','FramingState.kt','ScriptedCameraManipulator.kt','AnimationContentKey.kt']]+[b/f for f in ['HeroOrbitFraming.kt','ui/viewer/DoubleTapPolicy.kt','demos/internal/DemoMath.kt','demos/internal/DemoSubjects.kt','demos/internal/CameraRig.kt','demos/internal/StudioCameraManipulator.kt']]
if revision:
 for i, source in enumerate(sources):
  if not source.is_absolute():
   copy = work / source.name
   copy.write_text(read_production(source))
   sources[i] = copy
 print('Production revision: ' + revision, flush=True)
t=Path('samples/android-demo/src/test/java/io/github/sceneview/demo');tests=['ui/viewer/ViewerDoubleTapRev9Test.kt','ui/viewer/ViewerDoubleTapMatrixTest.kt','ui/viewer/ViewerDoubleTapRev10Test.kt','RecenterCoverageTest.kt','EntranceCameraManipulatorRecenterTest.kt','ContinuousCameraManipulatorTest.kt','HeroOrbitResumeTest.kt','ui/viewer/ViewerOpeningMoveTest.kt','ui/viewer/DoubleTapPolicyTest.kt','ui/viewer/ViewerDoubleTapCameraTest.kt','demos/internal/CameraRigTest.kt','demos/internal/StudioCameraManipulatorTest.kt','demos/FramingStateTest.kt']
rev12 = ['ui/viewer/ViewerDoubleTapRev12Test.kt']
rev13 = ['ui/viewer/ViewerDoubleTapRev13Test.kt']
rev14 = ['ui/viewer/ViewerDoubleTapRev14Test.kt', 'ui/viewer/ViewerDoubleTapRev15Test.kt']
sources += [t/'ui/viewer/ViewerDoubleTapRev12Replay.kt'] + [t/f for f in rev12 + rev13 + rev14]
if not (args.rev12_only or args.rev13_only or args.rev14_only):
 sources += [t/f for f in tests] + [t/'demos/internal/RigSceneBounds.kt', Path(__file__).parent/'fixtures/HomeEntranceTest.kt']

def run(cmd):
 p=subprocess.run(list(map(str,cmd)),text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);print(p.stdout,flush=True)
 if p.returncode:raise SystemExit(p.returncode)
run(['java','-Xmx512m','-cp',':'.join(map(str,compiler)),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-jdk','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',':'.join(map(str,cp)),'-d',work/'classes',*sources])
print('Generated JVM sources: ' + str(work), flush=True)
# Run both suites even though the baseline matrix deliberately fails.
failed = False
for suite in ([rev14] if args.rev14_only else [rev13] if args.rev13_only else [rev12] if args.rev12_only else [rev14, rev13, rev12, tests[:3], tests[3:]]):
 command = ['java', '-Xmx128m', '-cp', ':'.join(map(str, [work/'classes', *cp])), 'org.junit.runner.JUnitCore']
 command += ['io.github.sceneview.demo.' + f.removesuffix('.kt').replace('/', '.') for f in suite]
 if suite == tests[:3]: command += ['io.github.sceneview.demo.ui.viewer.HomeEntranceTest']
 result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
 print(result.stdout, flush=True)
 failed = failed or result.returncode != 0
print('Standalone production camera/controller tests, cached dependencies; no Gradle or app build.')

sys.exit(1 if failed else 0)
