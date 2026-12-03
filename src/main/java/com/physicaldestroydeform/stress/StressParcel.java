package com.physicaldestroydeform.stress;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.11): one unspent stress transfer.
 *
 * <p>Under the S2 parcel policy a share of Q that would re-enter an already planned node
 * (legacy {@code ROOT_REENTRY}/back-edge loss) is NOT dropped: it becomes a parcel that is
 * delivered once, forward, to the same parent's still unvisited receivers. A parcel has a
 * unique transfer id, is applied exactly once, never re-enters a planned node, and its Q
 * leaves the parent's own outgoing amount (so no Q is created or counted twice). Visiting is
 * still single-plan per node, so the depth/node/TTL bounds and the durable plan format are
 * unchanged.</p> */
public record StressParcel(String origin,StressPropagation.Cell source,StressPropagation.Cell target,
                           long transferId,double remainingQ,int depth) {
    public StressParcel {
        Objects.requireNonNull(source);Objects.requireNonNull(target);
        if(origin==null)origin="";
        if(transferId<=0||!Double.isFinite(remainingQ)||remainingQ<0||depth<0)throw new IllegalArgumentException("invalid stress parcel");
    }
    /** Per-session once-only receipt of parcel ids (bounded by the session node budget). */
    public static final class Ledger {
        private final Set<Long> applied=new HashSet<>();
        private long next=1;private double deliveredQ;private int parcels;
        long nextId(){return next++;}
        /** False when this id was already applied: the same Q is never consumed twice. */
        boolean accept(StressParcel p){
            if(!applied.add(p.transferId()))return false;
            deliveredQ+=p.remainingQ();parcels++;return true;
        }
        public double deliveredQ(){return deliveredQ;}
        public int parcels(){return parcels;}
    }
}
