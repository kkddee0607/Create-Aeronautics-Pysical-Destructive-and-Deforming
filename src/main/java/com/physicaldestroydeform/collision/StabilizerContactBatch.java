package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** PDD 0.6.1-stabilizerFix (IDS 1.0.13 §43.4): bounded, order-independent evaluation of a
 * Pair's Native records by independent contact region.
 *
 * <ul>
 *   <li>The NUMBER of Native records is no longer a reason to refuse a Pair (the legacy
 *       16-record cap). Exact duplicates are merged; independent records are not.</li>
 *   <li>Records are evaluated in a canonical order, so the Pair result never depends on
 *       Sable's array order.</li>
 *   <li>Work is bounded by per-tick record-probe and shape-cell budgets. When a budget runs
 *       out, the verified results so far are kept and only the unevaluated records wait
 *       in a bounded continuation keyed by the ORIGINAL Pair/native tick; a later evaluation
 *       of the same evidence resumes there instead of re-probing everything. An expired
 *       continuation is dropped, never re-read as a current collision.</li>
 *   <li>Aggregation is order independent: one approved region is never overwritten by an
 *       invalid or uncertain record of another region.</li>
 * </ul>
 * Pure bookkeeping; the probing itself stays in {@link RootFix3Evaluator}. Server thread. */
final class StabilizerContactBatch {
    /** Per-tick independent work (record probes) and per-Pair share of it. */
    static final int MAX_RECORD_PROBES_PER_TICK=256, MAX_RECORD_PROBES_PER_PAIR=NativeCollisionTelemetryCap.CAP;
    /** Shape cells: per Pair (raised from the legacy 128, bounded by the unchanged tick cap 512). */
    static final int MAX_CELLS_PER_PAIR=256;
    static final int MAX_CONTINUATIONS=64;
    /** Continuations live as long as the PRE ring keeps the original tick's window. */
    static final long CONTINUATION_TTL_TICKS=RootFix3PreHistory.RETAIN_TICKS;

    /** Local view of the unchanged Sable 100-record observation cap (never modified here). */
    static final class NativeCollisionTelemetryCap {static final int CAP=com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.NATIVE_EFFECT_MAX_RECORDS;}

    /** Result of one record: its region decision, or the reason it has none. */
    record RecordResult(Contact record,RootFix3Continuity.Key region,RootFix3Continuity.Decision decision,
                        RootFix3Continuity.Verdict verdict,String reason) {
        static RecordResult invalid(Contact c,String reason){return new RecordResult(c,null,null,RootFix3Continuity.Verdict.UNCERTAIN,reason);}
        static RecordResult decided(Contact c,RootFix3Continuity.Key key,RootFix3Continuity.Decision d){
            return new RecordResult(c,key,d,d.verdict(),d.reason().name());
        }
    }
    record Aggregate(RootFix3Continuity.Verdict verdict,String reason,int evaluated,int pending,int approvedRegions,
                     int rejectedRegions,int uncertainRegions,int regions) {}

    /** Exact duplicates (same ids, points, normals, tick) carry no independent information:
     * keep one with the largest scalar. Independent records are never merged. */
    static List<Contact> deduplicateRecords(List<Contact> records){
        if(records==null)return List.of();
        var unique=new LinkedHashMap<List<Object>,Contact>();
        for(var c:records){
            if(c==null)continue;
            var key=java.util.Arrays.<Object>asList(c.idA(),c.idB(),c.serverTick(),c.dimension(),
                    c.ax(),c.ay(),c.az(),c.bx(),c.by(),c.bz(),c.contactAX(),c.contactAY(),c.contactAZ(),c.contactBX(),c.contactBY(),c.contactBZ(),
                    c.frameA(),c.frameB(),c.capSaturated(),c.runtimeStamp(),c.pollId());
            unique.merge(key,c,(a,b)->b.rawImpactScalar()>a.rawImpactScalar()?b:a);
        }
        return List.copyOf(unique.values());
    }
    /** Canonical evaluation order: strongest scalar first, then geometry. Independent of the
     * Sable array order; ties on every field are exact duplicates already removed. */
    static final Comparator<Contact> CANONICAL=Comparator.comparingDouble((Contact c)->-c.rawImpactScalar())
            .thenComparingInt(Contact::idA).thenComparingInt(Contact::idB)
            .thenComparingDouble(Contact::contactAX).thenComparingDouble(Contact::contactAY).thenComparingDouble(Contact::contactAZ)
            .thenComparingDouble(Contact::contactBX).thenComparingDouble(Contact::contactBY).thenComparingDouble(Contact::contactBZ)
            .thenComparingDouble(Contact::ax).thenComparingDouble(Contact::ay).thenComparingDouble(Contact::az)
            .thenComparingDouble(Contact::bx).thenComparingDouble(Contact::by).thenComparingDouble(Contact::bz)
            .thenComparingLong(Contact::serverTick).thenComparing(c->String.valueOf(c.dimension()))
            .thenComparingLong(Contact::pollId).thenComparingLong(Contact::captureServerTick)
            .thenComparing(c->String.valueOf(c.frameA())).thenComparing(c->String.valueOf(c.frameB()))
            .thenComparing(Contact::capSaturated);
    static List<Contact> canonical(List<Contact> records){
        var out=new ArrayList<>(deduplicateRecords(records));out.sort(CANONICAL);return List.copyOf(out);
    }

