package com.physicaldestroydeform.collision;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Server-thread bounded PRE ring. Never copies block geometry or retains a Level.
 * Retains immutable pose/velocity snapshots for the current and two prior game ticks.
 * On overflow marks coverage incomplete; an incomplete ring cannot prove separation.
 *
 * <p>rootFix3-fix: retention covers the Plot-budget pending TTL (a deferred first
 * impact is evaluated with its ORIGINAL tick and still needs that tick's previous
 * PRE), and an overflow only invalidates windows that contain a dropped tick instead
 * of disabling the proof for the rest of the session.</p> */
final class RootFix3PreHistory {
    static final int MAX_SNAPSHOTS=2048, MAX_GAME_TICKS=3;
    /** Window lookback (3) plus the Plot-budget pending TTL. */
    static final int RETAIN_TICKS=MAX_GAME_TICKS+PlotImpactScheduler.PENDING_TTL_TICKS;
    /** pleaseFix (IDS 1.0.16 §46.2): the GLS window is the record tick plus K prior ticks;
     * a deferred first impact is evaluated with its original tick, so the pending TTL is kept too. */
    static final int GLS_WINDOW_TICKS=GeometricLookbackSeparation.LOOKBACK_TICKS+1;
    static final int HISTORY_RETAIN_TICKS=Math.max(RETAIN_TICKS,GLS_WINDOW_TICKS+PlotImpactScheduler.PENDING_TTL_TICKS);
    private final Deque<CollisionFrame.Snapshot> frames=new ArrayDeque<>();
    private final Map<String,Long> lastDroppedTick=new HashMap<>();
    private long dropped;
    void append(List<CollisionFrame.Snapshot> incoming,long now) {
        for(var frame:incoming) {
            if(frame==null||frame.phase()!=CollisionFrame.Phase.PRE_SOLVER)continue;
            frames.addLast(frame);
            if(frames.size()>MAX_SNAPSHOTS){
                var lost=frames.removeFirst();dropped++;
                if(lost.dimension()!=null)lastDroppedTick.merge(lost.dimension(),lost.serverTick(),Math::max);
            }
        }
    }
    List<CollisionFrame.Snapshot> window(String dimension,long nativeTick) {
        var out=new ArrayList<CollisionFrame.Snapshot>();
        for(var f:frames)if(dimension.equals(f.dimension())&&f.serverTick()<=nativeTick
                && f.serverTick()>nativeTick-MAX_GAME_TICKS)out.add(f);
        out.sort(Comparator.comparingLong(CollisionFrame.Snapshot::serverTick)
                .thenComparingInt(f->f.clock().index()).thenComparingLong(CollisionFrame.Snapshot::epoch));
        return List.copyOf(out);
    }
    /** pleaseFix GLS: PRE snapshots of the record tick and the K prior ticks, ordered by
     * tick, substep and epoch. Empty when unavailable; never synthesized. */
    List<CollisionFrame.Snapshot> lookback(String dimension,long nativeTick) {
        var out=new ArrayList<CollisionFrame.Snapshot>();
        for(var f:frames)if(dimension.equals(f.dimension())&&f.serverTick()<=nativeTick
                && f.serverTick()>nativeTick-GLS_WINDOW_TICKS)out.add(f);
        out.sort(Comparator.comparingLong(CollisionFrame.Snapshot::serverTick)
                .thenComparingInt(f->f.clock().index()).thenComparingLong(CollisionFrame.Snapshot::epoch));
        return List.copyOf(out);
    }
    /** True when a snapshot of this dimension inside the GLS window was dropped. */
    boolean lookbackIncomplete(String dimension,long nativeTick){
        Long lost=lastDroppedTick.get(dimension);
        return lost!=null&&lost>nativeTick-GLS_WINDOW_TICKS;
    }
    /** True when a snapshot of this dimension inside the proof window was dropped. */
    boolean windowIncomplete(String dimension,long nativeTick){
        Long lost=lastDroppedTick.get(dimension);
        return lost!=null&&lost>nativeTick-MAX_GAME_TICKS;
    }
    long dropped(){return dropped;}
    int size(){return frames.size();}
    void prune(long oldestTick) {
        // Some valid PRE snapshots have an UNKNOWN runtime stamp.  Their
        // Snapshot.serverTick is still the captured tick: retain for the same
        // pending-credit window, then discard.  Otherwise UNKNOWN snapshots
        // remain until ring overflow and evict fresh, usable history.
        frames.removeIf(f->(f.runtimeStamp().known()
                ?f.runtimeStamp().captureServerTick():f.serverTick())<oldestTick-HISTORY_RETAIN_TICKS);
        lastDroppedTick.entrySet().removeIf(e->e.getValue()<=oldestTick-HISTORY_RETAIN_TICKS-Math.max(MAX_GAME_TICKS,GLS_WINDOW_TICKS));
    }
    void clear(){frames.clear();lastDroppedTick.clear();dropped=0;}
}
