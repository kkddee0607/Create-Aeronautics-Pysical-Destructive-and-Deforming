package com.physicaldestroydeform.collision;

import java.util.*;

/** IDS 1.0.11 two-frame impact peak (former IDS 1.0.6 §22.3 alternative).
 *
 * <p>An approved regional Credit is parked for exactly one later frame. Native
 * records of the SAME Pair whose verified owner-local direction matches an
 * approved region may raise the event peak: {@code F_event=min(MAX_GAME_F,
 * max(F0,F1))}. The Credit is then sealed once. Records of the parking frame
 * (already in F0), support in another direction and later frames are ignored;
 * nothing is ever added to an already sealed Credit. Server thread only.</p>
 */
final class ImpactPeakCollector {
    static final int MAX_PARKED=256;
    /** One verified native record seen after parking. */
    record Sample(DirectionalContactRegions.Direction direction,double force) {}
    /** The caller's one-time seal of the (possibly raised) Credit, run with the
     * cross-owner context of the frame in which it is sealed (may be null). */
    interface Seal { void seal(GameImpactCredit.Decision decision,ForcePropagation.CrossOwnerContext crossOwner); }

    static final class Parked {
        private final GameImpactCredit.Pair pair;
        private final long parkTick;
        private final GameImpactCredit.Decision decision;
        private final List<DirectionalContactRegions.Direction> directions;
        private final Seal seal;
        private double laterPeak;
        private int laterSamples;
        private Parked(GameImpactCredit.Pair pair,long parkTick,GameImpactCredit.Decision decision,List<DirectionalContactRegions.Direction> directions,Seal seal){
            this.pair=pair;this.parkTick=parkTick;this.decision=decision;this.directions=List.copyOf(directions);this.seal=seal;
        }
        Seal seal(){return seal;}
        GameImpactCredit.Pair pair(){return pair;}
        long parkTick(){return parkTick;}
        GameImpactCredit.Decision decision(){return decision;}
        int laterSamples(){return laterSamples;}
        double firstPeak(){return decision.peakForce();}
        double peak(){return Math.min(GameImpactCredit.MAX_GAME_F,Math.max(decision.peakForce(),laterPeak));}
    }

    private final List<Parked> parked=new ArrayList<>();

    /** @return false when full; the caller then seals immediately with F0. */
    boolean park(GameImpactCredit.Pair pair,long tick,GameImpactCredit.Decision decision,List<DirectionalContactRegions.Direction> directions){
        return park(pair,tick,decision,directions,null);
    }
    boolean park(GameImpactCredit.Pair pair,long tick,GameImpactCredit.Decision decision,List<DirectionalContactRegions.Direction> directions,Seal seal){
        Objects.requireNonNull(pair);Objects.requireNonNull(directions);
        if(decision==null||!decision.credited())throw new IllegalArgumentException("only an approved Credit can be parked");
        if(parked.size()>=MAX_PARKED)return false;
        parked.add(new Parked(pair,tick,decision,directions,seal));
        return true;
    }
    /** Offers the verified records of one Pair observed at {@code tick}. Only the
     * single frame immediately after parking contributes. */
    void observe(GameImpactCredit.Pair pair,long tick,List<Sample> samples){
        if(samples==null||samples.isEmpty())return;
        for(var p:parked){
            if(!p.pair.equals(pair)||tick!=p.parkTick+1)continue;
            for(var s:samples){
                if(s==null||s.direction()==null||!Double.isFinite(s.force())||s.force()<0)continue;
                boolean same=false;
                for(var d:p.directions)if(DirectionalContactRegions.sameRegionDirection(d,s.direction())){same=true;break;}
                if(!same)continue;
                p.laterPeak=Math.max(p.laterPeak,s.force());p.laterSamples++;
            }
        }
    }
    boolean parked(GameImpactCredit.Pair pair){
        for(var p:parked)if(p.pair.equals(pair))return true;
        return false;
    }
    /** Removes and returns every Credit parked before {@code now}, in parking order. */
    List<Parked> due(long now){return due(now,null);}
    /** Same, limited to one dimension (null: every dimension). */
    List<Parked> due(long now,String dimension){
        var out=new ArrayList<Parked>();
        for(var it=parked.iterator();it.hasNext();){
            var p=it.next();
            if(p.parkTick<now&&(dimension==null||dimension.equals(p.pair.dimension()))){out.add(p);it.remove();}
        }
        return out;
    }
    int size(){return parked.size();}
    void clear(){parked.clear();}
}
