package com.physicaldestroydeform.collision;

import java.util.*;
import static com.physicaldestroydeform.collision.FrameMath.Vec;

/** Bounded, server-thread Pair-local observation history. Direction is not
 * collision authority: callers must separately prove R2 and approach/gap.
 * Spatial probes preserve latches; only verified surface/gap can admit a new track. */
final class DirectionalContactRegions {
    static final int MAX_TRACKS=16, MAX_WITNESSES=2048;
    private static final double ENTER=Math.cos(Math.toRadians(30)), KEEP=Math.cos(Math.toRadians(40));
    /** The 30° "same contact direction" tolerance, shared with the §48.1 normal-axis gap. */
    static final double ENTER_COS=ENTER;
    record Direction(Vec a,Vec b) {
        Direction {a=a.unit();b=b.unit();}
        boolean near(Direction other,double cos){return a.dot(other.a)>=cos-1e-12&&b.dot(other.b)>=cos-1e-12;}
    }
    record WorldFootprint(String owner,Vec inward,double plane,List<GameImpactCredit.Target> targets) {}
    enum Phase { UNKNOWN, ARMED, OBSERVED_UNSPENT, PENDING_GRANT, ACTIVE_SPENT, COOLING }
    static final class Track {
        final long id;
        final Direction anchor;
        Phase phase=Phase.UNKNOWN;
        boolean observed,consumed,retry;
        long pendingTick=-1;
        long lastSeen=-1,lastGap=-1,lastCredit=-1,ambiguousTick=-1;
        int gaps;
        /** rootFix-rogFix diagnostics only: consecutive unproved local-gap attempts. */
        int gapMisses;
        WorldFootprint footprint;
        DcrtSpatialFootprint.Probe probe;
        DcrtSpatialFootprint.Surface surface;
        Track(long id,Direction direction){this.id=id;anchor=direction;}
    }
    private final List<Track> tracks=new ArrayList<>();
    private long sequence;
    List<Track> tracks(){return Collections.unmodifiableList(tracks);}
    /** Complete-link, deterministic direction partitions. A chain cannot join
     * two incompatible directions. No unbounded search over the native feed. */
    static List<List<Integer>> cluster(List<Direction> directions){
        if(directions.size()>MAX_WITNESSES)return List.of();
        List<List<Integer>> out=new ArrayList<>();
        // Preserve native order within a group; sort group anchors deterministically.
        List<Integer> order=new ArrayList<>();for(int i=0;i<directions.size();i++)if(directions.get(i)!=null)order.add(i);
        order.sort(Comparator.comparingDouble((Integer i)->directions.get(i).a.x())
                .thenComparingDouble(i->directions.get(i).a.y()).thenComparingDouble(i->directions.get(i).a.z())
                .thenComparingDouble(i->directions.get(i).b.x()).thenComparingDouble(i->directions.get(i).b.y()).thenComparingDouble(i->directions.get(i).b.z()));
        var assigned=new HashMap<Direction,List<Integer>>();
        var distinct=new IdentityHashMap<List<Integer>,Set<Direction>>();int work=0;
        for(int i:order){
            var direction=directions.get(i);var existing=assigned.get(direction);
            if(existing!=null){existing.add(i);continue;}
            List<Integer> match=null;
            for(var g:out){boolean compatible=true;for(var d:distinct.get(g)){if(++work>262144)return List.of();if(!direction.near(d,ENTER)){compatible=false;break;}}
                if(compatible){match=g;break;}}
            if(match==null){if(out.size()>=MAX_TRACKS)return List.of();match=new ArrayList<>();out.add(match);distinct.put(match,new HashSet<>());}
            match.add(i);distinct.get(match).add(direction);assigned.put(direction,match);
        }
        for(var group:out)group.sort(Integer::compareTo);
        return out;
    }
    Track observe(Direction d,long tick,boolean complete,boolean fullPairArmed){
        if(!complete||d==null){for(var track:tracks)unknown(track,tick);return null;}
        Track match=null;
        for(var track:tracks)if(track.anchor.near(d,KEEP)){
            if(match!=null){match.ambiguousTick=tick;track.ambiguousTick=tick;unknown(match,tick);unknown(track,tick);return null;}
            match=track;
        }
        if(match==null){if(tracks.size()>=MAX_TRACKS)return null;match=new Track(++sequence,d);tracks.add(match);}
        if(match.lastSeen==tick){match.ambiguousTick=tick;unknown(match,tick);return null;}
        match.lastSeen=tick;
        if(fullPairArmed)match.phase=Phase.ARMED;
        return match;
    }
    // A verified full-Pair clearance is the one circumstance in which old
    // spatial IDs may be retired. The sequence and issued ledger are preserved.
    void resetForFullPair(){if(tracks.stream().noneMatch(t->t.pendingTick>=0))tracks.clear();}
    Track newTrack(Direction d,long tick,boolean fullPairArmed){
        if(tracks.size()>=MAX_TRACKS)return null;
        var t=new Track(++sequence,d);tracks.add(t);touch(t,tick,fullPairArmed);return t;
    }
    boolean touch(Track t,long tick,boolean fullPairArmed){
        if(t.pendingTick>=0||t.lastSeen==tick){t.ambiguousTick=tick;unknown(t,tick);return false;}
        t.lastSeen=tick;if(fullPairArmed)t.phase=Phase.ARMED;return true;
    }
    boolean directionMatches(Track t,Direction d){return t.anchor.near(d,KEEP);}
    /** Same owner-local region tolerance as an existing track (40°). Routing only, never authority. */
    static boolean sameRegionDirection(Direction region,Direction observed){
        return region!=null&&observed!=null&&region.near(observed,KEEP);
    }
    /** Read-only: does any existing region keep this direction? Never creates a track. */
    boolean knownDirection(Direction d){
        if(d==null)return false;
        for(var t:tracks)if(t.anchor.near(d,KEEP))return true;
        return false;
    }
    boolean eligible(Track t,boolean independentPreGap,boolean fullPairArmed){
        if(t==null||t.ambiguousTick==t.lastSeen)return false;
        return t.pendingTick<0&&(fullPairArmed||t.phase==Phase.ARMED||
                (independentPreGap&&(t.retry||!t.observed&&!t.consumed)));
    }
    void contact(Track t,boolean authorized){
        if(t==null)return;
        if(authorized){reserve(t);finish(t,t.lastSeen,true);}
        else observed(t,false);
    }
    void observed(Track t,boolean retryCandidate){
        if(t==null||t.pendingTick>=0)return;
        t.observed=true;t.retry=retryCandidate;t.gaps=0;t.lastGap=-1;
        t.phase=t.consumed&&!retryCandidate?Phase.ACTIVE_SPENT:Phase.OBSERVED_UNSPENT;
    }
    void reserve(Track t){
        if(t==null||t.pendingTick>=0)throw new IllegalStateException("regional reservation already pending");
        t.observed=true;t.pendingTick=t.lastSeen;t.phase=Phase.PENDING_GRANT;
        t.gaps=0;t.lastGap=-1;
    }
    void finish(Track t,long tick,boolean sealed){
        if(t==null||t.pendingTick!=tick)return;
        t.pendingTick=-1;t.retry=!sealed;
        if(sealed){t.consumed=true;t.lastCredit=tick;t.phase=Phase.ACTIVE_SPENT;}
        else t.phase=Phase.OBSERVED_UNSPENT;
    }
    void separated(Track t,long tick){
        if(t==null||t.pendingTick>=0||tick<=t.lastSeen||tick<=t.lastGap)return;
        t.gaps=t.lastGap==tick-1?Math.min(2,t.gaps+1):1;t.lastGap=tick;
        t.phase=t.gaps>=2?Phase.ARMED:Phase.COOLING;
    }
    void unknown(Track t,long tick){
        if(t==null)return;
        t.phase=Phase.UNKNOWN;t.retry=false;t.gaps=0;t.lastGap=-1;
        // Last verified geometry remains a conservative routing hint only.
        // It must be revalidated in the current capture for any disjoint proof.
        // Unknown samples cannot fabricate first-observation authorization.
        t.observed=true;
    }
    /** pleaseFix (IDS 1.0.16 §46.3): an unroutable record may belong to this region. The region
     * is withheld for this tick and its consecutive-gap chain is broken (a touch cannot be ruled
     * out), but its phase/latches are NOT erased: any later grant still needs a fresh geometric
     * separation proof (PRE gap or GLS) and the existing approach and impact budget. A pending
     * reservation is never altered. */
    void isolate(Track t,long tick){
        if(t==null)return;
        t.ambiguousTick=tick;
        if(t.pendingTick>=0)return;
        t.gaps=0;t.lastGap=-1;t.observed=true;
    }
    /** pleaseFix2 (IDS 1.0.17 §47.1): several old regions of one direction that a single Native
     * record may belong to are, physically, one contact spot whose identity can no longer be
     * told apart. Isolating them every tick (1.0.16) withholds that spot forever; in game 95% of
     * all region verdicts were this deadlock (a region last seen 1,700 ticks earlier kept a
     * live one unroutable). They are merged into the most recently seen one with the MOST
     * conservative latch: consumed if any was consumed, the latest credit tick, and a fresh
     * observation (no gap chain) unless every one was ARMED. A merge can therefore only remove
     * authority, never create it; a later grant still needs a new separation proof (local gap,
     * PRE gap or GLS) after {@code lastCredit}. A pending reservation is never merged.
     * @return the surviving track, or {@code null} when nothing was merged */
    Track merge(List<Track> candidates,long tick){
        if(candidates==null||candidates.size()<2)return null;
        for(var t:candidates)if(t==null||t.pendingTick>=0||!tracks.contains(t))return null;
        Track survivor=candidates.getFirst();
        for(var t:candidates)if(t.lastSeen>survivor.lastSeen||t.lastSeen==survivor.lastSeen&&t.id<survivor.id)survivor=t;
        boolean allArmed=true,consumed=false;long lastCredit=-1;
        for(var t:candidates){allArmed&=t.phase==Phase.ARMED;consumed|=t.consumed;lastCredit=Math.max(lastCredit,t.lastCredit);}
        for(var t:candidates)if(t!=survivor)tracks.remove(t);
        survivor.consumed=consumed;survivor.lastCredit=lastCredit;survivor.retry=false;survivor.observed=true;
        // A multi-region union is never a local world-clearance footprint.
        survivor.footprint=null;
        if(!allArmed){survivor.gaps=0;survivor.lastGap=-1;survivor.phase=consumed?Phase.ACTIVE_SPENT:Phase.OBSERVED_UNSPENT;}
        return survivor;
    }
    boolean alive(Track t){return t!=null&&tracks.contains(t);}
    void fullSeparation(long tick){for(var t:tracks)separated(t,tick);}
    /** Missing native coverage is not a refutation of a current independent
     * positive endpoint proof. Unproved samples still break the gap chain. */
    void noteObservationIncomplete(Track t,long tick){
        if(t!=null&&t.lastGap==tick&&(t.phase==Phase.COOLING||t.phase==Phase.ARMED))return;
        unknown(t,tick);
    }
    void incomplete(long tick){incompleteExcept(tick,Set.of());}
    /** Only tracks scheduled for a fresh, independent same-tick gap check are
     * exempt. The caller must resolve each request, including budget failure.
     * This does not make missing observations complete or authorize any F. */
    void incompleteExcept(long tick,Set<Track> pendingGap){for(var t:tracks){
        if(pendingGap.contains(t))continue;
        // A transport failure cannot spend a credit. Retain only the possibility
        // of a new, independently proved approach for an unspent region.
        boolean retry=!t.consumed&&t.pendingTick<0&&(t.retry||t.phase==Phase.ARMED);
        unknown(t,tick);t.retry=retry;
    }}
}
