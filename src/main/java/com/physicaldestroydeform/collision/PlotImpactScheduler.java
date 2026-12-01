package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import java.util.*;

/** IDS 1.0.11 IPC precise-evaluation budget. Server thread only.
 *
 * <p>Each Plot may start at most {@link #MAX_NEW_IMPACT_PAIRS_PER_PLOT} new
 * impact evaluations (R2/approach/gap audits) per server tick. A Plot/Plot
 * evaluation charges both Plots or neither; the World is not a Plot and has no
 * shared budget. Sustained support never asks for a slot. A refused candidate
 * keeps its ORIGINAL native evidence in a bounded queue and is evaluated later
 * with that same evidence, or it expires. It is never re-created from a later,
 * already-touching frame and never becomes an estimated impact.</p>
 */
final class PlotImpactScheduler {
    static final int MAX_NEW_IMPACT_PAIRS_PER_PLOT=5;
    static final int MAX_PENDING=64;
    /** Age (server ticks since the first observation) up to which waiting evidence is still evaluated. */
    static final int PENDING_TTL_TICKS=3;

    /** Evidence captured at the first observation. Immutable; owner generations are part of the Pair. */
    record Pending(GameImpactCredit.Pair pair,long originTick,long nativeTick,List<Contact> records,
                   List<CollisionFrame.Snapshot> pre,NativeObservationQuality quality) {
        Pending {
            Objects.requireNonNull(pair);Objects.requireNonNull(quality);
            if(records==null||records.isEmpty())throw new IllegalArgumentException("pending impact needs native evidence");
            if(!quality.pairEvidenceUsable())throw new IllegalArgumentException("pending impact needs usable pair evidence");
            if(originTick<0||nativeTick<0)throw new IllegalArgumentException("negative tick");
            records=List.copyOf(records);pre=pre==null?List.of():List.copyOf(pre);
        }
    }

    private long tick=Long.MIN_VALUE;
    private final Map<String,Integer> used=new HashMap<>();
    private final LinkedHashMap<GameImpactCredit.Pair,Pending> pending=new LinkedHashMap<>();
    private long deferred,resumed,expired,rejectedFull;

    /** Starts a server tick: resets per-Plot slots and returns evidence that aged out. */
    List<Pending> begin(long now){
        if(now!=tick){tick=now;used.clear();}
        var out=new ArrayList<Pending>();
        for(var it=pending.values().iterator();it.hasNext();){
            var p=it.next();
            if(now-p.originTick()>PENDING_TTL_TICKS){out.add(p);it.remove();}
        }
        expired+=out.size();
        return List.copyOf(out);
    }
    static boolean plot(String owner){return owner!=null&&!owner.startsWith("WORLD:");}
    int used(String owner){return used.getOrDefault(owner,0);}
    /** Both Plot sides must have a slot; on success each Plot side is charged once. */
    boolean tryAcquire(GameImpactCredit.Pair pair){
        String a=pair.a().stableKey(),b=pair.b().stableKey();
        if(plot(a)&&used(a)>=MAX_NEW_IMPACT_PAIRS_PER_PLOT)return false;
        if(plot(b)&&used(b)>=MAX_NEW_IMPACT_PAIRS_PER_PLOT)return false;
        if(plot(a))used.merge(a,1,Integer::sum);
        if(plot(b)&&!b.equals(a))used.merge(b,1,Integer::sum);
        return true;
    }
    /** Bounded: when full the newest evidence is refused (and logged by the caller), never an older one evicted. */
    boolean defer(Pending p){
        Objects.requireNonNull(p);
        if(!pending.containsKey(p.pair())&&pending.size()>=MAX_PENDING){rejectedFull++;return false;}
        var prior=pending.get(p.pair());
        // A second deferral keeps the first observation; it is not a new impact.
        pending.put(p.pair(),prior!=null&&prior.originTick()<p.originTick()?prior:p);
        deferred++;return true;
    }
    boolean hasPending(GameImpactCredit.Pair pair){return pending.containsKey(pair);}
    /** Removes and returns waiting evidence for exactly this Pair (same owner generations). */
    Pending take(GameImpactCredit.Pair pair){
        var p=pending.remove(pair);
        if(p!=null)resumed++;
        return p;
    }
    int pendingCount(){return pending.size();}
    long deferredCount(){return deferred;}
    long resumedCount(){return resumed;}
    long expiredCount(){return expired;}
    long rejectedFullCount(){return rejectedFull;}
    void clear(){used.clear();pending.clear();tick=Long.MIN_VALUE;}
    /** Owners removed or regenerated: their waiting evidence can never be spent. */
    void invalidateOwner(String owner){pending.keySet().removeIf(p->p.a().stableKey().equals(owner)||p.b().stableKey().equals(owner));}
}
