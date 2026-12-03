package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import com.physicaldestroydeform.collision.RootFix3Continuity.Kind;
import com.physicaldestroydeform.collision.RootFix3Continuity.Reason;
import com.physicaldestroydeform.collision.RootFix3Continuity.Sample;
import com.physicaldestroydeform.collision.RootFix3Continuity.Thresholds;
import com.physicaldestroydeform.collision.RootFix3Continuity.Verdict;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

/** rootFix3-fix scenario regression (IDS 1.0.12 §R3F). Synthetic, server-free:
 * pure timelines, pure geometry, budgets and ledgers. Not a physics/JNI execution.
 * Numbers in the fixtures are scenario inputs, not calibrated thresholds. */
class RootFix3FixScenarioTest {
    private static final String DIM="minecraft:overworld";
    private static final Pair PW=Pair.canonical("run",DIM,new Owner("PLOT:a",1),new Owner("WORLD:"+DIM,1));
    private static final Pair PP=Pair.canonical("run",DIM,new Owner("PLOT:a",1),new Owner("PLOT:b",1));
    /** Operator-calibrated fixture (scenario values only). */
    private static final Thresholds CAL=new Thresholds(.02,.06,.01,.01,false);
    private static final Thresholds NARROW=new Thresholds(.001,RealFixBoundsEvidence.APPROACH_DELTA,.01,.01,false);
    private static final RootFix3Continuity.Key KEY=new RootFix3Continuity.Key(PW,"r1");
    private static Sample pre(long tick,int i,long epoch,double gap,double closing){
        return new Sample(tick,i,2,epoch,epoch,.025,gap,closing,closing,epoch==1?Double.NaN:0,epoch==1?Double.NaN:0);
    }
    private static Sample effect(long tick,double gap){return new Sample(tick,2,2,99,1,.025,gap,Double.NaN,Double.NaN,Double.NaN,Double.NaN,Kind.EFFECT,true);}
    private static RootFix3Continuity.Decision eval(Thresholds t,long tick,Sample... s){return new RootFix3Continuity().evaluate(KEY,List.of(s),tick,t,true);}

