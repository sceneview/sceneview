package io.github.sceneview.ar;

import android.view.MotionEvent;
import io.github.sceneview.collision.HitResult;
import io.github.sceneview.gesture.GestureDetector;
import io.github.sceneview.gesture.SceneTouchDispatcher;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.functions.Function2;

// Package access lets the AR artifact share the internal dispatcher without adding an SDK API.
final class ARTouchDispatcher {
    static Function1<MotionEvent, Unit> create(
            GestureDetector gestures,
            Function1<MotionEvent, HitResult> hitTest,
            Function2<MotionEvent, HitResult, Boolean> onTouchEvent) {
        return new SceneTouchDispatcher(gestures, hitTest, onTouchEvent, null);
    }
}
