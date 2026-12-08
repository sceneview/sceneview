#!/usr/bin/env python3
"""Compile the real demo camera declarations against cached JVM dependencies, without Gradle.

Run from any directory. GRADLE_USER_HOME and ANDROID_HOME override the local defaults.
UI/Compose factories are excluded mechanically; camera bodies are unchanged. Only the theme
namespace is reduced to its real easing and duration declarations. Native input is injected
by tests. Generated sources/classes live in a unique temporary directory for inspection.
"""
from pathlib import Path
import subprocess, zipfile, sys
import os, tempfile
ROOT = Path(__file__).resolve().parents[5]
os.chdir(ROOT)
cache = Path(os.environ.get('GRADLE_USER_HOME', str(Path.home() / '.gradle-codex'))) / 'caches/modules-2/files-2.1'
work = Path(tempfile.mkdtemp(prefix='viewer-matrix-'))
def jar(group,name,version=None):
 return next((cache/group/name/(version or '')).glob('**/*.jar'))
def aar(group,name,version):
 p=next((cache/group/name/version).glob('**/*.aar'));out=work/(name+'.jar')
 with zipfile.ZipFile(p) as z:out.write_bytes(z.read('classes.jar'))
 return out
compiler=[jar('org.jetbrains.kotlin',x,'2.4.21') for x in ['kotlin-compiler-embeddable','kotlin-stdlib','kotlin-script-runtime','kotlin-reflect']]+[jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm'),jar('org.jetbrains','annotations')]
cp=[compiler[1],jar('dev.romainguy','kotlin-math-jvm','1.8.0'),jar('io.github.sceneview','sceneview-core-android','4.79.0'),aar('io.github.sceneview','sceneview','4.79.0'),aar('androidx.compose.animation','animation-core-android','1.13.0'),aar('androidx.compose.runtime','runtime-android','1.13.0'),aar('androidx.compose.ui','ui-graphics-android','1.13.0'),aar('androidx.compose.ui','ui-util-android','1.13.0'),jar('androidx.collection','collection-jvm'),jar('junit','junit','4.13.2'),jar('org.hamcrest','hamcrest-core'),Path(os.environ.get('ANDROID_HOME', str(Path.home() / 'Library/Android/sdk'))) / 'platforms/android-36/android.jar']
cp += [jar('org.jetbrains.kotlinx','kotlinx-serialization-json-jvm'), jar('org.jetbrains.kotlinx','kotlinx-serialization-core-jvm'), jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm')]
b=Path('samples/android-demo/src/main/java/io/github/sceneview/demo')
# Compile the production controller without its composable factory; the test injects a fake native camera.
s=(b/'ui/viewer/ViewerDoubleTap.kt').read_text().split('\n@Composable')[0]
s='\n'.join(l for l in s.splitlines() if not l.startswith('import androidx.compose.'))
(work/'ViewerDoubleTap.kt').write_text(s)
s=(b/'ui/viewer/ViewerOpeningMove.kt').read_text();start=s.index('object ViewerOpeningMove');end=s.index('\n@Composable',start)
imports='\n'.join(l for l in s[:start].splitlines() if l.startswith('import ') and 'DemoSettings' not in l and 'awaitSteadyFrames' not in l)
(work/'ViewerOpeningMove.kt').write_text('package io.github.sceneview.demo.ui.viewer\n'+imports+'\n'+s[start:end])
# The production easing token, with the rest of the UI theme omitted.
import re
theme = (b / 'theme/SceneViewTokens.kt').read_text()
easing = re.search(r'val expressive\s*=\s*(CubicBezierEasing\([^\n]+\))', theme).group(1)
duration = re.search(r'const val longMillis\s*=\s*(\d+)', theme).group(1)
(work/'Theme.kt').write_text('package io.github.sceneview.demo.theme\nimport androidx.compose.animation.core.CubicBezierEasing\nobject SceneViewTokens { object Ease { val expressive = '+easing+' }; object Duration { const val longMillis = '+duration+' } }\n')

s=(b/'DemoHelpers.kt').read_text();start=s.index('internal fun clampOrbitEyePitch(');end=s.index('\n}\n',start)+3
(work/'Clamp.kt').write_text('''package io.github.sceneview.demo
import io.github.sceneview.math.Position
import kotlin.math.*
'''+ '\n'.join(l for l in s.splitlines() if l.startswith('internal const val DEFAULT_') and 'ORBIT_POLAR_DEGREES' in l)+'\n'+s[start:end])
s=(b/'DemoHelpers.kt').read_text();start=s.index('class HeroOrbitCameraManipulator(');end=s.index('\n}\n',start)+3
(work/'Hero.kt').write_text('package io.github.sceneview.demo\nimport io.github.sceneview.math.Position\nimport kotlin.math.*\n'+s[start:end])
s=(b/'ContinuousCameraManipulator.kt').read_text().split('/**\n * Suspends until')[0]
s='\n'.join(l for l in s.splitlines() if not l.startswith('import androidx.compose.') and not l.startswith('import kotlinx.coroutines.'))
(work/'Continuous.kt').write_text(s)
s=(b/'DemoHelpers.kt').read_text();start=s.index('class EntranceCameraManipulator(');end=s.index('\n}\n',start)+3
(work/'Entrance.kt').write_text('package io.github.sceneview.demo\nimport io.github.sceneview.math.Position\nimport io.github.sceneview.demo.ui.viewer.ViewerOpeningMove\nimport kotlin.math.*\n'+s[start:end])
start=s.index('internal fun clampOrbitEyeHeight(');end=s.index('\n}\n',start)+3
with (work/'Clamp.kt').open('a') as f:f.write(s[start:end]+'\n'+'\n'.join(l for l in s.splitlines() if l.startswith('private const val ORBIT_HEIGHT_POLE_FRACTION') or l.startswith('const val VIEWER_') and 'ZOOM_FACTOR' in l))
# Private framing helper is compiled verbatim and accessed reflectively by the matrix.
s = (b/'demos/ModelViewerDemo.kt').read_text()
start = s.index('private class EasedFraming {'); end = s.index('\n}\n', start) + 3
(work/'EasedFraming.kt').write_text('package io.github.sceneview.demo.demos\nimport io.github.sceneview.demo.demos.internal.DemoMath\n' + s[start:end])
s = (b/'demos/AnimationPhysicsDemo.kt').read_text()
start = s.index('private class ScriptedCameraManipulator('); end = s.index('\n}\n', start) + 3
(work/'ScriptedCameraManipulator.kt').write_text('package io.github.sceneview.demo.demos\nimport io.github.sceneview.math.Position\nimport io.github.sceneview.math.Transform\nimport io.github.sceneview.gesture.CameraGestureDetector\nimport kotlin.math.*\n' + s[start:end])
sources=[work/f for f in ['ViewerDoubleTap.kt','ViewerOpeningMove.kt','Theme.kt','Clamp.kt','Hero.kt','Continuous.kt','Entrance.kt','EasedFraming.kt','ScriptedCameraManipulator.kt']]+[b/f for f in ['ui/viewer/ViewerRecenterPolicy.kt','HeroOrbitFraming.kt','ui/viewer/DoubleTapPolicy.kt','demos/internal/DemoMath.kt','demos/internal/DemoSubjects.kt','demos/internal/CameraRig.kt','demos/internal/StudioCameraManipulator.kt']]
t=Path('samples/android-demo/src/test/java/io/github/sceneview/demo');tests=['ui/viewer/ViewerDoubleTapMatrixTest.kt','EntranceCameraManipulatorRecenterTest.kt','ContinuousCameraManipulatorTest.kt','HeroOrbitResumeTest.kt','ui/viewer/ViewerOpeningMoveTest.kt','ui/viewer/DoubleTapPolicyTest.kt','ui/viewer/ViewerDoubleTapCameraTest.kt','demos/internal/CameraRigTest.kt','demos/internal/StudioCameraManipulatorTest.kt']
sources += [t/f for f in tests] + [t/'demos/internal/RigSceneBounds.kt']

def run(cmd):
 p=subprocess.run(list(map(str,cmd)),text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);print(p.stdout,flush=True)
 if p.returncode:raise SystemExit(p.returncode)
run(['java','-Xmx512m','-cp',':'.join(map(str,compiler)),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',':'.join(map(str,cp)),'-d',work/'classes',*sources])
print('Generated JVM sources: ' + str(work), flush=True)
# Run both suites even though the baseline matrix deliberately fails.
failed = False
for suite in [tests[:1], tests[1:]]:
 command = ['java', '-Xmx128m', '-cp', ':'.join(map(str, [work/'classes', *cp])), 'org.junit.runner.JUnitCore']
 command += ['io.github.sceneview.demo.' + f.removesuffix('.kt').replace('/', '.') for f in suite]
 result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
 print(result.stdout, flush=True)
 failed = failed or result.returncode != 0
print('Standalone production camera/controller tests, cached dependencies; no Gradle or app build.')

sys.exit(1 if failed else 0)
