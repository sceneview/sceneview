package com.google.ar.core

/** A tracked [DepthPoint]. It sits in ARCore's package to reach the constructor. */
internal class FakeDepthPoint : DepthPoint(0L, null) {
    override fun getTrackingState() = TrackingState.TRACKING
}
