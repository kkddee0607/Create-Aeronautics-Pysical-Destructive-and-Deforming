package com.physicaldestroydeform.collision;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.function.LongPredicate;

/** IDS 1.0.16 §46.2 Geometric Lookback Separation (GLS).
 *
 * <p>Pure decision over the measured gap series of ONE Native record's witness block pair
 * (current owner-local shapes, both bodies' actual PRE poses at each instant). It replaces
 * only the single-instant PRE gap test of the DCRT path when that test fails. Everything
 * else (capture, owner, normal, witness, Region eligibility, impact budget, F/Q ledger,
 * WAL/Receipt) is unchanged and still required by the caller.</p>
 *
 * <p>Rules (all must hold):</p>
 * <ol>
 * <li>Shape: walking back from the newest instant, the first instant whose witness sections
 *     changed truncates everything older. A changed current-tick instant is UNKNOWN.</li>
 * <li>Time: the record's own tick must have at least one PRE instant, and every game tick
 *     from the separation instant to the record's tick must be present. A missing tick is
 *     UNKNOWN: absence of observation is never separation, and never proves no contact.</li>
 * <li>Separation: the newest instant with {@code gap > separation} (1/32, unchanged) is the
 *     separation instant {@code i}. It must lie inside the K=4 tick lookback and strictly
 *     after the region's last sealed credit tick (one separation pays at most once).</li>
 * <li>Hidden contact: any instant after {@code i} in an EARLIER tick with {@code gap <= 0}
 *     means the contact began before this record (possibly omitted by the Native cap);
 *     REJECTED, as IDS R3F-2.2, unless the caller proves that omission was possible (§48.2,
 *     every poll of those ticks saturated and no record of the Pair in them). The band
 *     {@code 0 < gap <= 1/32} is approach, not contact.</li>
 * <li>Approach: a conservative mean geometric closing speed must reach the existing approach
 *     speed (0.15): {@code max_j (g_j - max(0,g_cur)) / (tickEnd - t_j)} over separated instants
 *     not followed by an earlier-tick contact. The record proves contact no later than the end
 *     of its tick. Pose differences, not the Sable velocity API, so rotation is included
 *     without an angular calibration.</li>
 * <li>Contact time: a separation inside the record's own tick preceded there by a
 *     non-separated instant is ambiguous (the record carries no substep) and REJECTED.</li>
 * </ol>
 * <p>With K=4 and 20 TPS the separation instant can lie up to 4 ticks earlier, so the
 * geometric separation test alone resolves uniform approaches down to (1/32)/(4·0.05)=0.15625
 * block/s (single PRE: 0.625). The conservative mean closing then still has to reach 0.15;
 * neither number is a guaranteed approval speed.</p> */
public final class GeometricLookbackSeparation {
    private GeometricLookbackSeparation() {}
    public static final int LOOKBACK_TICKS=4;
    public static final double TICK_SECONDS=0.05;
    public static final double SEPARATION=RealFixBoundsEvidence.APPROACH_DELTA;

    public enum Status { PROVED, REJECTED, UNKNOWN }
    public enum Reason {
        PROVED_LOOKBACK, NO_INSTANTS, NO_CURRENT_TICK_PRE, SHAPE_CHANGED_CURRENT_TICK, NONFINITE_GAP,
        NO_SEPARATION_IN_LOOKBACK, SEPARATION_NOT_AFTER_LAST_CREDIT, TICK_MISSING_IN_WINDOW,
        CONTACT_BEGAN_PREVIOUS_TICK, CONTACT_TIME_AMBIGUOUS, NO_APPROACH_AFTER_SEPARATION, GEOMETRIC_CLOSING_TOO_LOW,
        /** pleaseFix2 §47.2 */ PROVED_REARM, REARM_SINGLE_TICK_SEPARATION,
        /** pleaseFix3 §48.2: proved although the contact began in an earlier tick whose Native
         * record may have been omitted by a saturated poll. */ PROVED_CAP_OMITTED_FIRST_RECORD, PROVED_REARM_CAP_OMITTED
    }
    /** One PRE instant of the same witness pair. {@code index} is the substep index. */
    public record Instant(long tick,int index,double withinTickSeconds,double gap,boolean shapeValid) {
        double seconds(){return tick*TICK_SECONDS+(Double.isFinite(withinTickSeconds)?withinTickSeconds:0);}
    }
    public record Proof(Status status,Reason reason,long separationTick,double separationGap,
                        double closestGap,double closing,int instants) {
        public boolean proved(){return status==Status.PROVED;}
        static Proof of(Status s,Reason r,int n){return new Proof(s,r,-1,Double.NaN,Double.NaN,Double.NaN,n);}
        public String brief(){return status+":"+reason+" sepTick="+separationTick+" sepGap="+separationGap
                +" closest="+closestGap+" closing="+closing+" instants="+instants;}
    }

