package com.physicaldestroydeform.collision;

import com.physicaldestroydeform.collision.FrameMath.Pose;
import com.physicaldestroydeform.collision.FrameMath.Vec;
import com.physicaldestroydeform.diagnostics.NativeCollisionTelemetry;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.physicaldestroydeform.collision.GameImpactCredit.*;

/** rootFix-rogFix: rejection diagnostics must explain the existing decision exactly
 * and must never change it. No Minecraft server is required. */
class RootFixRogFixDiagnosticsTest {
    // ---- Credit state machine: predict() is pinned to step() ----
    private static final Pair PP=Pair.canonical("run","d",new Owner("PLOT:a",1),new Owner("PLOT:b",1));
    private static final Target A=new Target("PLOT:a","0,0,0","stone"),B=new Target("PLOT:b","0,0,0","stone");
    private static Frame gap(long t){return new Frame(PP,t,List.of(),true,false,null,null);}
    private static Frame hit(long t,double f,boolean approach){return new Frame(PP,t,List.of(new ObservedForce(1,2,f,0)),false,approach,A,B);}
    private static Frame hitNoTarget(long t){return new Frame(PP,t,List.of(new ObservedForce(1,2,50000,0)),false,true,null,null);}
    private static Frame reimpact(long t){return new Frame(PP,t,List.of(new ObservedForce(1,2,50000,0)),false,true,A,B,50000,true);}
    private static Reason stepChecked(GameImpactCredit c,Frame f){
        var predicted=c.predict(f);
        var explained=c.explain(f);
        var actual=c.step(f).reason();
        assertEquals(actual,predicted,"predict() must equal step() at tick "+f.tick());
        assertTrue(explained.contains("predicted="+actual),explained);
        return actual;
    }
    @Test void predictMatchesStepThroughTheWholeEpisodeStateMachine(){
        var c=new GameImpactCredit(Settings.provisional());
        assertEquals(Reason.APPROVED,stepChecked(c,hit(1,50000,true)));            // first verified approach
        assertEquals(Reason.DUPLICATE_EPISODE,stepChecked(c,hit(2,50000,true)));   // same episode
        assertEquals(Reason.STALE_FRAME,stepChecked(c,hit(2,50000,true)));
        assertEquals(Reason.UNKNOWN_SEPARATION,stepChecked(c,new Frame(PP,3,List.of(),false,false,null,null)));
        assertEquals(Reason.SEPARATION_WARMUP,stepChecked(c,gap(4)));             // ACTIVE -> COOLING
        assertEquals(Reason.INITIAL_CONTACT_UNKNOWN,stepChecked(c,hit(5,50000,true))); // COOLING contact
        assertEquals(Reason.SEPARATION_WARMUP,stepChecked(c,gap(6)));
        assertEquals(Reason.SEPARATION_WARMUP,stepChecked(c,gap(7)));             // -> ARMED
        assertEquals(Phase.ARMED,c.phase(PP));
        assertEquals(Reason.APPROACH_UNVERIFIED,stepChecked(c,hit(8,50000,false))); // ARMED spent without approach
        assertEquals(Reason.DUPLICATE_EPISODE,stepChecked(c,hit(9,50000,true)));
        assertEquals(Reason.APPROVED,stepChecked(c,reimpact(20)));                 // verified regional re-impact
        c.observeUnknown(PP,21);
        assertEquals(Reason.INITIAL_CONTACT_UNKNOWN,stepChecked(c,hit(22,50000,true)));
        assertTrue(c.explain(hit(23,50000,true)).contains("REARM:2_POSITIVE_SEPARATION_SAMPLES_OR_REGIONAL_DCRT_PROOF"));
    }
    @Test void predictCoversTargetAndThresholdGates(){
        var c=new GameImpactCredit(Settings.provisional());
        assertEquals(Reason.TARGET_UNVERIFIED,stepChecked(c,hitNoTarget(1)));
        var d=new GameImpactCredit(Settings.provisional());
        assertEquals(Reason.BELOW_THRESHOLD,stepChecked(d,hit(1,5,true)));       // candidate Q < 1
        // A pure predict() call never mutates: repeated prediction stays identical.
        var e=new GameImpactCredit(Settings.provisional());
        for(int i=0;i<3;i++)assertEquals(Reason.APPROVED,e.predict(hit(1,50000,true)));
        assertEquals(Phase.UNINITIALIZED,e.phase(PP));
    }

