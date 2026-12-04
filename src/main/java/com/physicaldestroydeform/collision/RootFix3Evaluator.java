package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.diagnostics.LogSelection;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry.Contact;
import com.physicaldestroydeform.diagnostics.RogTrace;
import com.physicaldestroydeform.diagnostics.RogTrace.Stage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

/** Bounded real continuous-proof evaluator. Uncalibrated proofs have no authority;
 * verified geometric improvements on the existing DCRT path remain active.
 * Physical diagnostics record measured samples, never simulated credits. */
final class RootFix3Evaluator {
    private static final Logger LOG=LoggerFactory.getLogger("PDD-ROOTFIX3");
    static final int MAX_PAIR_PROBES_PER_TICK=12,MAX_NATIVE_PER_PAIR=16;
    static final int MAX_CELLS_PER_PAIR=128,MAX_CELLS_PER_TICK=512;
    /** Rest-sample (diagnostic) budget, separate from the candidate budget. */
    static final int MAX_REST_SAMPLES_PER_TICK=2,MAX_REST_CELLS_PER_TICK=48,MAX_KINEMATIC_BODIES_PER_TICK=8;
    static final long SUMMARY_TICKS=Math.max(200,Long.getLong("pdd.rootfix3.summaryTicks",6000L));
    static final long DETAIL_INTERVAL_TICKS=Math.max(1,Long.getLong("pdd.rootfix3.detailIntervalTicks",100L));
    /** Diagnostics (rest/kinematic samplers, detail lines). Default: contact or native log channel. */
    static final boolean DIAGNOSTICS=Boolean.parseBoolean(System.getProperty("pdd.rootfix3.diagnostics",
            Boolean.toString(RootFix3Mode.configured()==RootFix3Mode.EXPERIMENTAL||LogSelection.enabled(LogSelection.Channel.CONTACT)||LogSelection.enabled(LogSelection.Channel.NATIVE))));
    private final RootFix3Settings settings;
    private final boolean diagnostics;
    // ---- stabilizerFix (IDS 1.0.13 §43): region batch, geometry, classification
    private final StabilizerSettings stabilizer;
    private final StabilizerContactBatch regionWork=new StabilizerContactBatch();
    private final StabilizerRegionClassifier.Ledger regionStates=new StabilizerRegionClassifier.Ledger();
    private final StabilizerMotion.VelocityUnitEvidence velocityEvidence=new StabilizerMotion.VelocityUnitEvidence();
    private final StabilizerMotion.AngularFrameEvidence angularEvidence=new StabilizerMotion.AngularFrameEvidence();
    private final DcrtContactBatch.GeometryStats geometry=new DcrtContactBatch.GeometryStats();
    private long recordsOverLegacyCap,regionPairsEvaluated,regionRecordsProbed,regionDuplicatesMerged;
    private final RootFix3PreHistory history=new RootFix3PreHistory();
    private final RootFix3Continuity continuity=new RootFix3Continuity();
    private final PlotImpactScheduler independentBudget=new PlotImpactScheduler();
    private final RootFix3Distribution gapDistribution=new RootFix3Distribution();
    private final RootFix3Distribution lowClosingDistribution=new RootFix3Distribution();
    private final RootFix3Ledger ledger=new RootFix3Ledger();
    private final LinkedHashMap<String,Long> detailClock=new LinkedHashMap<>(16,.75f,true);
    private long tick=Long.MIN_VALUE,probes,unavailable,budgetExhausted,compared,detailsSuppressed,lastSummary=Long.MIN_VALUE;
    private int pairProbes,cellReads,details,restSamples,restCells,kinematicCursor;
    private final EnumMap<RootFix3Continuity.Reason,Long> causes=new EnumMap<>(RootFix3Continuity.Reason.class);
    RootFix3Evaluator(RootFix3Settings settings){this(settings,DIAGNOSTICS);}
    RootFix3Evaluator(RootFix3Settings settings,boolean diagnostics){this(settings,diagnostics,StabilizerSettings.current());}
    RootFix3Evaluator(RootFix3Settings settings,boolean diagnostics,StabilizerSettings stabilizer){
        this.settings=Objects.requireNonNull(settings);this.diagnostics=diagnostics;
        this.stabilizer=Objects.requireNonNull(stabilizer).withMode(settings.mode());
    }
    StabilizerSettings stabilizer(){return stabilizer;}
    RootFix3Mode mode(){return settings.mode();}
    /** Only calibrated and attested thresholds are evaluated for real admission. */
    RootFix3Continuity.Thresholds thresholds(){
        if(mode()!=RootFix3Mode.EXPERIMENTAL)return null;
        return settings.experimentalReady()||stabilizer.partialAuthorityActive()&&settings.linearExperimentalReady()
                ?RootFix3Continuity.Thresholds.of(settings):null;
    }
    /** True when this evaluator's decisions may replace the legacy 1/32 proof (calibrated,
     * thresholds of at least the linear proof family). */
    boolean authorityThresholds(){var t=thresholds();return mode()==RootFix3Mode.EXPERIMENTAL&&t!=null;}
    String modeStatus(){
        var t=thresholds();
        return settings.mode()+" calibrated="+settings.calibrated()+" experimentalReady="+settings.experimentalReady()+" unmet="+settings.unmet()
                +" thresholds="+(t==null?"NONE_FALLBACK_TO_VERIFIED_DCRT":"CALIBRATED"+"{touch="+t.touch()+",separation="+t.separation()
                +",linearResidual="+t.linearLimit()+",angularResidual="+t.angularLimit()+",pointClosing="+t.pointClosing()+"}")
                +" lookbackTicks=1 glsLookbackTicks="+(PleaseFixSettings.glsActive()?GeometricLookbackSeparation.LOOKBACK_TICKS:0)+" diagnostics="+diagnostics+" features="+settings.featureStatus()+" stabilizer="+stabilizer.summary();
    }
    /** pleaseFix (IDS 1.0.16 §46.2) GLS window of the record tick and K prior ticks. Null when
     * GLS is off (LEGACY or switch), or when a snapshot of that window was dropped. */
    List<CollisionFrame.Snapshot> lookback(String dimension,long nativeTick){
        if(mode()==RootFix3Mode.LEGACY||dimension==null||!PleaseFixSettings.glsActive())return null;
        if(history.lookbackIncomplete(dimension,nativeTick))return null;
        var window=history.lookback(dimension,nativeTick);
        return window.isEmpty()?null:window;
    }
    void begin(long now,List<CollisionFrame.Snapshot> pre) {
        if(mode()==RootFix3Mode.LEGACY)return;
        if(now!=tick){tick=now;pairProbes=cellReads=details=restSamples=restCells=0;independentBudget.begin(now);continuity.prune(now);history.prune(now);regionWork.begin(now);geometry.begin(now);}
        history.append(pre,now);
        if(diagnostics)try{sampleKinematics(pre);}catch(RuntimeException fault){ledger.count("DIAGNOSTIC_FAULT","KINEMATICS_"+fault.getClass().getSimpleName());}
    }
    record Outcome(RootFix3Continuity.Key key,RootFix3Continuity.Decision decision,long lastEpoch,
                   List<RootFix3Continuity.Sample> samples) {
        Outcome(RootFix3Continuity.Key key,RootFix3Continuity.Decision decision,long lastEpoch){this(key,decision,lastEpoch,List.of());}
        Outcome { samples=samples==null?List.of():List.copyOf(samples); }
    }
    record Report(Map<Contact,RootFix3Continuity.Decision> decisions,List<Outcome> outcomes,
                  RootFix3Continuity.Verdict verdict,String reason,int visited,int newCells,
                  boolean nativeIncomplete,boolean candidate,int pendingRecords,Map<Contact,RootFix3Continuity.Key> recordRegions) {
        Report(Map<Contact,RootFix3Continuity.Decision> decisions,List<Outcome> outcomes,RootFix3Continuity.Verdict verdict,
               String reason,int visited,int newCells,boolean nativeIncomplete,boolean candidate,int pendingRecords){
            this(decisions,outcomes,verdict,reason,visited,newCells,nativeIncomplete,candidate,pendingRecords,Map.of());
        }
        Report(Map<Contact,RootFix3Continuity.Decision> decisions,List<Outcome> outcomes,RootFix3Continuity.Verdict verdict,
               String reason,int visited,int newCells,boolean nativeIncomplete,boolean candidate){
            this(decisions,outcomes,verdict,reason,visited,newCells,nativeIncomplete,candidate,0);
        }
        Report(Map<Contact,RootFix3Continuity.Decision> decisions,List<Outcome> outcomes,RootFix3Continuity.Verdict verdict,
               String reason,int visited,int newCells,boolean nativeIncomplete){
            this(decisions,outcomes,verdict,reason,visited,newCells,nativeIncomplete,true);
        }
        Report {decisions=Map.copyOf(decisions);outcomes=List.copyOf(outcomes);recordRegions=Map.copyOf(recordRegions);}
        boolean approved(){return verdict==RootFix3Continuity.Verdict.APPROVED;}
        /** Only a calibrated approval of this exact record may ever replace the 1/32 proof. */
        boolean permits(Contact record){var d=decisions.get(record);return candidate&&pendingRecords==0&&d!=null&&d.approved();}
        String reasonFor(Contact record){var d=decisions.get(record);return d==null?"NOT_EVALUATED:"+reason:d.verdict()+":"+d.reason();}
        static Report uncertain(String reason,RootFix3Continuity.Verdict verdict){
            return new Report(Map.of(),List.of(),verdict,reason,0,0,true);
        }
        static Report notCandidate(){return new Report(Map.of(),List.of(),RootFix3Continuity.Verdict.UNCERTAIN,"NOT_A_NEW_IMPACT_CANDIDATE",0,0,false,false);}
    }
    /** Original entry (kept for callers/tests): treated as a new-impact candidate. */
    Report evaluate(MinecraftServer server,Pair pair,List<Contact> records,long nativeTick,
                    boolean sourceComplete,boolean droppedPre,boolean lifecycleStable) {
        return evaluate(server,pair,records,nativeTick,sourceComplete,droppedPre,lifecycleStable,true);
    }
    Report evaluate(MinecraftServer server,Pair pair,List<Contact> records,long nativeTick,
                    boolean sourceComplete,boolean droppedPre,boolean lifecycleStable,boolean candidate) {
        if(mode()==RootFix3Mode.LEGACY)return Report.uncertain("LEGACY_OFF",RootFix3Continuity.Verdict.UNCERTAIN);
        if(!candidate){
            // Known support/sliding: no candidate budget. A few per tick are REST samples.
            if(diagnostics&&sourceComplete&&!droppedPre&&lifecycleStable&&restSamples<MAX_REST_SAMPLES_PER_TICK
                    &&records!=null&&!records.isEmpty()&&server!=null){
                restSamples++;
                try{sampleRest(server,pair,records,nativeTick);}catch(RuntimeException fault){ledger.count("DIAGNOSTIC_FAULT","REST_"+fault.getClass().getSimpleName());}
            }
            ledger.count("ADMISSION","NOT_A_NEW_IMPACT_CANDIDATE");
            return Report.notCandidate();
        }
        var t=thresholds();
        if(t==null){unavailable++;return Report.uncertain("CALIBRATION_MISSING",RootFix3Continuity.Verdict.UNCERTAIN);}
        if(!sourceComplete||droppedPre){unavailable++;return Report.uncertain("SOURCE_OR_PRE_INCOMPLETE",RootFix3Continuity.Verdict.UNCERTAIN);}
        if(!lifecycleStable){unavailable++;return Report.uncertain("OWNER_LIFECYCLE_SPANS_PRE",RootFix3Continuity.Verdict.UNCERTAIN);}
        if(records==null||records.isEmpty()){unavailable++;return Report.uncertain("NO_NATIVE_RECORD",RootFix3Continuity.Verdict.UNCERTAIN);}
        if(++pairProbes>MAX_PAIR_PROBES_PER_TICK||!independentBudget.tryAcquire(pair)){
            budgetExhausted++;ledger.count("BUDGET","INDEPENDENT_PAIR_BUDGET");
            return Report.uncertain("INDEPENDENT_PAIR_BUDGET",RootFix3Continuity.Verdict.BUDGET_EXHAUSTED);
        }
        if(stabilizer.regionBatchActive())return evaluateRegions(server,pair,records,nativeTick,t);
        if(records.size()>MAX_NATIVE_PER_PAIR){budgetExhausted++;ledger.count("BUDGET","NATIVE_RECORD_WORK_CAP");return Report.uncertain("NATIVE_RECORD_WORK_CAP",RootFix3Continuity.Verdict.BUDGET_EXHAUSTED);}
        var pre=history.window(pair.dimension(),nativeTick);
        if(pre.size()<2 || history.windowIncomplete(pair.dimension(),nativeTick)){unavailable++;return Report.uncertain("PRE_HISTORY_INCOMPLETE",RootFix3Continuity.Verdict.UNCERTAIN);}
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
            if(!readCells(pair,record,batch,MAX_CELLS_PER_PAIR,false)){
                budgetExhausted++;ledger.count("BUDGET","INDEPENDENT_SHAPE_WORK_CAP");
                return Report.uncertain("INDEPENDENT_SHAPE_WORK_CAP",RootFix3Continuity.Verdict.BUDGET_EXHAUSTED);
            }
            var probe=DcrtContactBatch.continuousProbe(pair,record,pre,batch);
            if(!probe.valid()) {combined=RootFix3Continuity.Verdict.UNCERTAIN;cause=probe.reason();ledger.count("PROBE","INVALID|"+probe.reason());continue;}
            var prior=unique.get(probe.key());
            var mostRecent=lastPre(probe.samples());
            if(mostRecent!=null){
                gapDistribution.add(mostRecent.gap(),mostRecent.pointClosing());
                if(mostRecent.pointClosing()<NativeApproachEvidence.minClosingSpeed())
                    lowClosingDistribution.add(mostRecent.gap(),mostRecent.pointClosing());
            }
            RootFix3Continuity.Decision decision;
            if(prior!=null)decision=prior.decision();
            else{
                decision=continuity.evaluate(probe.key(),probe.samples(),nativeTick,t,true);
                var outcome=new Outcome(probe.key(),decision,lastEpoch(probe.samples()),probe.samples());
                unique.put(probe.key(),outcome);outcomes.add(outcome);
                ledger.count("VERDICT",decision.verdict()+"|"+decision.reason());

                for(var c:decision.candidates())ledger.count("CANDIDATE",c.outcome().name());
            }
            results.put(record,decision);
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
        return new Report(results,outcomes,combined,cause,visited,batch.cachedCells(),combined==RootFix3Continuity.Verdict.UNCERTAIN,true);
    }
    /** stabilizerFix §43.4: bounded, canonical, resumable region evaluation. The Native record
     * COUNT never refuses a Pair; one approved region is never overwritten by another region's
     * invalid/uncertain record; an exhausted budget keeps every finished result. */
    private Report evaluateRegions(MinecraftServer server,Pair pair,List<Contact> records,long nativeTick,RootFix3Continuity.Thresholds t){
        if(records.size()>MAX_NATIVE_PER_PAIR){recordsOverLegacyCap++;ledger.count("STABILIZER-OBSERVATION","RECORDS_OVER_LEGACY_16_EVALUATED");}
        var pre=history.window(pair.dimension(),nativeTick);
        if(pre.size()<2 || history.windowIncomplete(pair.dimension(),nativeTick)){unavailable++;return Report.uncertain("PRE_HISTORY_INCOMPLETE",RootFix3Continuity.Verdict.UNCERTAIN);}
        var cont=regionWork.open(pair,nativeTick,records,tick);
        regionDuplicatesMerged+=Math.max(0,records.size()-cont.canonical.size());
        var batch=new OwnerResolver.NativeAuditBatch(server,pair.dimension());
        // A region key is a spatial identity, NOT an equality proof for the temporal samples.
        // Evaluate distinct record evidence; consolidate only after all available records are read.
        record EvidenceKey(RootFix3Continuity.Key region,List<RootFix3Continuity.Sample> samples){}
        var identical=new HashMap<EvidenceKey,Outcome>();
        for(var o:cont.outcomes.values())identical.putIfAbsent(new EvidenceKey(o.key(),o.samples()),o);
        int probedHere=0;
        for(var record:cont.remaining()){
            if(record.serverTick()!=nativeTick||!pair.dimension().equals(record.dimension())||!SableConsumerTargets.sourceRecordValid(record)){
                cont.done.put(record,StabilizerContactBatch.RecordResult.invalid(record,"INVALID_NATIVE_SOURCE"));continue;
            }
            if(!regionWork.tryProbe(probedHere)){ledger.count("BUDGET","STABILIZER_RECORD_PROBE_BUDGET");break;}
            probedHere++;regionRecordsProbed++;
            if(!readCells(pair,record,batch,StabilizerContactBatch.MAX_CELLS_PER_PAIR,false)){ledger.count("BUDGET","STABILIZER_SHAPE_WORK_PENDING");break;}
            var probe=DcrtContactBatch.continuousProbe(pair,record,pre,batch,stabilizer.satGeometryActive()?geometry:null);
            if(!probe.valid()){ledger.count("PROBE","INVALID|"+probe.reason());cont.done.put(record,StabilizerContactBatch.RecordResult.invalid(record,probe.reason()));continue;}
            var mostRecent=lastPre(probe.samples());
            if(mostRecent!=null){
                gapDistribution.add(mostRecent.gap(),mostRecent.pointClosing());
                if(mostRecent.pointClosing()<NativeApproachEvidence.minClosingSpeed())lowClosingDistribution.add(mostRecent.gap(),mostRecent.pointClosing());
            }
            var evidenceKey=new EvidenceKey(probe.key(),probe.samples());
            var o=identical.get(evidenceKey);
            if(o==null){
                var decision=continuity.evaluate(probe.key(),probe.samples(),nativeTick,t,true);
                o=new Outcome(probe.key(),decision,lastEpoch(probe.samples()),probe.samples());
                identical.put(evidenceKey,o);
            }
            cont.outcomes.put(record,o);
            cont.done.put(record,StabilizerContactBatch.RecordResult.decided(record,probe.key(),o.decision()));
        }
        int pending=cont.remaining().size();
        var completed=List.copyOf(cont.done.values());
        var agg=StabilizerContactBatch.aggregate(completed,pending);
        if(pending>0){regionWork.park(pair,nativeTick,cont);budgetExhausted++;}
        var decisions=StabilizerContactBatch.permittedDecisions(completed);
        var byRegion=new LinkedHashMap<RootFix3Continuity.Key,Outcome>();
        for(var entry:cont.outcomes.entrySet()){
            var o=entry.getValue();var d=decisions.get(entry.getKey());
            if(d==null)continue;
            var candidate=new Outcome(o.key(),d,o.lastEpoch(),o.samples());
            byRegion.merge(o.key(),candidate,(x,y)->{
                if(x.decision().approved()!=y.decision().approved())return x.decision().approved()?x:y;
                return y.lastEpoch()>x.lastEpoch()||y.lastEpoch()==x.lastEpoch()&&y.decision().separatedEpoch()>x.decision().separatedEpoch()?y:x;
            });
        }
        var outcomes=new ArrayList<>(byRegion.values());
        for(var o:outcomes){
            var decision=o.decision();
            ledger.count("VERDICT",decision.verdict()+"|"+decision.reason());

            for(var c:decision.candidates())ledger.count("CANDIDATE",c.outcome().name());
            var state=StabilizerRegionClassifier.classify(decision,continuity.consumedBefore(o.key()),false);
            regionStates.count(pairClass(pair),state);
            ledger.count("STABILIZER-REGION",pairClass(pair)+"|"+state);
            causes.merge(decision.reason(),1L,Long::sum);
        }
        regionPairsEvaluated++;probes++;
        ledger.count("STABILIZER-AGGREGATE",agg.verdict()+"|regions="+bucket(agg.regions())+"|pending="+(pending>0));
        boolean incomplete=agg.verdict()!=RootFix3Continuity.Verdict.APPROVED&&agg.verdict()!=RootFix3Continuity.Verdict.REJECTED;
        var recordRegions=new LinkedHashMap<Contact,RootFix3Continuity.Key>();
        for(var r:completed)if(r.region()!=null)recordRegions.put(r.record(),r.region());
        return new Report(decisions,outcomes,agg.verdict(),agg.reason(),cont.done.size(),batch.cachedCells(),incomplete||pending>0,true,pending,recordRegions);
    }
    private static String bucket(int n){return n<=1?"1":n<=4?"2-4":n<=16?"5-16":"GT16";}
    static String pairClass(Pair pair){
        return pair.a().stableKey().startsWith("WORLD:")||pair.b().stableKey().startsWith("WORLD:")?"WORLD_PLOT":"PLOT_PLOT";
    }
    private static RootFix3Continuity.Sample lastPre(List<RootFix3Continuity.Sample> s){
        for(int i=s.size()-1;i>=0;i--)if(s.get(i).kind()==RootFix3Continuity.Kind.PRE)return s.get(i);
        return null;
    }
    private static long lastEpoch(List<RootFix3Continuity.Sample> s){var p=lastPre(s);return p==null?-1:p.epoch();}
    /** Reads (or reuses) the record's candidate cells in a private batch. false: budget. */
    private boolean readCells(Pair pair,Contact record,OwnerResolver.NativeAuditBatch batch,int pairCap,boolean rest){
        for(var owner:List.of(pair.a(),pair.b())) {
            int side=SableConsumerTargets.sourceSide(owner.stableKey(),record,pair.dimension());
            if(side==0)continue;
            var point=SableConsumerTargets.candidate(record,side==1);
            if(point==null)continue;
            for(BlockPos cell:SableConsumerTargets.cells(point)) {
                if(!batch.cached(owner.stableKey(),cell)) {
                    if(rest){if(restCells>=MAX_REST_CELLS_PER_TICK)return false;restCells++;}
                    else{if(batch.cachedCells()>=pairCap||cellReads>=MAX_CELLS_PER_TICK)return false;cellReads++;}
                }
                // Exact shape/owner query only. Never modify blocks or load chunks.
                batch.inspectCell(owner.stableKey(),cell);
            }
        }
        return true;
    }
    void finishActual(Report report,long nativeTick,boolean granted,List<Contact> admitted){
        if(report==null||report.pendingRecords()>0)return;
        var actual=new HashSet<>(admitted);
        for(var o:report.outcomes()){
            boolean matching=false;
            if(granted&&o.decision().approved()){
                for(var c:actual)if(report.permits(c)&&o.key().equals(report.recordRegions().get(c))){matching=true;break;}
                if(report.recordRegions().isEmpty()&&report.outcomes().size()==1)
                    matching=actual.stream().anyMatch(report::permits);
            }
            continuity.observed(o.key(),nativeTick,o.lastEpoch(),o.decision(),matching);
        }
    }
    /** Owner removed or regenerated: its independent ledger can never authorize again. */
    void invalidateOwner(String owner){continuity.invalidateOwner(owner);independentBudget.invalidateOwner(owner);
        regionWork.invalidateOwner(owner);}
    /** Logs the actual Credit decision, including a missing calibrated proof. No simulated grant. */
    void recordActual(Logger logger,Pair pair,long evidenceTick,double nativePeak,long episode,
                      boolean credited,String reason,Report report,String regionSummary){
        if(mode()==RootFix3Mode.LEGACY||report==null||!report.candidate())return;
        compared++;
        String category=(credited?"CREDITED":"NO_CREDIT")+"|"+report.reason();
        ledger.count("ACTUAL",category);
        if(!diagnostics||!(LogSelection.enabled(LogSelection.Channel.CONTACT)||LogSelection.enabled(LogSelection.Channel.NATIVE)))return;
        String limiterKey=pair+"|"+category;
        Long last=detailClock.get(limiterKey);
        if((!credited&&last!=null&&evidenceTick>=last&&evidenceTick-last<DETAIL_INTERVAL_TICKS)||details>=16){detailsSuppressed++;return;}
        detailClock.put(limiterKey,evidenceTick);details++;
        if(detailClock.size()>4096){var it=detailClock.keySet().iterator();it.next();it.remove();}
        var j=new StringJoiner(" ; ","[","]");
        for(var o:report.outcomes().stream().limit(4).toList())
            j.add("region#"+Integer.toHexString(o.key().region().hashCode())+" "+o.decision().verdict()+":"+o.decision().reason()+" series="+series(o.samples())+" candidates="+candidates(o.decision()));
        logger.info("[PDD-ROOTFIX3-ACTUAL] mode={} actualCredit={} pair={} nativeTick={} episode={} nativeF={} actualReason={} regions={} proofReason={} recordsInspected={} pendingRecords={} outcomes={}",
                mode(),credited,pair,evidenceTick,episode,nativePeak,reason,regionSummary,report.reason(),report.visited(),report.pendingRecords(),j);
    }
    /** gap per instant: P=previous tick, T=current tick, E=effect pose; closing at the instant. */
    static String series(List<RootFix3Continuity.Sample> s){
        var j=new StringJoiner(",","[","]");
        long last=s.isEmpty()?-1:s.getLast().tick();
        for(var x:s)j.add((x.kind()==RootFix3Continuity.Kind.EFFECT?"E":(x.tick()==last?"T":"P"+(last-x.tick()))+x.index())
                +"="+RootFix3Ledger.f(x.gap())+(x.kind()==RootFix3Continuity.Kind.PRE?"@"+RootFix3Ledger.f(x.linearClosing())+"/"+RootFix3Ledger.f(x.pointClosing()):"")
                +(x.shapeValid()?"":"!SHAPE"));
        return j.toString();
    }
    private static String candidates(RootFix3Continuity.Decision d){
        var j=new StringJoiner(",","[","]");
        for(var c:d.candidates())j.add("c"+c.contact()+"<-s"+c.separation()+":"+c.outcome()+"(closure="+RootFix3Ledger.f(c.closure())+",reach="+RootFix3Ledger.f(c.reach())+")");
        return j.toString();
    }
    // ------------------------------------------------------------ rest sampler
    /** Diagnostics only (§8.3): the timeline of a known support/sliding/pressing contact,
     * read with a private batch and its own small cell budget. Feeds calibration
     * distributions from actual observations. No simulated verdict or authority. */
    private void sampleRest(MinecraftServer server,Pair pair,List<Contact> records,long nativeTick){
        Contact strongest=null;for(var c:records)if(c!=null&&(strongest==null||c.rawImpactScalar()>strongest.rawImpactScalar()))strongest=c;
        if(strongest==null||strongest.serverTick()!=nativeTick||!SableConsumerTargets.sourceRecordValid(strongest))return;
        var pre=history.window(pair.dimension(),nativeTick);
        if(pre.size()<2||history.windowIncomplete(pair.dimension(),nativeTick)){ledger.count("REST","SKIP_PRE_HISTORY");return;}
        var batch=new OwnerResolver.NativeAuditBatch(server,pair.dimension());
        if(!readCells(pair,strongest,batch,MAX_REST_CELLS_PER_TICK,true)){ledger.count("REST","SKIP_CELL_BUDGET");return;}
        var probe=DcrtContactBatch.continuousProbe(pair,strongest,pre,batch);
        if(!probe.valid()){ledger.count("REST","SKIP_"+probe.reason());return;}
        var first=firstCurrent(probe.samples(),nativeTick);
        String motion=first==null?"MOTION_UNKNOWN":motion(first.linearClosing());
        String cls=(pair.a().stableKey().startsWith("WORLD:")||pair.b().stableKey().startsWith("WORLD:")?"WORLD_PLOT":"PLOT_PLOT")+"|"+motion;
        ledger.count("REST",cls+"|OBSERVED");
        double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY;
        for(var x:probe.samples()){
            ledger.sample("REST|"+cls+"|gap",x.gap());
            if(x.tick()==nativeTick&&x.gap()<0)ledger.sample("REST|"+cls+"|penetrationDepth",-x.gap());
            lo=Math.min(lo,x.gap());hi=Math.max(hi,x.gap());
            if(x.kind()==RootFix3Continuity.Kind.PRE){ledger.sample("REST|"+cls+"|linearResidual",x.linearMotionResidual());ledger.sample("REST|"+cls+"|angularResidual",x.angularMotionResidual());}
        }
        ledger.sample("REST|"+cls+"|gapAmplitude",hi-lo);

        if(first!=null)ledger.sample("REST|"+cls+"|closing",first.linearClosing());
        ledger.sample("REST|"+cls+"|nativeF",strongest.rawImpactScalar());
        if(RogTrace.stageEnabled(Stage.R05)&&RogTrace.periodic(Stage.R05,"ROOTFIX3_REST_SAMPLE"))
            RogTrace.detail(Stage.R05,"ROOTFIX3_REST_SAMPLE","pair={} class={} F={} series={} authority=NONE",
                    pair,cls,strongest.rawImpactScalar(),series(probe.samples()));
    }
    private static RootFix3Continuity.Sample firstCurrent(List<RootFix3Continuity.Sample> s,long nativeTick){
        for(var x:s)if(x.tick()==nativeTick&&x.kind()==RootFix3Continuity.Kind.PRE)return x;return null;
    }
    /** Descriptive class for distributions only (closing at the earliest current PRE). */
    static String motion(double closing){
        if(!Double.isFinite(closing))return "MOTION_UNKNOWN";
        double gate=NativeApproachEvidence.minClosingSpeed();
        if(Math.abs(closing)<0.05)return "RESTING_OR_SLIDING";
        if(closing>=0.05&&closing<gate)return "PRESSING_SLOW";
        if(closing<=-0.05)return "SEPARATING";
        return "APPROACHING_KNOWN_REGION";
    }

