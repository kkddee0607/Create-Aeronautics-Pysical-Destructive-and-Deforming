package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.LogSelection;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import java.util.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

/** Independent authorization candidate. No legacy Episode, Credit, Region or
 * world/plot state is written, including in SHADOW. Server thread only. */
final class RootFix3Evaluator {
    static final int MAX_PAIR_PROBES_PER_TICK=12,MAX_NATIVE_PER_PAIR=16;
    static final int MAX_CELLS_PER_PAIR=128,MAX_CELLS_PER_TICK=512;
    private final RootFix3Settings settings;
    private final RootFix3PreHistory history=new RootFix3PreHistory();
    private final RootFix3Continuity continuity=new RootFix3Continuity();
    private final PlotImpactScheduler independentBudget=new PlotImpactScheduler();
    private final RootFix3Distribution gapDistribution=new RootFix3Distribution();
    private final RootFix3Distribution lowClosingDistribution=new RootFix3Distribution();
    private long tick=Long.MIN_VALUE,probes,unavailable,budgetExhausted,compared,detailsSuppressed;
    private int pairProbes,cellReads,details;
    private final EnumMap<RootFix3Continuity.Reason,Long> causes=new EnumMap<>(RootFix3Continuity.Reason.class);
    RootFix3Evaluator(RootFix3Settings settings){this.settings=Objects.requireNonNull(settings);}
    RootFix3Mode mode(){return settings.mode();}
    String modeStatus(){return settings.mode()+" calibrated="+settings.calibrated()+" experimentalReady="+settings.experimentalReady()+" unmet="+settings.unmet();}
    void begin(long now,List<CollisionFrame.Snapshot> pre) {
        if(mode()==RootFix3Mode.LEGACY)return;
        if(now!=tick){tick=now;pairProbes=cellReads=details=0;independentBudget.begin(now);continuity.prune(now);history.prune(now);}
        history.append(pre,now);
    }
    record Outcome(RootFix3Continuity.Key key,RootFix3Continuity.Decision decision,long lastEpoch) {}
    record Report(Map<Contact,RootFix3Continuity.Decision> decisions,List<Outcome> outcomes,
                  RootFix3Continuity.Verdict verdict,String reason,int visited,int newCells,
                  boolean nativeIncomplete) {
        Report {decisions=Map.copyOf(decisions);outcomes=List.copyOf(outcomes);}
        boolean approved(){return verdict==RootFix3Continuity.Verdict.APPROVED;}
        boolean permits(Contact record){var d=decisions.get(record);return d!=null&&d.approved();}
        static Report uncertain(String reason,RootFix3Continuity.Verdict verdict){
            return new Report(Map.of(),List.of(),verdict,reason,0,0,true);
        }
    }
    Report evaluate(MinecraftServer server,Pair pair,List<Contact> records,long nativeTick,
                    boolean sourceComplete,boolean droppedPre,boolean lifecycleStable) {
        if(mode()==RootFix3Mode.LEGACY)return Report.uncertain("LEGACY_OFF",RootFix3Continuity.Verdict.UNCERTAIN);
        if(!sourceComplete||droppedPre){unavailable++;return Report.uncertain("SOURCE_OR_PRE_INCOMPLETE",RootFix3Continuity.Verdict.UNCERTAIN);}
        if(!lifecycleStable){unavailable++;return Report.uncertain("OWNER_LIFECYCLE_SPANS_PRE",RootFix3Continuity.Verdict.UNCERTAIN);}
        if(records==null||records.isEmpty()){unavailable++;return Report.uncertain("NO_NATIVE_RECORD",RootFix3Continuity.Verdict.UNCERTAIN);}
        if(++pairProbes>MAX_PAIR_PROBES_PER_TICK||!independentBudget.tryAcquire(pair)){
            budgetExhausted++;return Report.uncertain("INDEPENDENT_PAIR_BUDGET",RootFix3Continuity.Verdict.BUDGET_EXHAUSTED);
        }
        if(records.size()>MAX_NATIVE_PER_PAIR){budgetExhausted++;return Report.uncertain("NATIVE_RECORD_WORK_CAP",RootFix3Continuity.Verdict.BUDGET_EXHAUSTED);}
        var pre=history.window(pair.dimension(),nativeTick);
        if(pre.size()<2 || history.dropped()>0){unavailable++;return Report.uncertain("PRE_HISTORY_INCOMPLETE",RootFix3Continuity.Verdict.UNCERTAIN);}
        var batch=new OwnerResolver.NativeAuditBatch(server,pair.dimension());
        var results=new LinkedHashMap<Contact,RootFix3Continuity.Decision>();
        var outcomes=new ArrayList<Outcome>();
        var unique=new HashMap<RootFix3Continuity.Key,Outcome>();
        RootFix3Continuity.Verdict combined=RootFix3Continuity.Verdict.REJECTED;
        String cause="ALL_NEW_REJECTED";int visited=0;
        for(var record:records) {
            if(record==null||record.serverTick()!=nativeTick||!pair.dimension().equals(record.dimension())
                    ||!SableConsumerTargets.sourceRecordValid(record)){
                combined=RootFix3Continuity.Verdict.UNCERTAIN;cause="INVALID_NATIVE_SOURCE";continue;
            }
            for(var owner:List.of(pair.a(),pair.b())) {
                int side=SableConsumerTargets.sourceSide(owner.stableKey(),record,pair.dimension());
                if(side==0){combined=RootFix3Continuity.Verdict.UNCERTAIN;cause="OWNER_SIDE_UNKNOWN";continue;}
                var point=SableConsumerTargets.candidate(record,side==1);
                if(point==null){combined=RootFix3Continuity.Verdict.UNCERTAIN;cause="WITNESS_POINT_INVALID";continue;}
                List<BlockPos> cells=SableConsumerTargets.cells(point);
                for(var cell:cells) {
                    if(!batch.cached(owner.stableKey(),cell)) {
                        if(batch.cachedCells()>=MAX_CELLS_PER_PAIR||cellReads>=MAX_CELLS_PER_TICK){
                            budgetExhausted++;return Report.uncertain("INDEPENDENT_SHAPE_WORK_CAP",RootFix3Continuity.Verdict.BUDGET_EXHAUSTED);
                        }
                        cellReads++;
                    }
                    // Exact shape/owner query only. Never modify blocks or load chunks.
                    batch.inspectCell(owner.stableKey(),cell);
                }
            }
            var probe=DcrtContactBatch.continuousProbe(pair,record,pre,batch);
            if(!probe.valid()) {combined=RootFix3Continuity.Verdict.UNCERTAIN;cause=probe.reason();continue;}
            var prior=unique.get(probe.key());
            var mostRecent=probe.samples().getLast();
            gapDistribution.add(mostRecent.gap(),mostRecent.pointClosing());
            if(mostRecent.pointClosing()<NativeApproachEvidence.minClosingSpeed())
                lowClosingDistribution.add(mostRecent.gap(),mostRecent.pointClosing());
            RootFix3Continuity.Decision decision=prior!=null?prior.decision():
                    continuity.evaluate(probe.key(),probe.samples(),nativeTick,settings,true);
            results.put(record,decision);
            if(prior==null) {
                var outcome=new Outcome(probe.key(),decision,probe.samples().getLast().epoch());
                unique.put(probe.key(),outcome);outcomes.add(outcome);
            }
            visited++;
            causes.merge(decision.reason(),1L,Long::sum);
            if(decision.approved()){combined=RootFix3Continuity.Verdict.APPROVED;cause="NEW_APPROVED";}
            else if(combined!=RootFix3Continuity.Verdict.APPROVED){
                if(decision.verdict()==RootFix3Continuity.Verdict.UNCERTAIN){combined=RootFix3Continuity.Verdict.UNCERTAIN;cause=decision.reason().name();}
                else if(combined!=RootFix3Continuity.Verdict.UNCERTAIN)cause=decision.reason().name();
            }
        }
        probes++;
        // A record without fully reconstructed witness invalidates only itself,
        // but a surviving verified record still has independent authority.
        return new Report(results,outcomes,combined,cause,visited,batch.cachedCells(),combined==RootFix3Continuity.Verdict.UNCERTAIN);
    }
    /** Commits ONLY to this evaluator's independent regional ledger.
     * In SHADOW `virtualGrant` is a simulation, not an actual Credit. */
    void finish(Report report,long nativeTick,boolean virtualGrant){
        if(report==null)return;
        for(var outcome:report.outcomes())continuity.observed(outcome.key(),nativeTick,
                outcome.lastEpoch(),outcome.decision(),virtualGrant&&outcome.decision().approved());
    }
    void compare(Logger logger,Pair pair,long tick,double nativePeak,long legacyEpisode,
                 boolean actualCredit,String legacyReason,Report report) {
        if(mode()==RootFix3Mode.LEGACY||report==null)return;
        compared++;
        boolean fresh=report.approved();
        String base=mode()==RootFix3Mode.SHADOW?"LEGACY":"EXPERIMENTAL";
        String category=base+(actualCredit?"_APPROVED":"_REJECTED")+"/NEW_"+(fresh?"APPROVED":"REJECTED");
        if(report.verdict()==RootFix3Continuity.Verdict.UNCERTAIN)category="NEW_UNCERTAIN";
        if(report.verdict()==RootFix3Continuity.Verdict.BUDGET_EXHAUSTED)category="NEW_BUDGET_EXHAUSTED";
        boolean show=LogSelection.enabled(LogSelection.Channel.CONTACT)||LogSelection.enabled(LogSelection.Channel.NATIVE);
        if(!show)return;
        if(details++>=8){detailsSuppressed++;return;}
        var regions=report.outcomes().stream().map(o->o.key().region().hashCode()).distinct().limit(8).toList();
        logger.info("[PDD-ROOTFIX3-COMPARE] mode={} verdict={} actualCredit={} virtualNewApproval={} pair={} regionHashes={} nativeTick={} pairEpisode={} nativeF={} legacyReason={} newReason={} recordsInspected={} newCells={} sourceIncomplete={} shadowMutation=false",
                mode(),category,actualCredit,fresh,pair,regions,tick,legacyEpisode,nativePeak,legacyReason,report.reason(),report.visited(),report.newCells(),report.nativeIncomplete());
    }
    String summary(){return "mode="+mode()+" probes="+probes+" unavailable="+unavailable+
            " budgetExhausted="+budgetExhausted+" compared="+compared+" detailsSuppressed="+detailsSuppressed+
            " independentCellsCurrentTick="+cellReads+" historyDropped="+history.dropped()+
            " regionLedger="+continuity.summary()+" gapDistribution={"+gapDistribution.summary()+
            "} lowClosingGapDistribution={"+lowClosingDistribution.summary()+"} reasons="+causes;}
    void clear(){history.clear();continuity.clear();independentBudget.clear();gapDistribution.clear();lowClosingDistribution.clear();causes.clear();tick=Long.MIN_VALUE;
        probes=unavailable=budgetExhausted=compared=detailsSuppressed=0;pairProbes=cellReads=details=0;}
}
