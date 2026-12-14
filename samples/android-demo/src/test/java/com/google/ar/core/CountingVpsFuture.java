package com.google.ar.core;

/** Uses ARCore's package-private constructor to stand in for a lookup with no native handle. */
public final class CountingVpsFuture extends VpsAvailabilityFuture {
    private int cancelCalls;

    public CountingVpsFuture(Session session) {
        super(session, 0L, 0L);
    }

    public int getCancelCalls() {
        return cancelCalls;
    }

    @Override public boolean cancel() {
        cancelCalls++;
        return cancelCalls == 1;
    }

    @Override public FutureState getState() {
        return cancelCalls == 0 ? FutureState.PENDING : FutureState.CANCELLED;
    }

    @Override protected void finalize() {
        // The ARCore finalizer releases a native future even when its handle is zero.
    }
}