    // ---- Approach closing: the diagnosis reproduces the authority value ----
    private static final String DIM="minecraft:overworld";
    private static final UUID PLOT=UUID.fromString("5069c055-4ebd-415c-b205-a6715b83156d");
    private static final Pair PW=Pair.canonical("r",DIM,new Owner("PLOT:"+PLOT,1),new Owner("WORLD:"+DIM,1));
    private static final Pose POSE=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,0,1);
    private static CollisionFrame.Snapshot pre(long epoch,long tick,Vec linear,Vec angular,boolean container){
        var body=new CollisionFrame.Body(PLOT,0,10,0,10,POSE,linear,angular,new Vec(0,0,0),true);
        return new CollisionFrame.Snapshot(epoch,tick,DIM,CollisionFrame.Phase.PRE_SOLVER,List.of(body),container);
    }
    private static NativeEffectDirection.Result normal(){
        return new NativeEffectDirection.Result(Map.of(PW.a().stableKey(),new ForcePropagation.Orientation(new Vec(-1,0,0),"NATIVE"),
                PW.b().stableKey(),new ForcePropagation.Orientation(new Vec(1,0,0),"NATIVE")),"TEST",1);
    }
    @Test void closingDiagnosisEqualsTheAuthorityValueAndBucketsIt(){
        for(double vx:new double[]{3,0.1,0.01,-0.05,-3}){
            var frames=List.of(pre(1,7,new Vec(vx,0,0),new Vec(0,0,0),true));
            var d=NativeApproachEvidence.diagnose(PW,frames,normal(),7,null);
            assertEquals("OK",d.cause());
            assertEquals(NativeApproachEvidence.earliestClosing(PW,frames,normal(),7),d.closing(),1e-12);
        }
        assertEquals("APPROACHING",NativeApproachEvidence.diagnose(PW,List.of(pre(1,7,new Vec(3,0,0),new Vec(0,0,0),true)),normal(),7,null).bucket());
        assertEquals("SLOW_0.05_TO_0.15",NativeApproachEvidence.diagnose(PW,List.of(pre(1,7,new Vec(0.1,0,0),new Vec(0,0,0),true)),normal(),7,null).bucket());
        assertEquals("RESTING_0_TO_0.05",NativeApproachEvidence.diagnose(PW,List.of(pre(1,7,new Vec(0.01,0,0),new Vec(0,0,0),true)),normal(),7,null).bucket());
        assertEquals("RECEDING_SLOW",NativeApproachEvidence.diagnose(PW,List.of(pre(1,7,new Vec(-0.05,0,0),new Vec(0,0,0),true)),normal(),7,null).bucket());
        assertEquals("SEPARATING",NativeApproachEvidence.diagnose(PW,List.of(pre(1,7,new Vec(-3,0,0),new Vec(0,0,0),true)),normal(),7,null).bucket());
    }
    @Test void closingDiagnosisNamesEveryUnmeasuredCause(){
        var ok=pre(1,7,new Vec(3,0,0),new Vec(0,0,0),true);
        assertEquals("NO_PRE_FRAME_FOR_TICK",NativeApproachEvidence.diagnose(PW,List.of(ok),normal(),8,null).cause());
        assertEquals("PRE_CONTAINER_UNAVAILABLE",NativeApproachEvidence.diagnose(PW,List.of(pre(1,7,new Vec(3,0,0),new Vec(0,0,0),false)),normal(),7,null).cause());
        assertEquals("PRE_EPOCH_DUPLICATE_OR_NEGATIVE",NativeApproachEvidence.diagnose(PW,List.of(ok,ok),normal(),7,null).cause());
        assertEquals("NORMAL_UNVERIFIED",NativeApproachEvidence.diagnose(PW,List.of(ok),NativeEffectDirection.unknown("X"),7,null).cause());
        var empty=new CollisionFrame.Snapshot(1,7,DIM,CollisionFrame.Phase.PRE_SOLVER,List.of(),true);
        assertEquals("PRE_BODY_A_MISSING",NativeApproachEvidence.diagnose(PW,List.of(empty),normal(),7,null).cause());
        // Every non-OK cause is exactly where the authority value is NaN.
        assertTrue(Double.isNaN(NativeApproachEvidence.earliestClosing(PW,List.of(empty),normal(),7)));
    }
    @Test void rotationalPointClosingIsReportedButNeverAuthority(){
        // Contact point one block above the plot pivot; the plot spins about +Z, no linear motion.
        var record=new NativeCollisionTelemetry.Contact(7,-1,5000,-1,0,0,1,0,0,0,1,0,0,1,0,DIM,7,
                new NativeCollisionTelemetry.OwnerFrame(PLOT,POSE),null,false);
        var frames=List.of(pre(1,7,new Vec(0,0,0),new Vec(0,0,2),true));
        var d=NativeApproachEvidence.diagnose(PW,frames,normal(),7,record);
        assertEquals(0,d.closing(),1e-12);                 // authority: linear only, not approaching
        assertEquals(-2,d.pointClosing(),1e-9);             // ω×r = (-2,0,0): diagnostic only
        assertFalse(NativeApproachEvidence.regionApproach(NativeApproachEvidence.earliestClosing(PW,frames,normal(),7)));
        var still=NativeApproachEvidence.diagnose(PW,List.of(pre(1,7,new Vec(3,0,0),new Vec(0,0,0),true)),normal(),7,record);
        assertEquals(still.closing(),still.pointClosing(),1e-9); // no rotation: identical
    }

    // ---- Normal verification: real reason and measured value ----
    private static final UUID ID=UUID.fromString("a9667991-83c3-4a18-b6e6-86844635111b");
    private static final Pair NW=Pair.canonical("run",DIM,new Owner("WORLD:"+DIM,1),new Owner("PLOT:"+ID,1));
    private static NativeCollisionTelemetry.OwnerFrame frame(double qz,double qw){
        return new NativeCollisionTelemetry.OwnerFrame(ID,new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,qz,qw));
    }
    private static NativeCollisionTelemetry.Contact contact(double ax,double ay,double az,double bx,double by,double bz,NativeCollisionTelemetry.OwnerFrame f){
        return new NativeCollisionTelemetry.Contact(-1,7,100,ax,ay,az,bx,by,bz,0,0,0,0,0,0,DIM,10,null,f);
    }
    private static CollisionFrame.Snapshot preBody(long epoch,double qz,double qw){
        var pose=new Pose(new Vec(0,0,0),new Vec(0,0,0),new Vec(1,1,1),0,0,qz,qw);
        return new CollisionFrame.Snapshot(epoch,10,DIM,CollisionFrame.Phase.PRE_SOLVER,
                List.of(new CollisionFrame.Body(ID,0,15,0,15,pose,new Vec(0,0,0),new Vec(0,0,0),new Vec(0,0,0),true,null,7)),true);
    }
    @Test void normalDiagnosisReportsTheMeasuredValueBehindTheReason(){
        var disagree=NativeEffectDirection.diagnose(NW,List.of(contact(0,1,0,0,1,0,frame(0,1))),List.of(preBody(1,0,1)));
        assertTrue(disagree.startsWith("reason=NATIVE_OPPOSING_NORMALS_DISAGREE"),disagree);
        assertTrue(disagree.contains("opposingDot=1.000000"),disagree);
        double s=Math.sin(Math.toRadians(15)),c=Math.cos(Math.toRadians(15)); // 30° about Z
        var good=contact(0,1,0,0,-1,0,frame(0,1));
        var rotated=NativeEffectDirection.diagnose(NW,List.of(good),List.of(preBody(1,0,1),preBody(2,s,c)));
        assertTrue(rotated.startsWith("reason=PLOT_NORMAL_LINEAR_FRAME_UNVERIFIED side=B id=7 detail=ROTATION_DIFFERS"),rotated);
        assertTrue(rotated.contains("rotationDeltaDeg=30.0"),rotated);
        assertTrue(NativeEffectDirection.verify(NW,List.of(good),List.of(preBody(1,0,1),preBody(2,s,c))).owners().isEmpty());
        assertEquals("reason=VERIFIED",NativeEffectDirection.diagnose(NW,List.of(good),List.of(preBody(1,0,1))));
        assertEquals(2,NativeEffectDirection.verify(NW,List.of(good),List.of(preBody(1,0,1))).owners().size());
        var missing=NativeEffectDirection.diagnose(NW,List.of(good),List.of(new CollisionFrame.Snapshot(1,10,DIM,CollisionFrame.Phase.PRE_SOLVER,List.of(),true)));
        assertTrue(missing.contains("detail=BODY_MISSING_IN_PRE"),missing);
    }

    // ---- PRE gap and region verdict naming ----
    @Test void gapBucketsAgreeWithTheOneThirtySecondDecision(){
        assertEquals("DEEP_OVERLAP_LT_-0.25",DcrtContactBatch.gapBucket(-0.3));
        assertEquals("OVERLAP_-0.25_TO_0",DcrtContactBatch.gapBucket(-0.1));
        assertEquals("TOUCH_0_TO_1/32",DcrtContactBatch.gapBucket(0));
        assertEquals("TOUCH_0_TO_1/32",DcrtContactBatch.gapBucket(1.0/32));
        assertEquals("GAP_1/32_TO_0.25",DcrtContactBatch.gapBucket(0.1));
        assertEquals("GAP_GE_0.25",DcrtContactBatch.gapBucket(0.25));
        assertEquals("UNMEASURED",DcrtContactBatch.gapBucket(Double.NaN));
        for(double g:new double[]{-1,-0.01,0,1.0/32,1.0/32+1e-9,0.1,1}){
            boolean positive=DcrtContactBatch.positiveCandidateGap(1+g,1);
            assertEquals(positive,DcrtContactBatch.gapBucket(g).startsWith("GAP_"),"gap="+g);
        }
    }
    @Test void regionVerdictNamesTheFirstFailingTerm(){
        var h=new DirectionalContactRegions();
        var spent=h.newTrack(new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0)),1,false);h.contact(spent,true);
        assertEquals("WITHHELD_SAME_DIRECTION_UNPROVEN|APPROACHING|IMPACT_F",DcrtContactBatch.regionVerdict(true,true,true,spent,true,true));
        assertEquals("NO_SHAPE_AUDIT|NOT_APPROACHING|LOW_F",DcrtContactBatch.regionVerdict(false,false,false,spent,false,false));
        assertEquals("NOT_ELIGIBLE_ACTIVE_SPENT_CONSUMED|APPROACHING|IMPACT_F",DcrtContactBatch.regionVerdict(false,true,false,spent,true,true));
        assertEquals("NOT_APPROACHING|IMPACT_F",DcrtContactBatch.regionVerdict(false,true,true,spent,false,true));
        assertEquals("APPROACH_BELOW_Q|LOW_F",DcrtContactBatch.regionVerdict(false,true,true,spent,true,false));
    }
    @Test void diagnosticsSessionOnDoesNotChangeTheSelection(){
        var pair=Pair.canonical("run","d",new Owner("PLOT:a",1),new Owner("WORLD:d",0));
        var records=List.of(new NativeCollisionTelemetry.Contact(7,-1,500,0,1,0,0,-1,0,0,0,0,0,0,0,"d",1,null,null,true));
        var off=DcrtContactBatch.select(null,pair,records,List.of(),1,2,true,false,Settings.provisional(),new DirectionalContactRegions(),x->fail("no gap request"));
        try{
            // With pdd.logs containing contact/native this enables every diagnostic branch reachable
            // without a server (ledger, invalid-witness detail); with pdd.logs=off it stays a no-op.
            com.physicaldestroydeform.diagnostics.RogTrace.start();
            com.physicaldestroydeform.diagnostics.RogTrace.begin(2);
            var on=DcrtContactBatch.select(null,pair,records,List.of(),1,2,true,false,Settings.provisional(),new DirectionalContactRegions(),x->fail("no gap request"));
            assertEquals(off.incompleteCause(),on.incompleteCause());
            assertEquals(off.authorized(),on.authorized());
            assertEquals(off.incompleteObservation(),on.incompleteObservation());
            var credit=new GameImpactCredit(Settings.provisional());
            assertEquals(credit.predict(hit(1,50000,true)),credit.step(hit(1,50000,true)).reason());
        }finally{com.physicaldestroydeform.diagnostics.RogTrace.stop();}
    }
    @Test void incompleteSelectionNamesItsCauseWithoutTouchingAServer(){
        var pair=Pair.canonical("run","d",new Owner("PLOT:a",1),new Owner("WORLD:d",0));
        var records=List.of(new NativeCollisionTelemetry.Contact(7,-1,500,0,1,0,0,-1,0,0,0,0,0,0,0,"d",1,null,null,true));
        var h=new DirectionalContactRegions();
        var t=h.newTrack(new DirectionalContactRegions.Direction(new Vec(0,1,0),new Vec(0,-1,0)),1,false);h.contact(t,true);
        var refused=DcrtContactBatch.select(null,pair,records,List.of(),1,2,false,false,Settings.provisional(),h,x->fail("no gap request"));
        assertTrue(refused.incompleteObservation());
        assertEquals("ADMISSION_NO_PAIR_EVIDENCE",refused.incompleteCause());
        assertEquals("INCOMPLETE:ADMISSION_NO_PAIR_EVIDENCE",refused.verdictSummary());
        assertEquals(DirectionalContactRegions.Phase.UNKNOWN,t.phase);assertTrue(t.consumed);
        // No owner frame: every record is unverifiable on its own, so the Pair is UNKNOWN by name.
        var unverifiable=DcrtContactBatch.select(null,pair,records,List.of(),1,3,true,false,Settings.provisional(),new DirectionalContactRegions(),x->fail("no gap request"));
        assertEquals("ALL_RECORDS_UNVERIFIABLE",unverifiable.incompleteCause());
        assertFalse(unverifiable.authorized());
    }
}