    // ------------------------------------------------------- kinematics sampler
    /** §4 DIAGNOSTIC: raw velocity x dt versus PRE pose change, and which angular-velocity
     * frame (world/body) explains the quaternion change. Evidence for velocityVerified /
     * angularFrameVerified; never authority. */
    private void sampleKinematics(List<CollisionFrame.Snapshot> pre){
        if(pre==null||pre.isEmpty())return;
        var dims=new LinkedHashSet<String>();
        for(var s:pre)if(s!=null&&s.dimension()!=null&&s.phase()==CollisionFrame.Phase.PRE_SOLVER)dims.add(s.dimension());
        int left=MAX_KINEMATIC_BODIES_PER_TICK;
        for(var dim:dims){
            long newest=-1;for(var s:pre)if(dim.equals(s.dimension()))newest=Math.max(newest,s.serverTick());
            var ordered=new ArrayList<CollisionFrame.Snapshot>();
            for(var s:history.window(dim,newest))if(s.serverTick()>=newest-1)ordered.add(s);
            if(ordered.size()<2)continue;
            var bodies=ordered.getLast().bodies();if(bodies.isEmpty())continue;
            int count=Math.min(left,bodies.size());
            for(int k=0;k<count;k++){
                var body=bodies.get(Math.floorMod(kinematicCursor+k,bodies.size()));
                for(int i=1;i<ordered.size();i++){
                    var s1=ordered.get(i-1);var s2=ordered.get(i);
                    double dt=RootFix3Probe.elapsed(s1,s2);
                    if(!(dt>0)||Math.abs(dt-s1.clock().secondsPerStep())>1e-9)continue; // adjacent substeps only
                    var r=KinematicCheck.compare(find(s1,body.runtimeId()),find(s2,body.runtimeId()),dt);
                    if(!r.usable()){ledger.count("KINEMATICS","SKIP_"+r.problem());continue;}
                    velocityEvidence.add(r);angularEvidence.add(r);
                    String speed=r.speed()<0.15?"SPEED_LT_0.15":r.speed()<1?"SPEED_0.15_TO_1":"SPEED_GE_1";
                    if(r.displacement()>=KinematicCheck.MIN_DISPLACEMENT){
                        ledger.count("KINEMATICS","LINEAR_V_NEXT_DT|"+speed+"|"+KinematicCheck.bucket(r.errV2()));
                        ledger.count("KINEMATICS","LINEAR_TRAPEZOID|"+speed+"|"+r.linearBucket());
                        ledger.sample("KINEMATIC|"+speed+"|relErrorVnextDt",r.errV2());
                        ledger.sample("KINEMATIC|"+speed+"|relErrorTrapezoid",r.errTrapezoid());
                    }else ledger.count("KINEMATICS","LINEAR_STILL|"+speed);
                    ledger.count("KINEMATICS","ANGULAR_FRAME_FIT|"+r.fit());
                    if(RogTrace.stageEnabled(Stage.R01)&&RogTrace.periodic(Stage.R01,"ROOTFIX3_KINEMATIC_SAMPLE"))
                        RogTrace.detail(Stage.R01,"ROOTFIX3_KINEMATIC_SAMPLE","plot={} runtimeId={} from={}/{} to={}/{} {} hypothesis=BLOCKS_PER_SECOND_RAD_PER_SECOND authority=NONE",
                                body.plotId(),body.runtimeId(),s1.serverTick(),s1.clock().index(),s2.serverTick(),s2.clock().index(),r.brief());
                }
            }
            kinematicCursor+=count;left-=count;if(left<=0)break;
        }
    }
    private static CollisionFrame.Body find(CollisionFrame.Snapshot s,int runtimeId){
        CollisionFrame.Body found=null;
        for(var b:s.bodies())if(b.runtimeId()==runtimeId){if(found!=null)return null;found=b;}
        return found;
    }