    /** Order-independent Pair result from every record result plus the unevaluated count.
     * APPROVED if any region is approved (only those records ever get a permit);
     * otherwise remaining work makes it BUDGET_EXHAUSTED (resumable), then UNCERTAIN, then REJECTED. */
    static Aggregate aggregate(List<RecordResult> results,int pending){
        var regions=new LinkedHashMap<Object,RootFix3Continuity.Verdict>();
        String firstUncertain=null,firstRejected=null;int evaluated=0;
        var ordered=new ArrayList<>(results);
        ordered.sort(Comparator.comparing(RecordResult::record,CANONICAL));
        for(var r:ordered){
            evaluated++;
            Object key=r.region()!=null?r.region():r.record();
            regions.merge(key,r.verdict(),StabilizerContactBatch::stronger);
            if(r.verdict()==RootFix3Continuity.Verdict.REJECTED){if(firstRejected==null)firstRejected=r.reason();}
            else if(r.verdict()!=RootFix3Continuity.Verdict.APPROVED){if(firstUncertain==null)firstUncertain=r.reason();}
        }
        int approved=0,rejected=0,uncertain=0;
        for(var v:regions.values())switch(v){
            case APPROVED -> approved++;
            case REJECTED -> rejected++;
            default -> uncertain++;
        }
        RootFix3Continuity.Verdict verdict;String reason;
        if(approved>0){verdict=RootFix3Continuity.Verdict.APPROVED;reason="NEW_APPROVED";}
        else if(pending>0){verdict=RootFix3Continuity.Verdict.BUDGET_EXHAUSTED;reason="STABILIZER_REGION_WORK_PENDING";}
        else if(uncertain>0){verdict=RootFix3Continuity.Verdict.UNCERTAIN;reason=firstUncertain==null?"CONFLICTING_REGION_EVIDENCE":firstUncertain;}
        else if(rejected>0){verdict=RootFix3Continuity.Verdict.REJECTED;reason=firstRejected;}
        else {verdict=RootFix3Continuity.Verdict.UNCERTAIN;reason="NO_NATIVE_RECORD";}
        return new Aggregate(verdict,reason,evaluated,pending,approved,rejected,uncertain,regions.size());
    }
    static Map<RootFix3Continuity.Key,RootFix3Continuity.Verdict> regionVerdicts(List<RecordResult> results){
        var out=new LinkedHashMap<RootFix3Continuity.Key,RootFix3Continuity.Verdict>();
        for(var r:results)if(r.region()!=null)out.merge(r.region(),r.verdict(),StabilizerContactBatch::stronger);
        return out;
    }
    /** Apply the same regional conflict resolution to the permits, not merely the Pair summary. */
    static Map<Contact,RootFix3Continuity.Decision> permittedDecisions(List<RecordResult> results){
        var groups=regionVerdicts(results);var out=new LinkedHashMap<Contact,RootFix3Continuity.Decision>();
        for(var r:results)if(r.decision()!=null){
            var d=r.decision();
            if(groups.get(r.region())!=RootFix3Continuity.Verdict.APPROVED&&d.approved())
                d=RootFix3Continuity.Decision.status(RootFix3Continuity.Verdict.UNCERTAIN,RootFix3Continuity.Reason.CONTACT_TIME_AMBIGUOUS,List.of());
            out.put(r.record(),d);
        }
        return out;
    }
    /** Within ONE region, contradicting record evidence withholds the region. */
    private static RootFix3Continuity.Verdict stronger(RootFix3Continuity.Verdict a,RootFix3Continuity.Verdict b){
        if(a==b)return a;
        if(a==RootFix3Continuity.Verdict.APPROVED||b==RootFix3Continuity.Verdict.APPROVED)return RootFix3Continuity.Verdict.UNCERTAIN;
        if(a==RootFix3Continuity.Verdict.REJECTED)return b;
        if(b==RootFix3Continuity.Verdict.REJECTED)return a;
        return RootFix3Continuity.Verdict.UNCERTAIN;
    }