    // 1. first impact; 4. high-speed penetration; legacy single-instant gap would refuse the latter.
    @Test void firstImpactAndFastPenetratingImpactAreApproved(){
        assertEquals(Verdict.APPROVED,eval(CAL,10,pre(10,0,1,.11,4),pre(10,1,2,.01,4),effect(10,-.01)).verdict());
        var fast=eval(NARROW,10,pre(9,0,1,.93,20.16),pre(9,1,2,.426,20.16),pre(10,0,3,-.077,20.16),pre(10,1,4,-.07,0),effect(10,-.07));
        assertEquals(Verdict.APPROVED,fast.verdict(),""+fast.reason());
        assertFalse(DcrtContactBatch.positiveCandidateGap(1-.077,1),"legacy 1/32 refuses the same impact (OVERLAP_AT_PRE)");
        assertEquals(.93,fast.maxPreContactGap(),1e-12,"largest separation before contact (calibration input)");
    }
    // 2. a real new impact whose earliest current-tick gap is below 1/32.
    @Test void newImpactBelowOneThirtySecondAtEarliestPre(){
        var d=eval(NARROW,10,pre(9,0,1,.12,2),pre(9,1,2,.07,2),pre(10,0,3,.02,2),pre(10,1,4,-.005,2),effect(10,-.01));
        assertEquals(Verdict.APPROVED,d.verdict(),""+d.reason());
        assertFalse(DcrtContactBatch.positiveCandidateGap(1.02,1));
    }
    // 3. slow approach crossing the (touch, separation] band already in the previous tick.
    @Test void slowApproachThroughTheBandIsNotOldContact(){
        var d=eval(NARROW,10,pre(9,0,1,.04,.4),pre(9,1,2,.03,.4),pre(10,0,3,.02,.4),pre(10,1,4,.01,.4),effect(10,0));
        assertEquals(Verdict.APPROVED,d.verdict(),""+d.reason());
        assertEquals(Reason.NOT_CLOSING,eval(NARROW,10,pre(9,0,1,.04,.1),pre(9,1,2,.03,.1),pre(10,0,3,.02,.1),pre(10,1,4,.01,.1),effect(10,0)).reason(),"0.15 gate unchanged");
    }
    // 5 & 13. re-impact after a fresh separation; the same separation evidence is never reused.
    @Test void reimpactNeedsFreshSeparationAndEvidenceIsConsumedOnce(){
        var c=new RootFix3Continuity();
        var first=c.evaluate(KEY,List.of(pre(10,0,1,.11,4),pre(10,1,2,.01,4)),10,CAL,true);
        assertTrue(first.approved());c.observed(KEY,10,2,first,true);
        assertEquals(Reason.EVIDENCE_ALREADY_CONSUMED,c.evaluate(KEY,List.of(pre(10,0,1,.11,4),pre(10,1,2,.01,4)),10,CAL,true).reason());
        // Still touching next tick: the old gap is behind the last observed contact.
        assertFalse(c.evaluate(KEY,List.of(pre(10,1,2,.01,4),pre(11,0,3,0,0),pre(11,1,4,0,0)),11,CAL,true).approved());
        assertTrue(c.evaluate(KEY,List.of(pre(12,0,5,.11,4),pre(12,1,6,.01,4)),12,CAL,true).approved(),"fresh separation");
    }
    // 6. rotation: point velocity v+ω×r is used only when the angular frame is attested.
    @Test void rotationOnlyImpactNeedsAVerifiedAngularFrame(){
        var lin=new Sample(10,0,2,1,1,.025,.11,.05,4,Double.NaN,Double.NaN);
        var hit=new Sample(10,1,2,2,1,.025,.01,.05,4,0,0);
        assertEquals(Reason.NOT_CLOSING,new RootFix3Continuity().evaluate(KEY,List.of(lin,hit),10,CAL,true).reason());
        var point=new Thresholds(.02,.06,.01,.01,true);
        assertTrue(new RootFix3Continuity().evaluate(KEY,List.of(lin,hit),10,point,true).approved());
    }
    // 7. independent regions of one Pair keep independent ledgers.
    @Test void independentRegionLedgers(){
        var c=new RootFix3Continuity();
        var d=c.evaluate(KEY,List.of(pre(10,0,1,.11,4),pre(10,1,2,.01,4)),10,CAL,true);c.observed(KEY,10,2,d,true);
        assertTrue(c.evaluate(new RootFix3Continuity.Key(PW,"r2"),List.of(pre(10,0,1,.11,4),pre(10,1,2,.01,4)),10,CAL,true).approved());
    }
    // 8-10. resting support, sustained compression, wall sliding.
    @Test void restingCompressionAndSlidingAreNotNewImpacts(){
        assertEquals(Verdict.REJECTED,eval(NARROW,10,pre(9,0,1,0,0),pre(9,1,2,0,0),pre(10,0,3,0,0),pre(10,1,4,0,0),effect(10,0)).verdict());
        assertEquals(Verdict.REJECTED,eval(NARROW,10,pre(9,0,1,-.03,.1),pre(9,1,2,-.04,.1),pre(10,0,3,-.05,.1),pre(10,1,4,-.05,.1),effect(10,-.05)).verdict());
        assertEquals(Verdict.REJECTED,eval(CAL,10,pre(10,0,1,0,3),pre(10,1,2,0,3),effect(10,0)).verdict());
    }
    // 11. jitter: small positive gaps never prove separation; at a tiny probe value they are a bounce.
    @Test void microVibrationIsNotSeparation(){
        Sample[] jitter={pre(9,0,1,0,0),pre(9,1,2,.006,.3),pre(10,0,3,0,.3),pre(10,1,4,.004,0),effect(10,0)};
        assertEquals(Verdict.REJECTED,eval(NARROW,10,jitter).verdict());
        var tiny=eval(new Thresholds(.001,1.0/256,.01,.01,false),10,jitter);
        assertNotEquals(Verdict.APPROVED,tiny.verdict(),""+tiny.reason());
    }
    // 12. penetration correction pushes out (separating motion): not an approach.
    @Test void penetrationCorrectionOpeningIsNotAnImpact(){
        var d=eval(NARROW,10,pre(9,0,1,-.06,-.5),pre(9,1,2,.04,-.5),pre(10,0,3,.035,-.1),pre(10,1,4,.0,.2),effect(10,0));
        assertNotEquals(Verdict.APPROVED,d.verdict(),""+d.reason());
    }
    // 14. separation evidence older than one tick has expired.
    @Test void separationOutsideTheOneTickLookbackExpired(){
        var d=eval(NARROW,10,pre(8,0,1,.3,4),pre(8,1,2,.2,4),pre(9,0,3,.03,4),pre(9,1,4,.02,4),pre(10,0,5,.01,4),pre(10,1,6,0,4),effect(10,0));
        assertEquals(Reason.NO_VERIFIED_SEPARATION,d.reason());
    }
    // 15. first record lost to the native cap, contact continues: never a late new impact.
    @Test void missedFirstRecordThenSustainedContactIsOldContact(){
        var d=eval(NARROW,10,pre(9,0,1,.3,12),pre(9,1,2,-.05,12),pre(10,0,3,-.04,.5),pre(10,1,4,-.04,.5),effect(10,-.04));
        assertEquals(Reason.CONTACT_BEGAN_PREVIOUS_TICK,d.reason());
        assertEquals(Verdict.REJECTED,d.verdict());
    }
    // 16. owner removal/regeneration drops the independent ledger; generations never share keys.
    @Test void ownerInvalidationDropsLedger(){
        var c=new RootFix3Continuity();
        var d=c.evaluate(KEY,List.of(pre(10,0,1,.11,4),pre(10,1,2,.01,4)),10,CAL,true);c.observed(KEY,10,2,d,true);
        assertEquals(1,c.regionCount());c.invalidateOwner("PLOT:a");assertEquals(0,c.regionCount());
        var regenerated=Pair.canonical("run",DIM,new Owner("PLOT:a",2),new Owner("WORLD:"+DIM,1));
        assertNotEquals(KEY,new RootFix3Continuity.Key(regenerated,"r1"));
    }
    // 17. block destruction / shape change: per-section clock, checked against current shapes.
    @Test void shapeChangeInvalidatesOnlyItsOwnSectionAndOlderInstants(){
        long before=RootFix3ShapeRevision.current();
        RootFix3ShapeRevision.changed(DIM,1000,64,1000);
        assertTrue(RootFix3ShapeRevision.changedSince(DIM,1001,65,1001,before),"same 16^3 section");
        assertFalse(RootFix3ShapeRevision.changedSince(DIM,10,64,10,before),"unrelated section");
        assertFalse(RootFix3ShapeRevision.changedSince("minecraft:the_nether",1000,64,1000,before),"other dimension");
        assertFalse(RootFix3ShapeRevision.changedSince(DIM,1000,64,1000,RootFix3ShapeRevision.current()),"later snapshot");
        assertTrue(RootFix3ShapeRevision.changedSince(DIM,0,0,0,-1),"unknown revision is changed");
        long mid=RootFix3ShapeRevision.current();RootFix3ShapeRevision.changed();
        assertTrue(RootFix3ShapeRevision.changedSince(DIM,5,5,5,mid),"unknown-position change resets everything older");
        // A shape change in the previous tick truncates history: the separation before it is gone.
        var old=new Sample(9,0,2,1,1,.025,.3,4,4,Double.NaN,Double.NaN,Kind.PRE,false);
        var d=eval(NARROW,10,old,pre(9,1,2,.02,4),pre(10,0,3,.01,4),pre(10,1,4,0,4),effect(10,0));
        assertEquals(Reason.NO_VERIFIED_SEPARATION,d.reason());
        var now=new Sample(10,0,2,3,1,.025,.01,4,4,0,0,Kind.PRE,false);
        assertEquals(Reason.SHAPE_EPOCH_CHANGED,eval(NARROW,10,pre(9,0,1,.3,4),pre(9,1,2,.2,4),now,pre(10,1,4,0,4)).reason());
    }
    // 18. missing/misordered PRE and an effect pose out of place.
    @Test void preGapsAndEffectOrderAreUncertain(){
        assertEquals(Reason.PRE_MISSING_OR_DUPLICATE,eval(NARROW,10,pre(9,0,1,.3,4),pre(10,0,3,.01,4),pre(10,1,4,0,4)).reason());
        assertEquals(Reason.PRE_EFFECT_ORDER_UNCERTAIN,eval(NARROW,10,pre(9,0,1,.3,4),pre(9,1,2,.2,4),effect(9,0),pre(10,0,3,.01,4),pre(10,1,4,0,4)).reason());
    }
    // 19. the record's substep is unknown: every possible contact instant must satisfy the proof.
    @Test void unknownContactSubstepIsNeverResolvedFavourably(){
        var d=eval(NARROW,10,pre(9,0,1,.22,4),pre(9,1,2,.12,4),pre(10,0,3,.02,4),pre(10,1,4,0,0),effect(10,-.5));
        assertEquals(Verdict.UNCERTAIN,d.verdict());assertEquals(Reason.CONTACT_TIME_AMBIGUOUS,d.reason());
        assertTrue(d.candidates().stream().anyMatch(c->c.outcome()==Reason.NEW_IMPACT));
        assertTrue(d.candidates().stream().anyMatch(c->c.outcome()==Reason.ARRIVAL_UNPROVED));
        // With an effect pose, a record whose witnesses stayed apart all tick is contradictory.
        assertEquals(Reason.NO_CONTACT_COMPATIBLE_INSTANT,eval(NARROW,10,pre(10,0,1,.5,4),pre(10,1,2,.4,4),effect(10,.3)).reason());
    }
    // 20. normal/rotation frames: the manifold instant is found among PRE poses (diagnostic only).
    @Test void normalTimeFitFindsTheManifoldInstantWithoutAdmitting(){
        UUID id=UUID.fromString("a9667991-83c3-4a18-b6e6-86844635111b");
        double s=Math.sin(Math.toRadians(15)),c=Math.cos(Math.toRadians(15));
        var effect=new NativeCollisionTelemetry.OwnerFrame(id,new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,s,c));
        var record=new NativeCollisionTelemetry.Contact(-1,7,100,0,1,0,0,-1,0,0,0,0,0,0,0,DIM,10,null,effect);
        var prePose=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1);
        var snap=new CollisionFrame.Snapshot(1,10,DIM,CollisionFrame.Phase.PRE_SOLVER,
                List.of(new CollisionFrame.Body(id,0,15,0,15,prePose,new Vec(0,0,0),new Vec(0,0,0),new Vec(0,0,0),true,null,7)),true);
        var fit=NormalTimeFit.evaluate(record,List.of(snap));
        assertEquals(NormalTimeFit.Fit.PRE_UNIQUE,fit.fit());assertTrue(fit.exact());
        var pair=Pair.canonical("run",DIM,new Owner("WORLD:"+DIM,1),new Owner("PLOT:"+id,1));
        assertTrue(NativeEffectDirection.verify(pair,List.of(record),List.of(snap)).owners().isEmpty(),"legacy gate unchanged: still refused");
    }
    // 21-22. NaN/Infinity, zero dt, degenerate thresholds and zero displacement.
    @Test void nonFiniteAndDegenerateInputsNeverApprove(){
        assertEquals(Reason.NONFINITE_VALUE,eval(NARROW,10,pre(10,0,1,.11,4),pre(10,1,2,.01,4),effect(10,Double.NaN)).reason());
        assertEquals(Reason.CALIBRATION_MISSING,eval(new Thresholds(.06,.06,.01,.01,false),10,pre(10,0,1,.11,4),pre(10,1,2,.01,4)).reason());
        assertEquals(Reason.CALIBRATION_MISSING,eval(new Thresholds(.02,.06,Double.NaN,.01,false),10,pre(10,0,1,.11,4),pre(10,1,2,.01,4)).reason());
        var body=body(new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1),new Vec(1,0,0),new Vec(0,0,0));
        assertEquals("DT_UNKNOWN",KinematicCheck.compare(body,body,0).problem());
        var still=KinematicCheck.compare(body,body,.025);
        assertTrue(still.usable());assertTrue(Double.isFinite(still.errV2()));
    }
    // 23-25. LEGACY inert; unverified decisions can never authorize.
    @Test void legacyIsInertAndUnverifiedProofNeverAuthorizes(){
        var legacy=new RootFix3Evaluator(settings(RootFix3Mode.LEGACY),false);
        legacy.begin(1,List.of());
        assertEquals("LEGACY_OFF",legacy.evaluate(null,PW,List.of(record(1)),1,true,false,true,true).reason());
        assertNull(new RootFix3Evaluator(settings(RootFix3Mode.LEGACY),false).thresholds());
        var unverified=new RootFix3Evaluator(settings(RootFix3Mode.EXPERIMENTAL),false,StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        assertNull(unverified.thresholds());
        var c=new NativeCollisionTelemetry.Contact(7,-1,500,0,-1,0,0,1,0,0,0,0,0,0,0,DIM,10,null,null);
        var approved=new RootFix3Continuity.Decision(Verdict.APPROVED,Reason.NEW_IMPACT,1,.1,0,4,0,0,2);
        var missing=unverified.evaluate(null,PW,List.of(c),10,true,false,true,true);
        assertEquals("CALIBRATION_MISSING",missing.reason());assertFalse(missing.permits(c),"unverified evidence must not authorize");
        var calibrated=new RootFix3Evaluator.Report(Map.of(c,approved),List.of(),Verdict.APPROVED,"NEW_APPROVED",1,0,false,true);
        assertTrue(calibrated.permits(c));
        // The LEGACY bridge passes no report to DCRT: the legacy entry is byte-for-byte the null overload.
        var pair=Pair.canonical("run","d",new Owner("PLOT:a",1),new Owner("WORLD:d",0));
        var recs=List.of(new NativeCollisionTelemetry.Contact(7,-1,500,0,1,0,0,-1,0,0,0,0,0,0,0,"d",1,null,null,true));
        var a=DcrtContactBatch.select(null,pair,recs,List.of(),1,2,true,false,Settings.provisional(),new DirectionalContactRegions(),x->fail());
        var b=DcrtContactBatch.select(null,pair,recs,List.of(),1,2,true,false,Settings.provisional(),new DirectionalContactRegions(),x->fail(),null);
        assertEquals(a.incompleteCause(),b.incompleteCause());assertEquals(a.authorized(),b.authorized());
    }
    // 26. real continuous-proof budget: support pairs do not spend it; candidates are capped per tick.
    @Test void independentBudgetIsSpentOnlyByCandidates(){
        var e=new RootFix3Evaluator(new RootFix3Settings(RootFix3Mode.EXPERIMENTAL,.02,.06,.01,.01,true,true,true,true,true),false,StabilizerSettings.defaults(RootFix3Mode.EXPERIMENTAL));
        e.begin(5,List.of());
        for(int i=0;i<50;i++)assertEquals("NOT_A_NEW_IMPACT_CANDIDATE",e.evaluate(null,plotWorld(i),List.of(record(5)),5,true,false,true,false).reason());
        for(int i=0;i<RootFix3Evaluator.MAX_PAIR_PROBES_PER_TICK;i++)
            assertEquals("PRE_HISTORY_INCOMPLETE",e.evaluate(null,plotWorld(100+i),List.of(record(5)),5,true,false,true,true).reason());
        assertEquals(Verdict.BUDGET_EXHAUSTED,e.evaluate(null,plotWorld(999),List.of(record(5)),5,true,false,true,true).verdict());
        assertEquals(1,e.ledger().get("BUDGET","INDEPENDENT_PAIR_BUDGET"));
        assertEquals(50,e.ledger().get("ADMISSION","NOT_A_NEW_IMPACT_CANDIDATE"));
        e.begin(6,List.of());
        assertEquals("PRE_HISTORY_INCOMPLETE",e.evaluate(null,plotWorld(999),List.of(record(6)),6,true,false,true,true).reason(),"budget resets per tick");
    }
    // 27. EXPERIMENTAL without every calibration value and attestation: explicit UNKNOWN, no permit.
    @Test void experimentalWithoutVerificationIsSafe(){
        var e=new RootFix3Evaluator(settings(RootFix3Mode.EXPERIMENTAL),false,StabilizerSettings.disabled(RootFix3Mode.EXPERIMENTAL));
        assertNull(e.thresholds());
        var r=e.evaluate(null,PW,List.of(record(1)),1,true,false,true,true);
        assertEquals("CALIBRATION_MISSING",r.reason());assertFalse(r.approved());
        assertFalse(settings(RootFix3Mode.EXPERIMENTAL).experimentalReady());
    }
    // 28. one Credit per Pair and tick, also on the regional path.
    @Test void oneRegionalCreditPerPairTick(){
        var credit=new GameImpactCredit(Settings.provisional());
        var a=new Target("PLOT:a","0,0,0","stone");
        var frame=new Frame(PP,7,List.of(new ObservedForce(1,2,5000,0)),false,true,a,null,5000);
        assertTrue(credit.stepRegional(frame).credited());
        assertEquals(GameImpactCredit.Reason.STALE_FRAME,credit.stepRegional(frame).reason());
    }
    // 29. the two-frame peak is sealed exactly once.
    @Test void twoFramePeakSealsOnce(){
        var credit=new GameImpactCredit(Settings.provisional());
        var issued=credit.stepRegional(new Frame(PP,7,List.of(new ObservedForce(1,2,5000,0)),false,true,new Target("PLOT:a","0,0,0","stone"),null,5000));
        var peak=new ImpactPeakCollector();
        var dir=new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0));
        assertTrue(peak.park(PP,7,issued,List.of(dir)));
        assertEquals(1,peak.due(8).size());assertTrue(peak.due(9).isEmpty());
    }
    // 30. F/Q side accounting is preserved by the sealed peak (verified side + unused = Q).
    @Test void sealedPeakKeepsSideAccounting(){
        var credit=new GameImpactCredit(Settings.provisional());
        var issued=credit.stepRegional(new Frame(PP,7,List.of(new ObservedForce(1,2,5000,0)),false,true,new Target("PLOT:a","0,0,0","stone"),null,5000));
        var sealed=credit.withSealedPeak(issued,9000);
        assertEquals(sealed.issuedQ(),sealed.allocation().total(),1e-9);
        assertEquals(0,sealed.allocation().sideB(),1e-12,"unverified side stays unused");
    }

    // ---- geometry, history, ledger, kinematics ----
    @Test void projectedGapIsTheLegacyProjectionAndASoundBoundUnderRotation(){
        var plot=List.of(new DcrtContactBatch.Witness(new Target("PLOT:a","1000,64,1000","stone"),new BlockPos(1000,64,1000),List.of(new AABB(0,0,0,1,1,1))));
        var world=List.of(new DcrtContactBatch.Witness(new Target("WORLD:"+DIM,"10,69,10","stone"),new BlockPos(10,69,10),List.of(new AABB(0,0,0,1,1,1))));
        var worldPose=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1);
        Vec rp=new Vec(1000.5,64.5,1000.5),inward=new Vec(0,1,0);
        for(double h:new double[]{.5,.1,0,-.077}){
            var p=new Pose(new Vec(10.5,70.5+h,10.5),rp,new Vec(1,1,1),0,0,0,1);
            assertEquals(h,DcrtContactBatch.projectedGap(plot,world,p,worldPose,inward),1e-9);
        }
        double s=Math.sin(Math.toRadians(10)),c=Math.cos(Math.toRadians(10)); // 20° about Z
        var tilted=new Pose(new Vec(10.5,71.0,10.5),rp,new Vec(1,1,1),0,0,s,c);
        double g=DcrtContactBatch.projectedGap(plot,world,tilted,worldPose,inward);
        assertTrue(Double.isFinite(g)&&g<.5&&g>0,"tilting lowers the corner; still separated: "+g);
    }
    @Test void historyRetainsPendingTtlAndDropsOnlyAffectedWindows(){
        var h=new RootFix3PreHistory();
        for(int i=0;i<RootFix3PreHistory.MAX_SNAPSHOTS+2;i++)
            h.append(List.of(new CollisionFrame.Snapshot(i,i<2?1:100,DIM,CollisionFrame.Phase.PRE_SOLVER,List.of(),true,ContactBatchStamp.UNKNOWN,new CollisionFrame.PhysicsClock(0,2,.025),1)),i);
        assertEquals(2,h.dropped());
        assertTrue(h.windowIncomplete(DIM,2),"window containing the dropped tick");
        assertFalse(h.windowIncomplete(DIM,100),"later windows are complete again");
        assertEquals(RootFix3PreHistory.MAX_GAME_TICKS+PlotImpactScheduler.PENDING_TTL_TICKS,RootFix3PreHistory.RETAIN_TICKS);
    }
    @Test void ledgerCountsCompletelyAndMarksDeltas(){
        var l=new RootFix3Ledger();
        for(int i=0;i<5;i++)l.count("ACTUAL","CREDITED|NEW_APPROVED");
        l.markNow();l.count("ACTUAL","CREDITED|NEW_APPROVED");
        assertEquals(6,l.get("ACTUAL","CREDITED|NEW_APPROVED"));
        assertTrue(l.delta().getFirst().contains("CREDITED|NEW_APPROVED:1"));
        for(int i=0;i<RootFix3Ledger.MAX_KEYS+10;i++)l.count("X","k"+i);
        assertTrue(l.keyOverflow()>0);assertTrue(l.get("X","OTHER_REASONS")>0);
        for(int i=1;i<=3000;i++)l.sample("gap",i);
        assertTrue(l.describe("gap").startsWith("n=3000 min=1.000000"));assertTrue(l.describe("gap").contains("max=3000.000000"));
        l.sample("gap",Double.NaN);assertTrue(l.describe("gap").startsWith("n=3000"));
    }
    @Test void kinematicCheckTellsWorldFromBodyAngularFrame(){
        double h=Math.sqrt(.5);double[] q1={h,0,0,h}; // 90° about X
        double dt=.025,w=2,half=w*dt/2;
        // world-frame ω=(0,0,2): q2 = rz * q1
        double[] q2=mul(new double[]{0,0,Math.sin(half),Math.cos(half)},q1);
        var b1=body(pose(q1,new Vec(0,0,0)),new Vec(1,0,0),new Vec(0,0,w));
        var b2=body(pose(q2,new Vec(dt,0,0)),new Vec(1,0,0),new Vec(0,0,w));
        var r=KinematicCheck.compare(b1,b2,dt);
        assertEquals(KinematicCheck.AngularFit.WORLD,r.fit());assertEquals(0,r.errV2(),1e-9);
        // body-frame ω=(0,0,2) is world (0,-2,0) for this orientation.
        double[] q3=mul(new double[]{0,-Math.sin(half),0,Math.cos(half)},q1);
        var r2=KinematicCheck.compare(b1,body(pose(q3,new Vec(dt,0,0)),new Vec(1,0,0),new Vec(0,0,w)),dt);
        assertEquals(KinematicCheck.AngularFit.BODY,r2.fit());
    }

    private static RootFix3Settings settings(RootFix3Mode mode){
        return new RootFix3Settings(mode,Double.NaN,Double.NaN,Double.NaN,Double.NaN,false,false,false,false,false);
    }
    private static Pair plotWorld(int i){return Pair.canonical("run",DIM,new Owner("PLOT:p"+i,1),new Owner("WORLD:"+DIM,1));}
    private static NativeCollisionTelemetry.Contact record(long tick){return new NativeCollisionTelemetry.Contact(7,-1,500,0,-1,0,0,1,0,0,0,0,0,0,0,DIM,tick,null,null);}
    private static final UUID BODY=UUID.fromString("5069c055-4ebd-415c-b205-a6715b83156d");
    private static CollisionFrame.Body body(Pose p,Vec v,Vec w){return new CollisionFrame.Body(BODY,0,15,0,15,p,v,w,new Vec(0,0,0),true,null,7);}
    private static Pose pose(double[] q,Vec position){return new Pose(position,new Vec(0,0,0),new Vec(1,1,1),q[0],q[1],q[2],q[3]);}
    private static double[] mul(double[] a,double[] b){
        return new double[]{a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1],a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0],
                a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3],a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]};
    }
}
