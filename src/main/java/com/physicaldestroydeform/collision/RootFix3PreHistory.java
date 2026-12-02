package com.physicaldestroydeform.collision;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/** Server-thread bounded PRE ring. Never copies block geometry or retains a Level.
 * Retains immutable pose/velocity snapshots for the current and two prior game ticks.
 * On overflow marks coverage incomplete; an incomplete ring cannot prove separation. */
final class RootFix3PreHistory {
    static final int MAX_SNAPSHOTS=2048, MAX_GAME_TICKS=3;
    private final Deque<CollisionFrame.Snapshot> frames=new ArrayDeque<>();
    private long dropped;
    void append(List<CollisionFrame.Snapshot> incoming,long now) {
        for(var frame:incoming) {
            if(frame==null||frame.phase()!=CollisionFrame.Phase.PRE_SOLVER)continue;
            frames.addLast(frame);
            if(frames.size()>MAX_SNAPSHOTS){frames.removeFirst();dropped++;}
        }
        // Game-time may not be identical in every dimension: independently
        // prune against the newest sample's own dimension/tick in window().
        // Hard ring capacity bounds memory even if dimensions accumulate.
    }
    List<CollisionFrame.Snapshot> window(String dimension,long nativeTick) {
        var out=new ArrayList<CollisionFrame.Snapshot>();
        for(var f:frames)if(dimension.equals(f.dimension())&&f.serverTick()<=nativeTick
                && f.serverTick()>nativeTick-MAX_GAME_TICKS)out.add(f);
        out.sort(Comparator.comparingLong(CollisionFrame.Snapshot::serverTick)
                .thenComparingInt(f->f.clock().index()).thenComparingLong(CollisionFrame.Snapshot::epoch));
        return List.copyOf(out);
    }
    long dropped(){return dropped;}
    int size(){return frames.size();}
    void prune(long oldestTick) {
        frames.removeIf(f->f.runtimeStamp().known() && f.runtimeStamp().captureServerTick()<oldestTick-MAX_GAME_TICKS);
    }
    void clear(){frames.clear();dropped=0;}
}