    // ---------------------------------------------------------------- output
    /** Operator marker: counters accumulated since the previous marker. */
    void mark(String label,long serverTick){
        LOG.info("[PDD-ROOTFIX3-MARK] label=\"{}\" serverTick={} mode={} thresholds={}",label,serverTick,mode(),
                thresholds()==null?"NONE":"CALIBRATED");
        if(mode()==RootFix3Mode.LEGACY)return;
        for(var line:ledger.delta())LOG.info("[PDD-ROOTFIX3-MARK] label=\"{}\" {} scope=SINCE_PREVIOUS_MARK",label,line);
        ledger.markNow();
    }
    void endTick(long now){
        if(mode()==RootFix3Mode.LEGACY)return;
        if(lastSummary==Long.MIN_VALUE)lastSummary=now;
        if(now-lastSummary>=SUMMARY_TICKS&&ledger.changedSinceReport()){report("SUMMARY");lastSummary=now;}
    }
    void report(String phase){
        if(mode()==RootFix3Mode.LEGACY)return;
        for(var line:ledger.lines())LOG.info("[PDD-ROOTFIX3-LEDGER] phase={} {} scope=SESSION_TOTAL source=ACTUAL_OBSERVATION",phase,line);
        for(var line:ledger.distributionLines())LOG.info("[PDD-ROOTFIX3-DIST] phase={} {}",phase,line);
        for(var line:stabilizerLines())LOG.info("[PDD-{}] phase={} {} authority={}",line[0],phase,line[1],stabilizer.authority()?"EXPERIMENTAL_FEATURES":"NONE");
        ledger.reported();
    }
    RootFix3Ledger ledger(){return ledger;}
    /** stabilizerFix §43.16 summary channels: {tag, text}. */
    List<String[]> stabilizerLines(){
        var out=new ArrayList<String[]>();
        out.add(new String[]{"STABILIZER-OBSERVATION","recordsOverLegacy16="+recordsOverLegacyCap+" duplicatesMerged="+regionDuplicatesMerged+" historyDropped="+history.dropped()});
        out.add(new String[]{"STABILIZER-REGION","pairs="+regionPairsEvaluated+" recordsProbed="+regionRecordsProbed+" continuations="+regionWork.continuationCount()+" work="+regionWork.counters()+" "+regionStates.summary()});
        out.add(new String[]{"STABILIZER-MOTION","velocityUnit={"+velocityEvidence.summary()+"} angularFrame={"+angularEvidence.summary()+"} preStep={"+SableFrameCapture.preStepSummary()+"} attestationFlagsUnchanged=true"});
        out.add(new String[]{"STABILIZER-GEOMETRY",geometry.brief()+" "+NativeEffectDirection.intervalSummary()});
        out.add(new String[]{"STABILIZER-AUTHORITY","mode="+mode()+" "+settings.featureStatus()+" "+stabilizer.summary()});
        out.add(new String[]{"STABILIZER-PERF","tickRecordProbes="+regionWork.tickProbes()+" independentCellsCurrentTick="+cellReads});
        return out;
    }
    StabilizerRegionClassifier.Ledger regionStates(){return regionStates;}
    DcrtContactBatch.GeometryStats geometry(){return geometry;}
    StabilizerMotion.AngularFrameEvidence angularEvidence(){return angularEvidence;}
    StabilizerMotion.VelocityUnitEvidence velocityEvidence(){return velocityEvidence;}
    int continuationCount(){return regionWork.continuationCount();}
    String summary(){return "mode="+mode()+" probes="+probes+" unavailable="+unavailable+
            " budgetExhausted="+budgetExhausted+" actualProofReports="+compared+" detailsSuppressed="+detailsSuppressed+
            " independentCellsCurrentTick="+cellReads+" historyDropped="+history.dropped()+
            " regionLedger="+continuity.summary()+" stabilizer={pairs="+regionPairsEvaluated+",records="+regionRecordsProbed+",continuations="+regionWork.continuationCount()+","+geometry.brief()+"} gapDistribution={"+gapDistribution.summary()+
            "} lowClosingGapDistribution={"+lowClosingDistribution.summary()+"} reasons="+causes;}
    void clear(){history.clear();continuity.clear();independentBudget.clear();
        regionWork.clear();regionStates.clear();velocityEvidence.clear();angularEvidence.clear();geometry.clear();
        recordsOverLegacyCap=regionPairsEvaluated=regionRecordsProbed=regionDuplicatesMerged=0;gapDistribution.clear();lowClosingDistribution.clear();causes.clear();ledger.clear();detailClock.clear();
        tick=Long.MIN_VALUE;lastSummary=Long.MIN_VALUE;
        probes=unavailable=budgetExhausted=compared=detailsSuppressed=0;pairProbes=cellReads=details=restSamples=restCells=0;}
}