    // ------------------------------------------------------------ continuation
    record ContinuationKey(GameImpactCredit.Pair pair,long nativeTick) {}
    static final class Continuation {
        final long created;final List<Contact> canonical;final Map<Contact,RecordResult> done=new LinkedHashMap<>();
        final Map<Contact,RootFix3Evaluator.Outcome> outcomes=new LinkedHashMap<>();
        long revision=RootFix3ShapeRevision.current();
        Continuation(long created,List<Contact> canonical){this.created=created;this.canonical=canonical;}
        List<Contact> remaining(){var out=new ArrayList<Contact>();for(var c:canonical)if(!done.containsKey(c))out.add(c);return out;}
    }
    private final LinkedHashMap<ContinuationKey,Continuation> continuations=new LinkedHashMap<>();
    private final Map<String,Long> counters=new HashMap<>();
    private int tickProbes;private long tick=Long.MIN_VALUE;

    void begin(long now){
        if(now==tick)return;
        tick=now;tickProbes=0;
        continuations.entrySet().removeIf(e->{boolean old=now-e.getValue().created>CONTINUATION_TTL_TICKS;if(old)count("CONTINUATION_EXPIRED");return old;});
    }
    /** Start or resume the evaluation of one Pair's evidence. The record list of a resumed
     * continuation is the ORIGINAL canonical list; a different list for the same key restarts. */
    Continuation open(GameImpactCredit.Pair pair,long nativeTick,List<Contact> records,long now){
        var key=new ContinuationKey(pair,nativeTick);
        var canonical=canonical(records);
        var old=continuations.remove(key);
        if(old!=null&&old.canonical.equals(canonical)){
            if(old.revision!=RootFix3ShapeRevision.current())for(var c:new ArrayList<>(old.done.keySet())){
                boolean changed=false;
                for(boolean a:new boolean[]{true,false}){
                    var point=SableConsumerTargets.candidate(c,a);
                    if(point==null){changed=true;break;}
                    for(var pos:SableConsumerTargets.cells(point))if(RootFix3ShapeRevision.changedSince(pair.dimension(),pos.getX(),pos.getY(),pos.getZ(),old.revision)){changed=true;break;}
                }
                if(changed){old.done.remove(c);old.outcomes.remove(c);count("CONTINUATION_SHAPE_REAUDIT");}
            }
            old.revision=RootFix3ShapeRevision.current();count("CONTINUATION_RESUMED");return old;
        }
        return new Continuation(now,canonical);
    }
    /** Keeps an unfinished evaluation; bounded (oldest dropped). */
    void park(GameImpactCredit.Pair pair,long nativeTick,Continuation c){
        if(c==null||c.remaining().isEmpty())return;
        if(continuations.size()>=MAX_CONTINUATIONS){var it=continuations.keySet().iterator();it.next();it.remove();count("CONTINUATION_EVICTED");}
        continuations.put(new ContinuationKey(pair,nativeTick),c);count("CONTINUATION_PARKED");
    }
    boolean tryProbe(int pairProbes){
        if(tickProbes>=MAX_RECORD_PROBES_PER_TICK||pairProbes>=MAX_RECORD_PROBES_PER_PAIR)return false;
        tickProbes++;return true;
    }
    int tickProbes(){return tickProbes;}
    int continuationCount(){return continuations.size();}
    void invalidateOwner(String owner){
        continuations.keySet().removeIf(k->k.pair().a().stableKey().equals(owner)||k.pair().b().stableKey().equals(owner));
    }
    void count(String k){counters.merge(k,1L,Long::sum);}
    Map<String,Long> counters(){return Map.copyOf(counters);}
    void clear(){continuations.clear();counters.clear();tickProbes=0;tick=Long.MIN_VALUE;}
    static RecordResult require(RecordResult r){return Objects.requireNonNull(r);}
}
