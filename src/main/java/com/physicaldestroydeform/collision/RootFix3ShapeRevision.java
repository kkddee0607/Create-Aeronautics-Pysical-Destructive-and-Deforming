package com.physicaldestroydeform.collision;

import java.util.concurrent.atomic.AtomicLong;

/** Deliberately conservative global collision-shape invalidation epoch.
 * Every real LevelChunk block transition invalidates all older PRE geometry.
 * This may reject safe impacts but can never assume an unobserved old shape.
 * Other mods' non-block/solver collider mutations are NOT covered: those
 * require a separate native shape-generation contract before EXPERIMENTAL use. */
public final class RootFix3ShapeRevision {
    private static final AtomicLong CHANGES = new AtomicLong(1);
    private RootFix3ShapeRevision() {}
    public static long current() { return CHANGES.get(); }
    public static void changed() { CHANGES.incrementAndGet(); }
}
