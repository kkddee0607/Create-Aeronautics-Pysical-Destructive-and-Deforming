package com.physicaldestroydeform.collision;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Collision-shape change clock for the continuous PRE proof.
 *
 * <p>rootFix3-fix: a single global epoch made EVERY unrelated block change (crops,
 * fluids, redstone, a player building elsewhere) invalidate all PRE history, and it
 * could not see a change made after the last PRE but before the witness shapes were
 * read. Now every server block transition advances one global sequence and stamps
 * the 16x16x16 section that contains the block. A snapshot keeps the sequence at
 * capture; a witness cell is comparable with that snapshot only when its section was
 * not stamped later ({@link #changedSince}). The check is made against the CURRENT
 * shapes, so a change between the PRE and the read is caught.</p>
 *
 * <p>Bounded: when a dimension table is full (or a stamp fails) the table is cleared
 * and the clear point remembered, which makes every older snapshot "changed" - never
 * "unchanged". Other mods' non-block/solver collider mutations are NOT covered:
 * those require a native shape-generation contract (UNVERIFIED) before EXPERIMENTAL.</p>
 */
public final class RootFix3ShapeRevision {
    static final int MAX_SECTIONS_PER_DIMENSION=65536,MAX_DIMENSIONS=64;
    private static final AtomicLong CHANGES = new AtomicLong(1);
    private static final AtomicLong RESET = new AtomicLong(0);
    private static final ConcurrentHashMap<String,ConcurrentHashMap<Long,Long>> SECTIONS=new ConcurrentHashMap<>();
    private RootFix3ShapeRevision() {}
    /** Capture sequence: a snapshot taken now is unchanged for every cell until a later stamp. */
    public static long current() { return CHANGES.get(); }
    /** Change of unknown position: conservatively invalidates every older snapshot. */
    public static void changed() { reset(); }
    /** Successful block transition at (x,y,z) in {@code dimension}. Never throws. */
    public static void changed(String dimension,int x,int y,int z){
        if(dimension==null){reset();return;}
        try{
            long seq=CHANGES.incrementAndGet();
            var map=SECTIONS.get(dimension);
            if(map==null){
                if(SECTIONS.size()>=MAX_DIMENSIONS){reset();return;}
                map=SECTIONS.computeIfAbsent(dimension,k->new ConcurrentHashMap<>());
            }
            long key=sectionKey(x,y,z);
            if(map.size()>=MAX_SECTIONS_PER_DIMENSION&&!map.containsKey(key)){reset();return;}
            map.merge(key,seq,Math::max);
        }catch(RuntimeException failed){reset();}
    }
    /** True when the block's section changed after {@code revision}, the table was
     * cleared after it, or the revision is unknown (negative). */
    public static boolean changedSince(String dimension,int x,int y,int z,long revision){
        if(revision<0||dimension==null)return true;
        if(RESET.get()>revision)return true;
        var map=SECTIONS.get(dimension);
        if(map==null)return false;
        Long stamped=map.get(sectionKey(x,y,z));
        return stamped!=null&&stamped>revision;
    }
    /** Same bit budget as Minecraft's SectionPos (x/z 22 bits, y 20 bits). */
    static long sectionKey(int x,int y,int z){
        long sx=x>>4,sy=y>>4,sz=z>>4;
        return ((sx&0x3FFFFFL)<<42)|((sz&0x3FFFFFL)<<20)|(sy&0xFFFFFL);
    }
    private static void reset(){
        long seq=CHANGES.incrementAndGet();
        SECTIONS.clear();
        RESET.accumulateAndGet(seq,Math::max);
    }
    static int dimensions(){return SECTIONS.size();}
}