    public static Proof evaluate(List<Instant> input,long recordTick,long lastCreditTick,double minClosing){
        return evaluate(input,recordTick,lastCreditTick,minClosing,NO_OMISSION);
    }
    /** No earlier-tick record can have been omitted: rule 4 refuses every earlier-tick contact. */
    public static final LongPredicate NO_OMISSION=t->false;
    /** pleaseFix3 (IDS 1.0.18 §48.2). {@code firstContactOmitted.test(t)} is true only when the
     * caller has positive evidence that a Native record of this Pair for a contact beginning in
     * tick {@code t} could have been omitted: every poll of the dimension from {@code t} up to the
     * record's tick was saturated, and the Pair had no record in any of those ticks. Then rule 4
     * does not refuse; every other rule (separation after the last credit, complete ticks, two-tick
     * re-arm certificate, closing measured to the END of the record's tick) still applies. */
    public static Proof evaluate(List<Instant> input,long recordTick,long lastCreditTick,double minClosing,LongPredicate firstContactOmitted){
        if(firstContactOmitted==null)firstContactOmitted=NO_OMISSION;
        if(input==null||input.isEmpty())return Proof.of(Status.UNKNOWN,Reason.NO_INSTANTS,0);
        var all=new ArrayList<Instant>();
        for(var x:input)if(x!=null&&x.tick()<=recordTick&&x.tick()>=recordTick-LOOKBACK_TICKS)all.add(x);
        all.sort(Comparator.comparingLong(Instant::tick).thenComparingInt(Instant::index));
        // 1. Shape truncation from the newest instant backwards.
        int start=0;
        for(int k=all.size()-1;k>=0;k--){
            var x=all.get(k);
            if(!x.shapeValid()){
                if(x.tick()==recordTick)return Proof.of(Status.UNKNOWN,Reason.SHAPE_CHANGED_CURRENT_TICK,all.size());
                start=k+1;break;
            }
        }
        var series=all.subList(start,all.size());
        if(series.isEmpty()||series.getLast().tick()!=recordTick)return Proof.of(Status.UNKNOWN,Reason.NO_CURRENT_TICK_PRE,series.size());
        for(var x:series)if(!Double.isFinite(x.gap()))return Proof.of(Status.UNKNOWN,Reason.NONFINITE_GAP,series.size());
        // 3. Separation instant: newest gap > 1/32.
        int i=-1;
        for(int k=series.size()-1;k>=0;k--)if(series.get(k).gap()>SEPARATION){i=k;break;}
        if(i<0)return Proof.of(Status.REJECTED,Reason.NO_SEPARATION_IN_LOOKBACK,series.size());
        var sep=series.get(i);
        if(sep.tick()<=lastCreditTick)return new Proof(Status.REJECTED,Reason.SEPARATION_NOT_AFTER_LAST_CREDIT,sep.tick(),sep.gap(),Double.NaN,Double.NaN,series.size());
        // 2. Every tick from the separation instant to the record must be observed.
        var ticks=new TreeSet<Long>();for(int k=i;k<series.size();k++)ticks.add(series.get(k).tick());
        for(long t=sep.tick();t<=recordTick;t++)if(!ticks.contains(t))
            return new Proof(Status.UNKNOWN,Reason.TICK_MISSING_IN_WINDOW,sep.tick(),sep.gap(),Double.NaN,Double.NaN,series.size());
        // A separation inside the record's own tick, preceded there by a non-separated
        // instant, leaves the contact substep ambiguous (the record carries none).
        if(sep.tick()==recordTick)for(int k=0;k<i;k++){var x=series.get(k);
            if(x.tick()==recordTick&&x.gap()<=SEPARATION)
                return new Proof(Status.REJECTED,Reason.CONTACT_TIME_AMBIGUOUS,sep.tick(),sep.gap(),x.gap(),Double.NaN,series.size());}
        if(i==series.size()-1)return new Proof(Status.REJECTED,Reason.NO_APPROACH_AFTER_SEPARATION,sep.tick(),sep.gap(),Double.NaN,Double.NaN,series.size());
        // 4. Hidden earlier contact after the separation instant.
        double closestGap=Double.POSITIVE_INFINITY,currentMin=Double.POSITIVE_INFINITY;
        boolean omitted=false;
        for(int k=i+1;k<series.size();k++){
            var x=series.get(k);
            if(x.tick()<recordTick&&x.gap()<=0){
                // The first earlier-tick contact after the separation decides; once tolerated,
                // every later earlier-tick contact belongs to the same (omitted) contact.
                if(!omitted&&!firstContactOmitted.test(x.tick()))
                    return new Proof(Status.REJECTED,Reason.CONTACT_BEGAN_PREVIOUS_TICK,sep.tick(),sep.gap(),x.gap(),Double.NaN,series.size());
                omitted=true;
            }
            closestGap=Math.min(closestGap,x.gap());
            if(x.tick()==recordTick)currentMin=Math.min(currentMin,x.gap());
        }
        // 5. Conservative mean closing: the record proves contact no later than the end of its
        // tick, so the witness pair closed from >= g_j to <= max(0, current lower bound) within
        // (tickEnd - t_j). Only instants not followed by an earlier-tick contact are used.
        double residual=Double.isFinite(currentMin)?Math.max(0,currentMin):0;
        double end=(recordTick+1)*TICK_SECONDS,closing=Double.NaN;
        for(int k=i;k>=0;k--){
            var x=series.get(k);
            if(k<i&&x.tick()<recordTick&&x.gap()<=0)break;
            double dt=end-x.seconds();
            if(dt>0&&x.gap()>SEPARATION){double c=(x.gap()-residual)/dt;if(!(closing>=c))closing=c;}
        }
        if(!Double.isFinite(closing)||closing<=0)return new Proof(Status.REJECTED,Reason.NO_APPROACH_AFTER_SEPARATION,sep.tick(),sep.gap(),closestGap,closing,series.size());
        if(!(closing>=minClosing))return new Proof(Status.REJECTED,Reason.GEOMETRIC_CLOSING_TOO_LOW,sep.tick(),sep.gap(),closestGap,closing,series.size());
        return new Proof(Status.PROVED,omitted?Reason.PROVED_CAP_OMITTED_FIRST_RECORD:Reason.PROVED_LOOKBACK,sep.tick(),sep.gap(),closestGap,closing,series.size());
    }
    /** pleaseFix2 (IDS 1.0.17 §47.2) re-arm certificate for a region that is spent or was only
     * ever observed in contact. Everything {@link #evaluate} requires, PLUS the same two-sample
     * certificate {@link DirectionalContactRegions#separated} demands for ARMED: the tick before
     * the separation tick must be present and every valid instant from its start up to the
     * separation instant must be separated ({@code gap > 1/32}). One jittering instant above
     * 1/32 can therefore never re-arm a resting contact. */
    public static Proof evaluateRearm(List<Instant> input,long recordTick,long lastCreditTick,double minClosing){
        return evaluateRearm(input,recordTick,lastCreditTick,minClosing,NO_OMISSION);
    }
    public static Proof evaluateRearm(List<Instant> input,long recordTick,long lastCreditTick,double minClosing,LongPredicate firstContactOmitted){
        var base=evaluate(input,recordTick,lastCreditTick,minClosing,firstContactOmitted);
        if(!base.proved())return base;
        long previous=base.separationTick()-1;
        if(previous<recordTick-LOOKBACK_TICKS)
            return new Proof(Status.REJECTED,Reason.REARM_SINGLE_TICK_SEPARATION,base.separationTick(),base.separationGap(),base.closestGap(),base.closing(),base.instants());
        var all=new ArrayList<Instant>();
        for(var x:input)if(x!=null&&x.tick()<=recordTick&&x.tick()>=recordTick-LOOKBACK_TICKS)all.add(x);
        all.sort(Comparator.comparingLong(Instant::tick).thenComparingInt(Instant::index));
        // the separation instant: the newest valid instant of the separation tick with gap > 1/32
        int sep=-1;
        for(int k=0;k<all.size();k++){var x=all.get(k);if(x.tick()==base.separationTick()&&x.shapeValid()&&x.gap()>SEPARATION)sep=k;}
        boolean previousSeen=false;
        for(int k=0;k<=sep;k++){
            var x=all.get(k);
            if(x.tick()<previous)continue;
            if(!x.shapeValid()||!(x.gap()>SEPARATION))
                return new Proof(Status.REJECTED,Reason.REARM_SINGLE_TICK_SEPARATION,base.separationTick(),base.separationGap(),base.closestGap(),base.closing(),base.instants());
            if(x.tick()==previous)previousSeen=true;
        }
        if(sep<0||!previousSeen)return new Proof(Status.REJECTED,Reason.REARM_SINGLE_TICK_SEPARATION,base.separationTick(),base.separationGap(),base.closestGap(),base.closing(),base.instants());
        return new Proof(Status.PROVED,base.reason()==Reason.PROVED_CAP_OMITTED_FIRST_RECORD?Reason.PROVED_REARM_CAP_OMITTED:Reason.PROVED_REARM,base.separationTick(),base.separationGap(),base.closestGap(),base.closing(),base.instants());
    }
    /** Smallest uniform closing speed the lookback can prove (diagnostic/doc value). */
    public static double theoreticalMinimumSpeed(int lookbackTicks){
        return SEPARATION/(Math.max(1,lookbackTicks)*TICK_SECONDS);
    }
}
